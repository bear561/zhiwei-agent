package com.zhiwei.agent.controller;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.zhiwei.agent.dto.ChatRequest;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.agent.service.ExplorerAgentService;
import com.zhiwei.agent.service.ServiceAgentService;
import com.zhiwei.dto.Result;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Agent 对话接口（Phase 1 起，Phase 3 加 mode 与 confirm 事件）。
 * /agent/** 不在 MvcConfig 白名单，天然要求登录。
 * SSE 事件：message 逐 chunk、confirm 带 OrderProposal（确认卡片）、done 带完整 conversationId、error 带原因。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Slf4j
@RestController
@RequestMapping("/agent")
public class AgentChatController {

    @Resource
    private ExplorerAgentService explorerAgentService;

    @Resource
    private ServiceAgentService serviceAgentService;

    @Resource
    private AgentSessionService sessionService;

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> chat(@RequestBody ChatRequest request, HttpServletResponse response) {
        // 生产若经 nginx 伺服需关闭缓冲；dev 期 Vite proxy 直通
        response.setHeader("X-Accel-Buffering", "no");
        // 铁律 1：servlet 线程取 userId（Reactor 线程上 UserHolder 为空）
        Long userId = UserHolder.getUser().getId();
        if (StrUtil.isBlank(request.getMessage())) {
            return Flux.just(event("error", "消息不能为空"));
        }
        String conversationId = sessionService.resolveConversationId(userId, request.getConversationId());
        // 可变 context：OrderTools.proposeSeckill 回传提议，流结束后发 confirm 事件
        Map<String, Object> toolContext = new ConcurrentHashMap<>();
        toolContext.put("userId", userId);
        Flux<String> content = "service".equalsIgnoreCase(request.getMode())
                ? serviceAgentService.streamChat(conversationId, userId, request.getMessage(), toolContext)
                : explorerAgentService.streamChat(conversationId, userId, request.getMessage(), toolContext);
        return content
                .filter(chunk -> !chunk.isEmpty())
                .map(chunk -> event("message", chunk))
                .concatWith(Flux.defer(() -> {
                    Object proposal = toolContext.get("orderProposal");
                    Flux<ServerSentEvent<String>> confirm = proposal == null ? Flux.empty()
                            : Flux.just(event("confirm", JSONUtil.toJsonStr(proposal)));
                    return confirm.concatWith(Mono.just(event("done", conversationId)));
                }))
                .onErrorResume(e -> {
                    log.error("Agent 对话异常, conversationId={}", conversationId, e);
                    String msg = StrUtil.isBlank(e.getMessage()) ? "服务异常，请稍后重试" : e.getMessage();
                    return Mono.just(event("error", msg));
                });
    }

    @GetMapping("/conversations")
    public Result conversations() {
        Long userId = UserHolder.getUser().getId();
        return Result.ok(sessionService.listConversations(userId));
    }

    @DeleteMapping("/conversations/{id}")
    public Result deleteConversation(@PathVariable("id") String id) {
        Long userId = UserHolder.getUser().getId();
        boolean deleted = sessionService.deleteConversation(userId, id);
        return deleted ? Result.ok() : Result.fail("会话不存在或无权访问");
    }

    private ServerSentEvent<String> event(String name, String data) {
        return ServerSentEvent.<String>builder().event(name).data(data).build();
    }
}