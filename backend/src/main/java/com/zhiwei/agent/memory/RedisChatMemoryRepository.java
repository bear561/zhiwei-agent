package com.zhiwei.agent.memory;

import cn.hutool.json.JSONUtil;
import com.zhiwei.agent.config.AgentProperties;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * 基于 Redis LIST 的聊天记忆仓储（Spring AI 1.1 无内置 Redis 实现）。
 * 键：agent:chat:mem:&lt;conversationId&gt;，元素为 JSON {messageType, text}；
 * saveAll 用 pipeline DEL+RPUSH+EXPIRE 重写（pipeline 非事务，中间态可能为空列表）；遍历用 SCAN 不用 KEYS。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Component
public class RedisChatMemoryRepository implements ChatMemoryRepository {

    private static final String KEY_PREFIX = "agent:chat:mem:";

    private final StringRedisTemplate stringRedisTemplate;
    private final long ttlSeconds;

    public RedisChatMemoryRepository(StringRedisTemplate stringRedisTemplate, AgentProperties properties) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.ttlSeconds = Duration.ofDays(properties.getTtlDays()).getSeconds();
    }

    @Override
    public List<String> findConversationIds() {
        return scanConversationIds(KEY_PREFIX + "*");
    }

    /**
     * 只列指定用户的会话（conversationId 约定 userId:客户端id，防跨用户读历史）
     */
    public List<String> findConversationIdsByUser(Long userId) {
        return scanConversationIds(KEY_PREFIX + userId + ":*");
    }

    private List<String> scanConversationIds(String pattern) {
        List<String> ids = new ArrayList<>();
        ScanOptions options = ScanOptions.scanOptions().match(pattern).count(200).build();
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                ids.add(cursor.next().substring(KEY_PREFIX.length()));
            }
        }
        return ids;
    }

    @Override
    public List<Message> findByConversationId(String conversationId) {
        List<String> entries = stringRedisTemplate.opsForList().range(KEY_PREFIX + conversationId, 0, -1);
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        List<Message> messages = new ArrayList<>(entries.size());
        for (String json : entries) {
            Message message = toMessage(JSONUtil.toBean(json, MemoryEntry.class));
            if (message != null) {
                messages.add(message);
            }
        }
        return messages;
    }

    private Message toMessage(MemoryEntry entry) {
        if (entry == null || entry.getText() == null) {
            return null;
        }
        return switch (entry.getMessageType()) {
            case "USER" -> new UserMessage(entry.getText());
            case "ASSISTANT" -> new AssistantMessage(entry.getText());
            case "SYSTEM" -> new SystemMessage(entry.getText());
            // TOOL 等中间消息不进长期记忆
            default -> null;
        };
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {
        // Spring AI 的 ChatMemory 只保存 Message（文本），route/ui/trace 这类展示标注挂在 MemoryEntry 扩展字段上；
        // 每轮 saveAll 都会按 Message 重写列表，若不回填，上一轮及更早的标注会被覆盖丢失（历史回放时卡片/徽标/调用链消失）。
        // 这里按助手消息的顺序与文本，把已有条目的展示标注合并回来；新的一轮再由 annotateLastAssistant 补写。
        List<MemoryEntry> existingAssistants = new ArrayList<>();
        for (MemoryEntry entry : findEntriesByConversationId(conversationId)) {
            if ("ASSISTANT".equals(entry.getMessageType())) {
                existingAssistants.add(entry);
            }
        }
        boolean[] reused = new boolean[existingAssistants.size()];
        int searchFrom = 0;
        List<MemoryEntry> merged = new ArrayList<>(messages.size());
        for (Message message : messages) {
            String type = message.getMessageType().name();
            String text = message.getText();
            String route = null;
            String ui = null;
            String trace = null;
            if ("ASSISTANT".equals(type) && text != null) {
                for (int i = searchFrom; i < existingAssistants.size(); i++) {
                    MemoryEntry candidate = existingAssistants.get(i);
                    if (!reused[i] && text.equals(candidate.getText())) {
                        reused[i] = true;
                        searchFrom = i + 1;
                        route = candidate.getRoute();
                        ui = candidate.getUi();
                        trace = candidate.getTrace();
                        break;
                    }
                }
            }
            merged.add(new MemoryEntry(type, text, route, ui, trace));
        }
        byte[] rawKey = (KEY_PREFIX + conversationId).getBytes(StandardCharsets.UTF_8);
        byte[][] rawValues = merged.stream()
                .map(e -> JSONUtil.toJsonStr(e).getBytes(StandardCharsets.UTF_8))
                .toArray(byte[][]::new);
        stringRedisTemplate.executePipelined((RedisCallback<Object>) connection -> {
            connection.keyCommands().del(rawKey);
            if (rawValues.length > 0) {
                connection.listCommands().rPush(rawKey, rawValues);
            }
            connection.keyCommands().expire(rawKey, ttlSeconds);
            return null;
        });
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        stringRedisTemplate.delete(KEY_PREFIX + conversationId);
    }

    /**
     * 会话原始记忆条目（含扩展字段 route/ui），供历史消息接口回放结构化卡片
     */
    public List<MemoryEntry> findEntriesByConversationId(String conversationId) {
        List<String> entries = stringRedisTemplate.opsForList().range(KEY_PREFIX + conversationId, 0, -1);
        if (entries == null || entries.isEmpty()) {
            return List.of();
        }
        List<MemoryEntry> result = new ArrayList<>(entries.size());
        for (String json : entries) {
            MemoryEntry entry = JSONUtil.toBean(json, MemoryEntry.class);
            if (entry != null) {
                result.add(entry);
            }
        }
        return result;
    }

    /**
     * 给本轮最后一条 ASSISTANT 记忆补挂结构化展示数据（route/ui 原始 JSON 字符串）。
     * 只用于前端还原卡片，不参与模型上下文（toMessage 忽略这两个字段）。
     */
    public void annotateLastAssistant(String conversationId, String routeJson, String uiJson, String traceJson) {
        if (routeJson == null && uiJson == null && traceJson == null) {
            return;
        }
        String key = KEY_PREFIX + conversationId;
        List<String> entries = stringRedisTemplate.opsForList().range(key, 0, -1);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        for (int i = entries.size() - 1; i >= 0; i--) {
            MemoryEntry entry = JSONUtil.toBean(entries.get(i), MemoryEntry.class);
            if (entry != null && "ASSISTANT".equals(entry.getMessageType())) {
                entry.setRoute(routeJson);
                entry.setUi(uiJson);
                entry.setTrace(traceJson);
                stringRedisTemplate.opsForList().set(key, i, JSONUtil.toJsonStr(entry));
                return;
            }
        }
    }

    /**
     * 会话记忆键的剩余 TTL（秒）；键不存在 -2、无过期 -1 原样返回
     */
    public long getExpireSeconds(String conversationId) {
        Long ttl = stringRedisTemplate.getExpire(KEY_PREFIX + conversationId, TimeUnit.SECONDS);
        return ttl == null ? -2L : ttl;
    }

    /**
     * 记忆键统一 TTL（秒），用于由剩余 TTL 反推最后活跃时间
     */
    public long getTtlSeconds() {
        return ttlSeconds;
    }

    /**
     * LIST 元素序列化结构
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MemoryEntry {
        private String messageType;
        private String text;
        /** 本轮路由决策 JSON（仅助手消息，展示用，不进模型上下文） */
        private String route;
        /** 本轮结构化卡片 JSON（{shops,orders}，仅助手消息，展示用，不进模型上下文） */
        private String ui;
        /** 本轮调用链 JSON（工具调用/token/延迟，仅助手消息，展示用，不进模型上下文） */
        private String trace;

        public MemoryEntry(String messageType, String text) {
            this(messageType, text, null, null, null);
        }
    }
}
