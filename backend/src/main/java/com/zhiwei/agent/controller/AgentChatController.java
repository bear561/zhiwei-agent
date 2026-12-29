package com.zhiwei.agent.controller;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.ChatRequest;
import com.zhiwei.agent.dto.ProposalSink;
import com.zhiwei.agent.dto.RouteDecision;
import com.zhiwei.agent.dto.UiSink;
import com.zhiwei.agent.dto.UsageSink;
import com.zhiwei.agent.service.AgentDispatcher;
import com.zhiwei.agent.service.AgentRateLimiter;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.agent.service.AgentUsageService;
import com.zhiwei.agent.service.ExplorerAgentService;
import com.zhiwei.agent.service.OrderAgentService;
import com.zhiwei.agent.service.RouterAgentService;
import com.zhiwei.agent.service.ServiceAgentService;
import com.zhiwei.dto.Result;
import com.zhiwei.utils.UserHolder;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agent 对话接口（Phase 1 起；Phase 3 mode/confirm；Phase 4 auto 路由默认）。
 * /agent/** 不在 MvcConfig 白名单，天然要求登录。
 * SSE 事件：route（auto 首事件，{agent,reason}）、message 逐 chunk、
 * confirm 带 OrderProposal（确认卡片）、done 带完整 conversationId、error 带原因。
 * 手动 mode（explorer/service/order）直连专家，便于测试。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Slf4j
@RestController
@RequestMapping("/agent")
public class AgentChatController {

    /** 单条消息长度上限：防止超大输入把 token 成本与上下文撑爆 */
    private static final int MAX_MESSAGE_LENGTH = 2000;

    @Resource
    private ExplorerAgentService explorerAgentService;

    @Resource
    private ServiceAgentService serviceAgentService;

    @Resource
    private OrderAgentService orderAgentService;

    @Resource
    private RouterAgentService routerAgentService;

    @Resource
    private AgentDispatcher agentDispatcher;

    @Resource
    private AgentSessionService sessionService;

    @Resource
    private AgentRateLimiter rateLimiter;

    @Resource
    private AgentUsageService usageService;

    @Resource
    private MeterRegistry meterRegistry;

    @Resource
    private ObjectMapper objectMapper;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(@RequestBody ChatRequest request, HttpServletResponse response) {
        // 生产若经 nginx 伺服需关闭缓冲；dev 期 Vite proxy 直通
        response.setHeader("X-Accel-Buffering", "no");
        // 铁律 1：servlet 线程取 userId（Reactor 线程上 UserHolder 为空）
        Long userId = UserHolder.getUser().getId();
        if (StrUtil.isBlank(request.getMessage())) {
            return Flux.just(event("error", "消息不能为空"));
        }
        if (request.getMessage().length() > MAX_MESSAGE_LENGTH) {
            return Flux.just(event("error", "消息过长，最多 " + MAX_MESSAGE_LENGTH + " 字"));
        }
        // 每用户滑动窗口限流（Lua 原子判限）：防单用户刷爆 LLM 成本
        if (!rateLimiter.tryAcquire(userId)) {
            return Flux.just(event("error",
                    "请求太频繁，每分钟最多 " + rateLimiter.limitPerWindow() + " 次，请稍后再试"));
        }
        meterRegistry.counter("zhiwei.agent.chat.requests").increment();
        Timer.Sample timerSample = Timer.start(meterRegistry);

        String conversationId = sessionService.resolveConversationId(userId, request.getConversationId());
        // context：userId + 可变 holder（ToolContext Map 不可变/被拷贝，value 引用共享）回传提议
        ProposalSink sink = new ProposalSink();
        // 结构化卡片 holder：工具写入命中店铺/订单，流结束后发 ui 事件
        UiSink uiSink = new UiSink();
        // token 用量 holder：专家流式 chatResponse 捕获 usage，流结束后记入 agent:usage:<userId>
        UsageSink usageSink = new UsageSink();
        Map<String, Object> toolContext = new ConcurrentHashMap<>();
        toolContext.put("userId", userId);
        toolContext.put("proposalSink", sink);
        toolContext.put("uiSink", uiSink);
        toolContext.put("usageSink", usageSink);

        String mode = StrUtil.isBlank(request.getMode()) ? "auto" : request.getMode().toLowerCase();
        Flux<ServerSentEvent<String>> head = Flux.empty();
        Flux<String> content;
        // 路由事件负载留档，随后持久化到本轮助手记忆，返回/刷新后可还原徽标
        String routeEvent = null;
        if ("auto".equals(mode)) {
            // Phase 4：路由决策 → 分发；route 首事件供前端"已转接"徽标
            RouteDecision decision = routerAgentService.route(request.getMessage());
            routeEvent = routeJson(decision);
            head = Flux.just(event("route", routeEvent));
            content = agentDispatcher.dispatch(decision, conversationId, userId, request.getMessage(), toolContext);
        } else {
            content = switch (mode) {
                case "service" -> serviceAgentService.streamChat(conversationId, userId, request.getMessage(), toolContext);
                case "order" -> orderAgentService.streamChat(conversationId, userId, request.getMessage(), toolContext);
                default -> explorerAgentService.streamChat(conversationId, userId, request.getMessage(), toolContext);
            };
        }
        final String savedRoute = routeEvent;
        return head
                .concatWith(content
                        .filter(chunk -> !chunk.isEmpty())
                        .map(chunk -> event("message", chunk)))
                .concatWith(Flux.defer(() -> {
                    String uiPayload = null;
                    Flux<ServerSentEvent<String>> ui = Flux.empty();
                    if (!uiSink.isEmpty()) {
                        try {
                            uiPayload = uiJson(uiSink);
                            ui = Flux.just(event("ui", uiPayload));
                        } catch (JsonProcessingException e) {
                            log.error("UI 卡片序列化失败", e);
                        }
                    }
                    // 把本轮 route/ui 挂到助手记忆条目：离开对话再回来/刷新后可还原卡片与路由徽标
                    try {
                        sessionService.annotateLastAssistant(conversationId, savedRoute, uiPayload);
                    } catch (Exception e) {
                        log.warn("UI 卡片持久化失败, conversationId={}: {}", conversationId, e.getMessage());
                    }
                    // token 用量入账（无 usage 时仍累计请求数）
                    try {
                        usageService.record(userId, usageSink);
                    } catch (Exception e) {
                        log.warn("token 用量记录失败, userId={}: {}", userId, e.getMessage());
                    }
                    Flux<ServerSentEvent<String>> confirm = Flux.empty();
                    if (sink.value != null) {
                        try {
                            confirm = Flux.just(event("confirm", objectMapper.writeValueAsString(sink.value)));
                        } catch (JsonProcessingException e) {
                            log.error("提议序列化失败", e);
                        }
                    }
                    return ui.concatWith(confirm).concatWith(Mono.just(event("done", conversationId)));
                }))
                .onErrorResume(e -> {
                    log.error("Agent 对话异常, conversationId={}", conversationId, e);
                    String msg = StrUtil.isBlank(e.getMessage()) ? "服务异常，请稍后重试" : e.getMessage();
                    return Mono.just(event("error", msg));
                })
                .doFinally(signal -> timerSample.stop(meterRegistry.timer("zhiwei.agent.chat.duration")));
    }

    @GetMapping("/usage")
    public Result usage() {
        Long userId = UserHolder.getUser().getId();
        return Result.ok(usageService.getUsage(userId));
    }

    @GetMapping("/conversations")
    public Result conversations() {
        Long userId = UserHolder.getUser().getId();
        return Result.ok(sessionService.listConversations(userId));
    }

    @GetMapping("/conversations/{id}/messages")
    public Result conversationMessages(@PathVariable("id") String id) {
        Long userId = UserHolder.getUser().getId();
        if (!sessionService.belongsTo(userId, id)) {
            return Result.fail("会话不存在或无权访问");
        }
        return Result.ok(sessionService.listMessages(userId, id));
    }

    @DeleteMapping("/conversations/{id}")
    public Result deleteConversation(@PathVariable("id") String id) {
        Long userId = UserHolder.getUser().getId();
        boolean deleted = sessionService.deleteConversation(userId, id);
        return deleted ? Result.ok() : Result.fail("会话不存在或无权访问");
    }

    private String routeJson(RouteDecision decision) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("agent", decision.agent().name());
        payload.put("reason", decision.reason());
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            return "{\"agent\":\"" + decision.agent().name() + "\"}";
        }
    }

    private String uiJson(UiSink uiSink) throws JsonProcessingException {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (!uiSink.shops().isEmpty()) {
            payload.put("shops", uiSink.shops());
        }
        if (!uiSink.orders().isEmpty()) {
            payload.put("orders", uiSink.orders());
        }
        return objectMapper.writeValueAsString(payload);
    }

    private ServerSentEvent<String> event(String name, String data) {
        return ServerSentEvent.<String>builder().event(name).data(data).build();
    }
}
