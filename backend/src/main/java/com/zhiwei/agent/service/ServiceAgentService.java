package com.zhiwei.agent.service;

import jakarta.annotation.Resource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 客服 Agent 服务（Phase 3）：与探店助手共享同一 conversationId 记忆，
 * 跨模式上下文可衔接（Phase 4 路由复用）。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Service
public class ServiceAgentService {

    @Resource
    private ChatClient serviceChatClient;

    public Flux<String> streamChat(String conversationId, Long userId, String message,
                                   Map<String, Object> toolContext) {
        return ChatStreamSupport.toContent(serviceChatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(toolContext)
                .stream()
                .chatResponse(), toolContext);
    }
}