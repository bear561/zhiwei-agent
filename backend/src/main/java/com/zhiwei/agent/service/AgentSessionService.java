package com.zhiwei.agent.service;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.ChatMessageView;
import com.zhiwei.agent.dto.ConversationSummary;
import com.zhiwei.agent.memory.RedisChatMemoryRepository;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Collections;
import java.util.regex.Pattern;

/**
 * 会话管理（模式无关，Phase 3 从 ExplorerAgentService 拆出）：
 * conversationId 约定 userId:客户端id，服务端强制拼当前用户前缀，防跨用户读历史。
 * 2026-12-23：补充会话摘要与历史消息查询（前端历史抽屉）。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Slf4j
@Service
public class AgentSessionService {

    private static final int TITLE_MAX_LEN = 24;
    private static final DateTimeFormatter LAST_ACTIVE_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 客户端会话 id 只允许字母数字与 _ -，最长 64：它最终会成为 Redis key 的一部分 */
    private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    /**
     * 会话并发锁：同一会话同时只允许一条生成中的流，TTL 兜底防止异常未释放。
     * TTL（10 分钟）必须大于 spring.mvc.async.request-timeout（5 分钟）+ 收尾余量：流最长 5 分钟会被 MVC 结束，
     * 正常不会出现"请求仍活着但锁先过期"的窗口。
     */
    private static final Duration CONV_LOCK_TTL = Duration.ofMinutes(10);
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    @Resource
    private RedisChatMemoryRepository memoryRepository;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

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

    /**
     * 最近若干条消息（USER/ASSISTANT，供路由理解指代）；调用方须保证 conversationId 归属当前用户
     */
    public List<Message> recentHistory(Long userId, String conversationId, int maxMessages) {
        if (!belongsTo(userId, conversationId) || maxMessages <= 0) {
            return List.of();
        }
        List<Message> all = memoryRepository.findByConversationId(conversationId);
        if (all.size() <= maxMessages) {
            return all;
        }
        return all.subList(all.size() - maxMessages, all.size());
    }

    /**
     * 尝试获取会话级生成锁：成功返回锁 token，已被其他请求占用返回 null
     */
    public String tryLockConversation(String conversationId) {
        String token = UUID.randomUUID().toString(true);
        Boolean ok = stringRedisTemplate.opsForValue()
                .setIfAbsent(RedisConstants.AGENT_CONV_LOCK_KEY + conversationId, token, CONV_LOCK_TTL);
        return Boolean.TRUE.equals(ok) ? token : null;
    }

    /**
     * 释放会话锁：比对 token 再删除，避免误删其他请求后来获取的锁（可在任意线程调用）
     */
    public void unlockConversation(String conversationId, String token) {
        if (StrUtil.isBlank(token)) {
            return;
        }
        try {
            stringRedisTemplate.execute(UNLOCK_SCRIPT,
                    Collections.singletonList(RedisConstants.AGENT_CONV_LOCK_KEY + conversationId), token);
        } catch (Exception e) {
            log.warn("释放会话锁失败, conversationId={}: {}", conversationId, e.getMessage());
        }
    }

    private String titleOf(String text) {
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() > TITLE_MAX_LEN ? flat.substring(0, TITLE_MAX_LEN) + "…" : flat;
    }
}
