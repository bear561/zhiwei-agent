package com.zhiwei.agent;

import com.zhiwei.agent.dto.ChatMessageView;
import com.zhiwei.agent.dto.ConversationSummary;
import com.zhiwei.agent.memory.RedisChatMemoryRepository;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 会话归属与历史回放测试（2026-12-23）：
 * 用户前缀隔离、摘要标题截断、历史消息带 route/ui 持久化还原。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
class AgentSessionServiceTest {

    private static final long OWNER = 9_400_001L;
    private static final long OTHER = 9_400_002L;
    private static final String CONV_ID = OWNER + ":sessiontest";

    @Resource
    private AgentSessionService sessionService;

    @Resource
    private RedisChatMemoryRepository memoryRepository;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @AfterEach
    void cleanup() {
        stringRedisTemplate.delete("agent:chat:mem:" + CONV_ID);
    }

    @Test
    void conversationSummary_messagesAndOwnership() {
        String longQuestion = "附近有什么好吃的川菜馆子推荐一下，最好离得近一点，人均不要太高";
        memoryRepository.saveAll(CONV_ID, List.of(
                new UserMessage(longQuestion),
                new AssistantMessage("附近这几家川菜评分不错，需要我帮你看看优惠券吗？")
        ));
        memoryRepository.annotateLastAssistant(CONV_ID,
                "{\"agent\":\"ORDER\",\"reason\":\"跨轮指代秒杀\"}",
                "{\"shops\":[{\"id\":1,\"name\":\"测试店\"}]}",
                "{\"model\":\"test-model\",\"latency\":{\"routeMs\":5},\"usage\":{\"promptTokens\":100,\"completionTokens\":20},"
                        + "\"tools\":[{\"name\":\"nearbyShops\",\"args\":\"{}\",\"durationMs\":12,\"ok\":true}]}");

        // 摘要：标题取首条用户消息并截断，消息数/活跃时间非空
        List<ConversationSummary> summaries = sessionService.listConversations(OWNER);
        ConversationSummary summary = summaries.stream()
                .filter(s -> CONV_ID.equals(s.id()))
                .findFirst().orElse(null);
        assertNotNull(summary, "应能查到本用户会话摘要");
        assertTrue(summary.title().endsWith("…"), "长标题应截断加省略号");
        assertEquals(24, summary.title().length() - 1, "标题正文最多 24 字");
        assertEquals(2, summary.messageCount());
        assertTrue(summary.lastActiveAt().matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}"));
        assertTrue(sessionService.listConversations(OTHER).stream().noneMatch(s -> CONV_ID.equals(s.id())),
                "其他用户不能看到此会话");

        // 历史回放：role 映射 + route/ui 还原
        List<ChatMessageView> messages = sessionService.listMessages(OWNER, CONV_ID);
        assertEquals(2, messages.size());
        assertEquals("user", messages.get(0).role());
        assertEquals("assistant", messages.get(1).role());
        assertTrue(messages.get(0).route() == null && messages.get(0).ui() == null);
        assertTrue(messages.get(1).route() instanceof Map<?, ?> route && "ORDER".equals(route.get("agent")));
        Object ui = messages.get(1).ui();
        assertTrue(ui instanceof Map<?, ?> map && map.get("shops") instanceof List<?>);
        assertEquals(1, ((List<?>) ((Map<?, ?>) ui).get("shops")).size());
        // 调用链回放：工具调用与 token 用量可还原
        Object trace = messages.get(1).trace();
        assertTrue(trace instanceof Map<?, ?> t && "test-model".equals(t.get("model")));
        assertEquals(1, ((List<?>) ((Map<?, ?>) trace).get("tools")).size());
        assertEquals(100, ((Map<?, ?>) ((Map<?, ?>) trace).get("usage")).get("promptTokens"));
        assertTrue(messages.get(0).trace() == null, "用户消息不应带调用链");
    }

    @Test
    void ownershipAndIdempotentResolution() {
        String convId = OWNER + ":abc";
        // 跨用户：不归属、读消息为空、删除失败
        assertFalse(sessionService.belongsTo(OTHER, convId));
        assertTrue(sessionService.listMessages(OTHER, convId).isEmpty());
        assertFalse(sessionService.deleteConversation(OTHER, convId));

        // 会话 id：已是本人前缀则幂等；否则补前缀
        assertEquals(convId, sessionService.resolveConversationId(OWNER, convId));
        assertEquals(OWNER + ":abc", sessionService.resolveConversationId(OWNER, "abc"));
        String generated = sessionService.resolveConversationId(OWNER, null);
        assertTrue(generated.startsWith(OWNER + ":") && generated.length() > (OWNER + ":").length());
        // 含非法字符（如他人前缀的冒号）或超长的 id 不得进入 Redis key，一律当作新会话
        String otherPrefixed = sessionService.resolveConversationId(OWNER, OTHER + ":abc");
        assertTrue(otherPrefixed.startsWith(OWNER + ":") && !otherPrefixed.contains(":abc"),
                "他人前缀的 id 不得被直接复用");
        assertTrue(otherPrefixed.substring((OWNER + ":").length()).matches("[A-Za-z0-9_-]{1,64}"));
        String tooLong = sessionService.resolveConversationId(OWNER, "a".repeat(100));
        assertTrue(tooLong.startsWith(OWNER + ":") && tooLong.length() <= (OWNER + ":").length() + 64);

        // 本人删除成功，记忆键移除
        assertTrue(sessionService.deleteConversation(OWNER, convId));
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey("agent:chat:mem:" + convId)));
    }

    @Test
    void annotationsOfEarlierRounds_surviveLaterSaves() {
        String conv = OWNER + ":mergetest";
        try {
            // 第 1 轮：写入并标注 route/ui/trace
            memoryRepository.saveAll(conv, List.of(new UserMessage("附近有什么"), new AssistantMessage("第一家回复")));
            memoryRepository.annotateLastAssistant(conv,
                    "{\"agent\":\"EXPLORER\",\"reason\":\"找店\"}",
                    "{\"shops\":[{\"id\":1,\"name\":\"测试店\"}]}",
                    "{\"tools\":[{\"name\":\"nearbyShops\"}]}");

            // 第 2 轮：ChatMemory 从仓储读出的只是 Message（不含扩展字段），追加两条后再 saveAll
            List<Message> messages = new ArrayList<>(memoryRepository.findByConversationId(conv));
            messages.add(new UserMessage("订单状态3是什么"));
            messages.add(new AssistantMessage("已核销"));
            memoryRepository.saveAll(conv, messages);
            memoryRepository.annotateLastAssistant(conv,
                    "{\"agent\":\"SERVICE\",\"reason\":\"规则解读\"}",
                    null,
                    "{\"tools\":[]}");

            // 历史回放：两轮的展示标注都还在
            List<ChatMessageView> views = sessionService.listMessages(OWNER, conv);
            assertEquals(4, views.size());
            assertTrue(views.get(1).route() instanceof Map<?, ?> r1 && "EXPLORER".equals(r1.get("agent")),
                    "第 1 轮的路由徽标不应被下一轮保存抹掉");
            assertNotNull(views.get(1).ui(), "第 1 轮的店铺卡片不应丢失");
            assertNotNull(views.get(1).trace(), "第 1 轮的调用链不应丢失");
            assertTrue(views.get(3).route() instanceof Map<?, ?> r2 && "SERVICE".equals(r2.get("agent")));
            assertTrue(views.get(2).route() == null, "用户消息不带展示标注");
        } finally {
            stringRedisTemplate.delete("agent:chat:mem:" + conv);
        }
    }

    @Test
    void conversationLock_isExclusiveAndTokenChecked() {
        String conv = OWNER + ":locktest";
        String key = RedisConstants.AGENT_CONV_LOCK_KEY + conv;
        stringRedisTemplate.delete(key);
        try {
            String token = sessionService.tryLockConversation(conv);
            assertNotNull(token, "首次应获取到会话锁");
            assertNull(sessionService.tryLockConversation(conv), "同一会话并发请求应获取失败");
            sessionService.unlockConversation(conv, "wrong-token");
            assertNotNull(stringRedisTemplate.opsForValue().get(key), "错误 token 不应释放锁");
            sessionService.unlockConversation(conv, token);
            assertNull(stringRedisTemplate.opsForValue().get(key), "正确 token 应释放锁");
        } finally {
            stringRedisTemplate.delete(key);
        }
    }

    @Test
    void recentHistory_returnsTailAndEnforcesOwnership() {
        String conv = OWNER + ":historytest";
        try {
            memoryRepository.saveAll(conv, List.of(
                    new UserMessage("第一问"), new AssistantMessage("第一答"),
                    new UserMessage("第二问"), new AssistantMessage("第二答")));
            List<Message> tail = sessionService.recentHistory(OWNER, conv, 2);
            assertEquals(2, tail.size());
            assertEquals("第二问", tail.get(0).getText());
            assertEquals("第二答", tail.get(1).getText());
            assertTrue(sessionService.recentHistory(OTHER, conv, 2).isEmpty(), "他人会话不返回历史");
        } finally {
            stringRedisTemplate.delete("agent:chat:mem:" + conv);
        }
    }
}
