package com.zhiwei.agent.service;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.zhiwei.agent.memory.RedisChatMemoryRepository;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.Map;

/**
 * 探店助手 Agent 服务（Phase 1）。
 * conversationId 约定 userId:客户端id——服务端强制拼当前用户前缀，防跨用户读历史。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class ExplorerAgentService {

    @Resource
    private ChatClient explorerChatClient;

    @Resource
    private RedisChatMemoryRepository memoryRepository;

    /**
     * 拼服务端会话 id：userId 前缀 + 客户端 id（空则生成）
     */
    public String resolveConversationId(Long userId, String clientId) {
        String suffix = StrUtil.isBlank(clientId) ? UUID.randomUUID().toString(true) : clientId.trim();
        return userId + ":" + suffix;
    }

    /**
     * 流式对话。铁律 1：userId 由 Controller 在 servlet 线程取出后经 toolContext 传入，
     * 工具循环所在的 Reactor 线程不依赖 ThreadLocal。
     */
    public Flux<String> streamChat(String conversationId, Long userId, String message) {
        return explorerChatClient.prompt()
                .user(message)
                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(Map.of("userId", userId))
                .stream()
                .content();
    }

    public List<String> listConversations(Long userId) {
        return memoryRepository.findConversationIdsByUser(userId);
    }

    /**
     * 删除会话（归属校验：只允许删自己前缀的会话）
     */
    public boolean deleteConversation(Long userId, String conversationId) {
        if (StrUtil.isBlank(conversationId) || !conversationId.startsWith(userId + ":")) {
            return false;
        }
        memoryRepository.deleteByConversationId(conversationId);
        return true;
    }
}