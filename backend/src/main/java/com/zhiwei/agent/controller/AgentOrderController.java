package com.zhiwei.agent.controller;

import com.zhiwei.agent.dto.OrderConfirmRequest;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.dto.Result;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.UserHolder;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 秒杀确认门（Phase 3，铁律 2 落地）。
 * 同步 MVC：servlet 线程取 UserHolder 安全；GETDEL 原子取提议键，
 * 过期/未提议/重复点击一律拒绝；取键成功才调真实秒杀。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Slf4j
@RestController
@RequestMapping("/agent/order")
public class AgentOrderController {

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private MeterRegistry meterRegistry;

    @Resource
    private ChatMemory chatMemory;

    @Resource
    private AgentSessionService sessionService;

    @PostMapping("/confirm")
    public Result confirm(@RequestBody OrderConfirmRequest request) {
        Long userId = UserHolder.getUser().getId();
        if (request.getVoucherId() == null) {
            return rejected("voucherId 不能为空");
        }
        String key = RedisConstants.AGENT_CONFIRM_KEY + userId + ":" + request.getVoucherId();
        // GETDEL 原子取键：null = 过期/未提议/已被消费（重复点击兜底）
        String proposal = stringRedisTemplate.opsForValue().getAndDelete(key);
        if (proposal == null) {
            return rejected("提议已过期或未提议，请让助手重新提议");
        }
        Result result = voucherOrderService.seckillVoucher(request.getVoucherId(), userId);
        // 确认结果回写会话记忆：下一轮聊天里模型能看到"已下单"事实，不再重复提议（仅本人会话）
        if (Boolean.TRUE.equals(result.getSuccess()) && request.getConversationId() != null
                && sessionService.belongsTo(userId, request.getConversationId())) {
            try {
                chatMemory.add(request.getConversationId(),
                        new AssistantMessage("用户已确认下单成功，订单号 " + result.getData() + "，可在「我的订单」中支付。"));
            } catch (Exception e) {
                log.warn("确认结果写回记忆失败, conversationId={}: {}", request.getConversationId(), e.getMessage());
            }
        }
        meterRegistry.counter("zhiwei.agent.confirm",
                "result", Boolean.TRUE.equals(result.getSuccess()) ? "success" : "rejected").increment();
        return result;
    }

    private Result rejected(String message) {
        meterRegistry.counter("zhiwei.agent.confirm", "result", "rejected").increment();
        return Result.fail(message);
    }
}
