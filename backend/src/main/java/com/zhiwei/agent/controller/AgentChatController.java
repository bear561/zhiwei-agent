package com.zhiwei.agent.controller;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.config.AgentGuardProperties;
import com.zhiwei.agent.dto.ChatRequest;
import com.zhiwei.agent.dto.ProposalSink;
import com.zhiwei.agent.dto.RouteDecision;
import com.zhiwei.agent.dto.TraceSink;
import com.zhiwei.agent.dto.UiSink;
import com.zhiwei.agent.dto.UsageSink;
import com.zhiwei.agent.service.AgentDispatcher;
import com.zhiwei.agent.service.AgentRateLimiter;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.agent.service.AgentUsageService;
import com.zhiwei.agent.service.ExplorerAgentService;
import com.zhiwei.agent.service.OrderAgentService;
import com.zhiwei.agent.service.RouterAgentService;
import com.zhiwei.agent.service.RouterCircuitBreaker;
import com.zhiwei.agent.service.ServiceAgentService;
import com.zhiwei.dto.Result;
import com.zhiwei.utils.UserHolder;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeoutException;

/**
 * Agent 对话接口（Phase 1 起；Phase 3 mode/confirm；Phase 4 auto 路由默认）。
 * /agent/** 不在 MvcConfig 白名单，天然要求登录。
 * SSE 事件：route（auto 首事件，{agent,reason}）、message 逐 chunk、ui 结构化卡片、
 * confirm 带 OrderProposal（确认卡片）、trace 调用链（工具调用/token/延迟）、
 * done 带完整 conversationId、error 带脱敏后的原因。
 * 手动 mode（explorer/service/order）直连专家，便于测试。
 * <p>
 * 可靠性（2026-12-29）：路由在 boundedElastic 上异步执行并带超时（不占 servlet 线程），超时/异常回退探店专家；
 * 整条流有事件间空闲超时；同一会话用 Redis 锁串行（并发请求直接提示稍候）；全站限流与每日 token 预算在入口拦截；
 * 对前端只暴露通用错误文案，异常细节只进日志。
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
    /** 路由参考的历史消息条数 */
    private static final int ROUTE_HISTORY_MESSAGES = 6;

    @Resource
    private ExplorerAgentService explorerAgentService;

    @Resource
    private ServiceAgentService serviceAgentService;

    @Resource
    private OrderAgentService orderAgentService;

    @Resource
    private RouterAgentService routerAgentService;

    @Resource
    private RouterCircuitBreaker routerCircuitBreaker;

    @Resource
    private AgentDispatcher agentDispatcher;

    @Resource
    private AgentSessionService sessionService;

    @Resource
    private AgentRateLimiter rateLimiter;

    @Resource
    private AgentUsageService usageService;

    @Resource
    private AgentGuardProperties guardProperties;

    @Resource
    private MeterRegistry meterRegistry;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private ChatModel chatModel;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(@RequestBody ChatRequest request, HttpServletResponse response) {
        long startedAt = System.currentTimeMillis();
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
        // 全站限流 + 每日 token 预算：防整体用量失控（演示环境可配，默认 300 次/分钟、100 万 token/天）
        if (!rateLimiter.tryAcquireGlobal()) {
            return Flux.just(event("error", "AI 服务当前繁忙，请稍后再试"));
        }
        if (usageService.globalTokensToday() >= guardProperties.getDailyTokenBudget()) {
            return Flux.just(event("error", "今日 AI 服务额度已用完，请明天再试"));
        }
        meterRegistry.counter("zhiwei.agent.chat.requests").increment();
        Timer.Sample timerSample = Timer.start(meterRegistry);

        String conversationId = sessionService.resolveConversationId(userId, request.getConversationId());
        // 会话级并发锁：同一会话同时只允许一条生成中的流，避免记忆整表重写互相覆盖、标注错位
        String lockToken = sessionService.tryLockConversation(conversationId);
        if (lockToken == null) {
            timerSample.stop(meterRegistry.timer("zhiwei.agent.chat.duration"));
            return Flux.just(event("error", "该会话正在处理上一条消息，请稍候再试"));
        }
        // context：userId + 可变 holder（ToolContext Map 不可变/被拷贝，value 引用共享）回传提议
        ProposalSink sink = new ProposalSink();
        // 结构化卡片 holder：工具写入命中店铺/订单，流结束后发 ui 事件
        UiSink uiSink = new UiSink();
        // token 用量 holder：专家流式 chatResponse 捕获 usage + 路由一次性调用累加，流结束后记入账本
        UsageSink usageSink = new UsageSink();
        // 调用链 holder：TracingToolCallback 记录每次工具调用，流结束后汇总成 trace 事件
        TraceSink traceSink = new TraceSink();
        Map<String, Object> toolContext = new ConcurrentHashMap<>();
        toolContext.put("userId", userId);
        toolContext.put("proposalSink", sink);
        toolContext.put("uiSink", uiSink);
        toolContext.put("usageSink", usageSink);
        toolContext.put("traceSink", traceSink);

        String mode = StrUtil.isBlank(request.getMode()) ? "auto" : request.getMode().toLowerCase();
        Flux<ServerSentEvent<String>> result;
        if ("auto".equals(mode)) {
            // 路由放到 boundedElastic 上异步执行：不再阻塞 servlet 请求线程；超时/异常回退探店专家（只读、安全）
            List<Message> history = sessionService.recentHistory(userId, conversationId, ROUTE_HISTORY_MESSAGES);
            result = Mono.fromCallable(() -> {
                        long routeStart = System.currentTimeMillis();
                        if (!routerCircuitBreaker.allow()) {
                            // 熔断打开：直接回退只读专家，不再消耗一次路由 LLM 调用
                            log.warn("路由熔断中，回退探店专家, conversationId={}", conversationId);
                            return new RouteResult(new RouteDecision(RouteDecision.AgentType.EXPLORER,
                                    "路由熔断中，回退探店专家"), 0L);
                        }
                        RouteDecision first = routerAgentService.route(request.getMessage(), history, usageSink);
                        if (!RouterAgentService.isFallback(first)) {
                            routerCircuitBreaker.recordSuccess();
                            return new RouteResult(first, System.currentTimeMillis() - routeStart);
                        }
                        // 模型异常/输出无法解析时重试一次；仍失败则记录一次熔断失败并回退
                        RouteDecision second = routerAgentService.route(request.getMessage(), history, usageSink);
                        if (!RouterAgentService.isFallback(second)) {
                            routerCircuitBreaker.recordSuccess();
                        } else {
                            routerCircuitBreaker.recordFailure();
                        }
                        return new RouteResult(second, System.currentTimeMillis() - routeStart);
                    })
                    .subscribeOn(Schedulers.boundedElastic())
                    .timeout(Duration.ofSeconds(guardProperties.getRouterTimeoutSeconds()))
                    .onErrorResume(e -> {
                        routerCircuitBreaker.recordFailure();
                        if (e instanceof TimeoutException) {
                            log.warn("路由超时（{}s），兜底探店专家, conversationId={}",
                                    guardProperties.getRouterTimeoutSeconds(), conversationId);
                        } else {
                            log.warn("路由调用异常，兜底探店专家, conversationId={}: {}", conversationId, e.toString());
                        }
                        return Mono.just(new RouteResult(
                                new RouteDecision(RouteDecision.AgentType.EXPLORER, "路由超时或失败，回退探店专家"), 0L));
                    })
                    .flatMapMany(rt -> chatStream(rt.decision(), rt.routeMs(), mode, conversationId, userId,
                            request.getMessage(), toolContext, sink, uiSink, traceSink, usageSink, startedAt));
        } else {
            result = chatStream(null, 0L, mode, conversationId, userId, request.getMessage(),
                    toolContext, sink, uiSink, traceSink, usageSink, startedAt);
        }
        return result.doFinally(signal -> {
            timerSample.stop(meterRegistry.timer("zhiwei.agent.chat.duration"));
            // 无论正常结束、错误还是客户端取消都释放会话锁
            sessionService.unlockConversation(conversationId, lockToken);
        });
    }

    private record RouteResult(RouteDecision decision, long routeMs) {
    }

    /**
     * 组装一条对话流：route 首事件（auto）→ 专家流式 content → ui/confirm/trace/done 收尾。
     * 超时（事件间空闲超过 stream-timeout-seconds）与任何异常都映射为脱敏的 error 事件。
     */
    private Flux<ServerSentEvent<String>> chatStream(RouteDecision decision, long routeMs, String mode,
                                                     String conversationId, Long userId, String message,
                                                     Map<String, Object> toolContext, ProposalSink sink,
                                                     UiSink uiSink, TraceSink traceSink, UsageSink usageSink,
                                                     long startedAt) {
        final String savedRoute = decision == null ? null : routeJson(decision);
        Flux<ServerSentEvent<String>> head = decision == null ? Flux.empty() : Flux.just(event("route", savedRoute));
        Flux<String> content = decision == null
                ? switch (mode) {
                    case "service" -> serviceAgentService.streamChat(conversationId, userId, message, toolContext);
                    case "order" -> orderAgentService.streamChat(conversationId, userId, message, toolContext);
                    default -> explorerAgentService.streamChat(conversationId, userId, message, toolContext);
                }
                : agentDispatcher.dispatch(decision, conversationId, userId, message, toolContext);
        final long savedRouteMs = routeMs;
        // 首 chunk 到达时间（0 = 尚无输出）
        final long[] firstChunkAt = {0};
        return head
                .concatWith(content
                        .doOnNext(t -> {
                            if (firstChunkAt[0] == 0) {
                                firstChunkAt[0] = System.currentTimeMillis();
                            }
                        })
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
                    // 调用链：路由耗时 + 工具调用 + token 用量 + 首 chunk/总延迟
                    String tracePayload = traceJson(traceSink, usageSink, savedRouteMs, firstChunkAt[0], startedAt);
                    try {
                        // 把本轮 route/ui/trace 挂到助手记忆条目：离开对话再回来/刷新后可还原卡片、路由徽标与调用链
                        sessionService.annotateLastAssistant(conversationId, savedRoute, uiPayload, tracePayload);
                    } catch (Exception e) {
                        log.warn("UI 卡片持久化失败, conversationId={}: {}", conversationId, e.getMessage());
                    }
                    // token 用量入账（无 usage 时仍累计请求数；同时写入全站每日账本）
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
                    return ui.concatWith(confirm)
                            .concatWith(Mono.just(event("trace", tracePayload)))
                            .concatWith(Mono.just(event("done", conversationId)));
                }))
                // 事件之间的空闲超时：模型长时间无响应时主动结束，不让连接无限挂起
                .timeout(Duration.ofSeconds(guardProperties.getStreamTimeoutSeconds()))
                .onErrorResume(e -> {
                    // 失败/超时的模型调用（没有 provider usage）：按消息长度估算一个保守 token 数计入预算
                    try {
                        long estimate = Math.min(4000L, 300L + message.length() * 2L);
                        usageService.recordFailure(userId, estimate);
                    } catch (Exception recordError) {
                        log.warn("失败调用用量记录失败, userId={}: {}", userId, recordError.getMessage());
                    }
                    if (e instanceof TimeoutException) {
                        log.warn("Agent 流空闲超时（{}s）, conversationId={}",
                                guardProperties.getStreamTimeoutSeconds(), conversationId);
                        return Mono.just(event("error", "模型响应超时，请稍后重试"));
                    }
                    log.error("Agent 对话异常, conversationId={}", conversationId, e);
                    // 不向客户端透传异常详情（可能含上游地址/SQL/类名），只进日志
                    return Mono.just(event("error", "服务繁忙，请稍后重试"));
                });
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

    /**
     * 调用链 JSON：{model, latency:{routeMs,firstChunkMs,totalMs}, usage:{prompt,completion}, tools:[{name,args,durationMs,ok,error}]}
     */
    private String traceJson(TraceSink traceSink, UsageSink usageSink, long routeMs, long firstChunkAt, long startedAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        ChatOptions options = chatModel.getDefaultOptions();
        payload.put("model", options == null || options.getModel() == null ? "unknown" : options.getModel());
        Map<String, Object> latency = new LinkedHashMap<>();
        latency.put("routeMs", routeMs);
        latency.put("firstChunkMs", firstChunkAt == 0 ? 0 : firstChunkAt - startedAt);
        latency.put("totalMs", System.currentTimeMillis() - startedAt);
        payload.put("latency", latency);
        Map<String, Object> usage = new LinkedHashMap<>();
        usage.put("promptTokens", usageSink.promptTokens());
        usage.put("completionTokens", usageSink.completionTokens());
        payload.put("usage", usage);
        List<Map<String, Object>> tools = new ArrayList<>();
        for (TraceSink.ToolCall call : traceSink.calls()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("name", call.name());
            item.put("args", call.args());
            item.put("durationMs", call.durationMs());
            item.put("ok", call.ok());
            if (call.error() != null) {
                item.put("error", call.error());
            }
            tools.add(item);
        }
        payload.put("tools", tools);
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.error("调用链序列化失败", e);
            return null;
        }
    }

    private ServerSentEvent<String> event(String name, String data) {
        return ServerSentEvent.<String>builder().event(name).data(data).build();
    }
}
