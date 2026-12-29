package com.zhiwei.agent.tool;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.OrderBrief;
import com.zhiwei.agent.dto.OrderProposal;
import com.zhiwei.agent.dto.ProposalSink;
import com.zhiwei.agent.dto.UiSink;
import com.zhiwei.agent.dto.VoucherBrief;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 订单/秒杀工具（Phase 3）。
 * 铁律 1：userId 只从 ToolContext 取；铁律 2：proposeSeckill 只写待确认键，绝不下单。
 * orderDetail 校验归属，防提示注入 IDOR。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Component
public class OrderTools {

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private ObjectMapper objectMapper;

    @Tool(description = "查询当前用户的秒杀订单列表，可按状态过滤：1未支付 2已支付 3已核销 4已取消 5退款中 6已退款；只能查本人订单")
    public List<OrderBrief> myOrders(ToolContext toolContext,
                                     @ToolParam(description = "订单状态码，不传查全部", required = false) Integer status) {
        Long userId = userId(toolContext);
        List<VoucherOrder> orders = voucherOrderService.query()
                .eq("user_id", userId)
                .eq(status != null, "status", status)
                .orderByDesc("create_time")
                // 只把最近 20 条订单交给模型，避免历史订单把上下文与 token 撑爆（完整列表有 C 端"我的订单"页）
                .last("LIMIT 20")
                .list();
        List<OrderBrief> briefs = orders.stream().map(OrderBrief::from).toList();
        // 结构化 UI：订单卡片经 SSE ui 事件展示
        if (toolContext.getContext().get("uiSink") instanceof UiSink sink) {
            briefs.forEach(sink::addOrder);
        }
        return briefs;
    }

    @Tool(description = "根据订单ID查询订单详情；仅允许查询当前用户本人的订单，他人订单一律拒绝")
    public OrderBrief orderDetail(@ToolParam(description = "订单ID") Long orderId, ToolContext toolContext) {
        VoucherOrder order = voucherOrderService.getById(orderId);
        // 归属校验：防提示注入诱导查他人订单（IDOR）
        if (order == null || !order.getUserId().equals(userId(toolContext))) {
            return null;
        }
        OrderBrief brief = OrderBrief.from(order);
        if (toolContext.getContext().get("uiSink") instanceof UiSink sink) {
            sink.addOrder(brief);
        }
        return brief;
    }

    @Tool(description = "查询店铺优惠券的使用规则，重点解读 rules 字段（使用限制、有效期、限购说明）")
    public List<VoucherBrief> voucherRules(@ToolParam(description = "店铺ID") Long shopId) {
        Result result = voucherService.queryVoucherOfShop(shopId);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(v -> VoucherBrief.from((Voucher) v)).toList();
    }

    @Tool(description = "为当前用户提议抢购秒杀券：只生成待确认提议（5分钟有效），不会下单；需用户在前端确认卡片点击确认后才真实下单")
    public OrderProposal proposeSeckill(@ToolParam(description = "优惠券ID") Long voucherId, ToolContext toolContext) {
        Long userId = userId(toolContext);
        Voucher voucher = voucherService.getById(voucherId);
        SeckillVoucher seckill = seckillVoucherService.getById(voucherId);
        if (voucher == null || seckill == null) {
            return new OrderProposal(false, voucherId, null, null, null, "优惠券不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(seckill.getBeginTime())) {
            return new OrderProposal(false, voucherId, voucher.getTitle(), null, null, "秒杀尚未开始");
        }
        if (now.isAfter(seckill.getEndTime())) {
            return new OrderProposal(false, voucherId, voucher.getTitle(), null, null, "秒杀已结束");
        }
        String stockStr = stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId);
        int stock = stockStr == null ? 0 : Integer.parseInt(stockStr);
        if (stock < 1) {
            return new OrderProposal(false, voucherId, voucher.getTitle(), null, 0, "库存不足");
        }
        // 一人一单预检：已抢购（含待支付）的用户不再生成提议，确认门二次校验仍由 Lua 保证
        Boolean bought = stringRedisTemplate.opsForSet().isMember(
                RedisConstants.SECKILL_ORDER_KEY + voucherId, userId.toString());
        if (Boolean.TRUE.equals(bought)) {
            return new OrderProposal(false, voucherId, voucher.getTitle(),
                    voucher.getPayValue() == null ? null : voucher.getPayValue() / 100.0,
                    stock, "您已抢购过该券，每人限购一张");
        }
        OrderProposal proposal = new OrderProposal(true, voucherId, voucher.getTitle(),
                voucher.getPayValue() == null ? null : voucher.getPayValue() / 100.0,
                stock, "提议已生成，等待用户确认");
        // 只写待确认键（TTL 5min），确认接口 GETDEL 后才调真实秒杀。
        // 序列化用 Jackson：Hutool JSONUtil 不识别 record（会写出 {}）
        String json;
        try {
            json = objectMapper.writeValueAsString(proposal);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("提议序列化失败", e);
        }
        stringRedisTemplate.opsForValue().set(
                RedisConstants.AGENT_CONFIRM_KEY + userId + ":" + voucherId,
                json, RedisConstants.AGENT_CONFIRM_TTL, TimeUnit.MINUTES);
        // 经 context value 里的可变 holder 回传 Controller（Map 本身不可变/被拷贝），SSE 发 confirm 事件
        if (toolContext.getContext().get("proposalSink") instanceof ProposalSink sink) {
            sink.value = proposal;
        }
        return proposal;
    }

    private Long userId(ToolContext toolContext) {
        Object value = toolContext.getContext().get("userId");
        if (value instanceof Number number) {
            return number.longValue();
        }
        throw new IllegalStateException("工具上下文缺少 userId");
    }
}
