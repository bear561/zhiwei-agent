package com.zhiwei.agent.service;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.ChatMessageView;
import com.zhiwei.agent.dto.ConversationSummary;
import com.zhiwei.agent.memory.RedisChatMemoryRepository;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 会话管理（模式无关，Phase 3 从 ExplorerAgentService 拆出）：
 * conversationId 约定 userId:客户端id，服务端强制拼当前用户前缀，防跨用户读历史。
 * 2026-12-23：补充会话摘要与历史消息查询（前端历史抽屉）。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Service
public class AgentSessionService {

    private static final int TITLE_MAX_LEN = 24;
    private static final DateTimeFormatter LAST_ACTIVE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 客户端会话 id 只允许字母数字与 _ -，最长 64：它最终会成为 Redis key 的一部分 */
    private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");

    @Resource
    private RedisChatMemoryRepository memoryRepository;

    @Resource
    private ObjectMapper objectMapper;

    /**
     * 拼服务端会话 id：userId 前缀 + 客户端 id（空则生成）。
     * 已是本人前缀的完整 id（历史会话恢复场景）原样返回，保证幂等。
     */
    public String resolveConversationId(Long userId, String clientId) {
        if (StrUtil.isBlank(clientId)) {
            return userId + ":" + UUID.randomUUID().toString(true);
        }
        String trimmed = clientId.trim();
        if (trimmed.startsWith(userId + ":")) {
            trimmed = trimmed.substring((userId + ":").length());
        }
        // 格式不合法（含空白/换行/超长等）一律当作新会话，不让任意字符串进入 Redis key
        if (!CLIENT_ID_PATTERN.matcher(trimmed).matches()) {
            return userId + ":" + UUID.randomUUID().toString(true);
        }
        return userId + ":" + trimmed;
    }

    /**
     * 归属校验：只允许访问自己前缀的会话（防跨用户读/删历史）
     */
    public boolean belongsTo(Long userId, String conversationId) {
        return StrUtil.isNotBlank(conversationId) && conversationId.startsWith(userId + ":");
    }

    /**
     * 会话摘要列表（按最后活跃时间倒序）：标题取首条用户消息截断，
     * 最后活跃时间由记忆键剩余 TTL 反推（TTL 每次保存重置）。
     */
    public List<ConversationSummary> listConversations(Long userId) {
        List<ConversationSummary> summaries = new ArrayList<>();
        long ttlTotal = memoryRepository.getTtlSeconds();
        for (String id : memoryRepository.findConversationIdsByUser(userId)) {
            List<Message> messages = memoryRepository.findByConversationId(id);
            if (messages.isEmpty()) {
                continue;
            }
            String title = messages.stream()
                    .filter(m -> m.getMessageType() == MessageType.USER)
                    .map(Message::getText)
                    .filter(StrUtil::isNotBlank)
                    .findFirst()
                    .map(this::titleOf)
                    .orElse("新对话");
            long remain = memoryRepository.getExpireSeconds(id);
            long elapsed = remain > 0 && ttlTotal > remain ? ttlTotal - remain : 0;
            String lastActiveAt = LocalDateTime.now().minusSeconds(elapsed).format(LAST_ACTIVE_FORMAT);
            summaries.add(new ConversationSummary(id, title, messages.size(), lastActiveAt));
        }
        summaries.sort(Comparator.comparing(ConversationSummary::lastActiveAt).reversed());
        return summaries;
    }

    /**
     * 历史消息（仅 USER/ASSISTANT 文本 + 该轮助手回复的 route/ui/trace 结构化展示数据）：
     * 调用方须先用 {@link #belongsTo} 校验归属
     */
    public List<ChatMessageView> listMessages(Long userId, String conversationId) {
        if (!belongsTo(userId, conversationId)) {
            return List.of();
        }
        return memoryRepository.findEntriesByConversationId(conversationId).stream()
                .filter(e -> "USER".equals(e.getMessageType()) || "ASSISTANT".equals(e.getMessageType()))
                .map(e -> new ChatMessageView(
                        "USER".equals(e.getMessageType()) ? "user" : "assistant",
                        e.getText(),
                        parseJson(e.getRoute()),
                        parseJson(e.getUi()),
                        parseJson(e.getTrace())))
                .toList();
    }

    /**
     * 给本轮助手记忆补挂 route/ui/trace（前端返回对话或恢复历史时还原卡片、路由徽标与调用链）
     */
    public void annotateLastAssistant(String conversationId, String routeJson, String uiJson, String traceJson) {
        memoryRepository.annotateLastAssistant(conversationId, routeJson, uiJson, traceJson);
    }

    private Object parseJson(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, Object.class);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 删除会话（归属校验：只允许删自己前缀的会话）
     */
    public boolean deleteConversation(Long userId, String conversationId) {
        if (!belongsTo(userId, conversationId)) {
            return false;
        }
        memoryRepository.deleteByConversationId(conversationId);
        return true;
    }

    private String titleOf(String text) {
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > TITLE_MAX_LEN ? flat.substring(0, TITLE_MAX_LEN) + "…" : flat;
    }
}
