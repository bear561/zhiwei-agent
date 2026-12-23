package com.zhiwei.agent.service;

import jakarta.annotation.Resource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 订单专家 Agent 服务（Phase 4）：订单查询/秒杀提议从客服拆出的专职专家。
 * 与探店/客服共享同一 conversationId 记忆，跨 Agent 指代可衔接。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Service
public class OrderAgentService {

    @Resource
    private ChatClient orderChatClient;

    public Flux<String> streamChat(String conversationId, Long userId, String message,
                                   Map<String, Object> toolContext) {
        return ChatStreamSupport.toContent(orderChatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(toolContext)
                .stream()
                .chatResponse(), toolContext);
    }
}