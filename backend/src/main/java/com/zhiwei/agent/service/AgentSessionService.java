package com.zhiwei.agent.service;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.zhiwei.agent.memory.RedisChatMemoryRepository;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 会话管理（模式无关，Phase 3 从 ExplorerAgentService 拆出）：
 * conversationId 约定 userId:客户端id，服务端强制拼当前用户前缀，防跨用户读历史。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Service
public class AgentSessionService {

    @Resource
    private RedisChatMemoryRepository memoryRepository;

    /**
     * 拼服务端会话 id：userId 前缀 + 客户端 id（空则生成）
     */
    public String resolveConversationId(Long userId, String clientId) {
        String suffix = StrUtil.isBlank(clientId) ? UUID.randomUUID().toString(true) : clientId.trim();
        return userId + ":" + suffix;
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