package com.zhiwei.agent.service;

import jakarta.annotation.Resource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 探店助手 Agent 服务（Phase 1）。
 * 铁律 1：userId 由 Controller 在 servlet 线程取出后经 toolContext 传入，
 * 工具循环所在的 Reactor 线程不依赖 ThreadLocal。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class ExplorerAgentService {

    @Resource
    private ChatClient explorerChatClient;

    public Flux<String> streamChat(String conversationId, Long userId, String message,
                                   Map<String, Object> toolContext) {
        return ChatStreamSupport.toContent(explorerChatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(toolContext)
                .stream()
                .chatResponse(), toolContext);
    }
}