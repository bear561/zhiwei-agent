package com.zhiwei.agent;

import com.zhiwei.agent.controller.AgentChatController;
import com.zhiwei.agent.dto.ChatRequest;
import com.zhiwei.agent.dto.UsageSink;
import com.zhiwei.agent.service.AgentRateLimiter;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.agent.service.AgentUsageService;
import com.zhiwei.dto.UserDTO;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Agent 护栏测试（2026-12-23）：
 * Lua 滑动窗口限流（超过配额被拒且计入 429 计数）、token 用量账本累加、chat 直接返回友好限流错误事件、
 * Actuator health 公开可达。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
@AutoConfigureMockMvc
class AgentGuardTest {

    private static final long RATE_USER = 9_500_001L;
    private static final long USAGE_USER = 9_500_002L;
    private static final long CHAT_USER = 9_500_003L;
    private static final long SINK_USER = 9_500_004L;

    @Resource
    private AgentRateLimiter rateLimiter;

    @Resource
    private AgentUsageService usageService;

    @Resource
    private AgentChatController agentChatController;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private MockMvc mockMvc;

    @Resource
    private AgentSessionService sessionService;

    @AfterEach
    void cleanup() {
        UserHolder.removeUser();
        stringRedisTemplate.delete(RedisConstants.AGENT_RATE_KEY + RATE_USER);
        stringRedisTemplate.delete(RedisConstants.AGENT_RATE_KEY + CHAT_USER);
        stringRedisTemplate.delete(RedisConstants.AGENT_USAGE_KEY + USAGE_USER);
        stringRedisTemplate.delete(RedisConstants.AGENT_USAGE_KEY + SINK_USER);
    }

    @Test
    void rateLimiter_allowsWithinQuota_thenRejects() {
        stringRedisTemplate.delete(RedisConstants.AGENT_RATE_KEY + RATE_USER);
        int limit = rateLimiter.limitPerWindow();
        assertTrue(limit >= 1);
        for (int i = 0; i < limit; i++) {
            assertTrue(rateLimiter.tryAcquire(RATE_USER), "第 " + (i + 1) + " 次应放行");
        }
        assertFalse(rateLimiter.tryAcquire(RATE_USER), "超过每分钟配额应被拒绝");
        Long size = stringRedisTemplate.opsForZSet().zCard(RedisConstants.AGENT_RATE_KEY + RATE_USER);
        assertEquals(limit, size.intValue(), "窗口 ZSet 仅保留放行请求");
    }

    @Test
    void usageService_accumulatesTokensAndRequests() {
        stringRedisTemplate.delete(RedisConstants.AGENT_USAGE_KEY + USAGE_USER);
        Usage usage = new Usage() {
            @Override
            public Integer getPromptTokens() {
                return 120;
            }

            @Override
            public Integer getCompletionTokens() {
                return 45;
            }

            @Override
            public Object getNativeUsage() {
                return null;
            }
        };
        UsageSink sink = new UsageSink();
        sink.capture(usage);
        usageService.record(USAGE_USER, sink);
        usageService.record(USAGE_USER, new UsageSink()); // 无 usage 时仅累计请求数

        Map<String, Long> data = usageService.getUsage(USAGE_USER);
        assertEquals(2L, data.get("requests"));
        assertEquals(120L, data.get("promptTokens"));
        assertEquals(45L, data.get("completionTokens"));
        assertEquals(165L, data.get("totalTokens"));
        assertTrue(stringRedisTemplate.getExpire(RedisConstants.AGENT_USAGE_KEY + USAGE_USER) > 0);
    }

    @Test
    void chatOverQuota_returnsFriendlyErrorEventWithoutCallingLlm() {
        stringRedisTemplate.delete(RedisConstants.AGENT_RATE_KEY + CHAT_USER);
        for (int i = 0; i < rateLimiter.limitPerWindow(); i++) {
            assertTrue(rateLimiter.tryAcquire(CHAT_USER));
        }
        UserDTO user = new UserDTO();
        user.setId(CHAT_USER);
        user.setNickName("guard-tester");
        UserHolder.saveUser(user);

        ChatRequest request = new ChatRequest();
        request.setMessage("帮我抢券");
        request.setMode("auto");
        List<ServerSentEvent<String>> events = agentChatController
                .chat(request, new MockHttpServletResponse())
                .collectList().block();
        assertNotNull(events);
        assertEquals(1, events.size());
        assertEquals("error", events.get(0).event());
        assertTrue(events.get(0).data().contains("请求太频繁"));
    }

    @Test
    void usageSink_addsRouterTokensAndGlobalUsageIsCounted() {
        long globalBefore = usageService.globalTokensToday();
        stringRedisTemplate.delete(RedisConstants.AGENT_USAGE_KEY + SINK_USER);
        UsageSink sink = new UsageSink();
        sink.addTokens(50, 20);
        usageService.record(SINK_USER, sink);
        assertEquals(50, sink.promptTokens());
        assertEquals(20, sink.completionTokens());
        assertEquals(50L, usageService.getUsage(SINK_USER).get("promptTokens"));
        assertEquals(20L, usageService.getUsage(SINK_USER).get("completionTokens"));
        assertEquals(globalBefore + 70, usageService.globalTokensToday(), "全站每日用量应累加本次 token");
    }

    @Test
    void failedCalls_areCountedIntoBudgetEstimate() {
        long globalBefore = usageService.globalTokensToday();
        stringRedisTemplate.delete(RedisConstants.AGENT_USAGE_KEY + SINK_USER);
        usageService.recordFailure(SINK_USER, 250);
        Map<String, Long> data = usageService.getUsage(SINK_USER);
        assertEquals(1L, data.get("requests"));
        assertEquals(1L, data.get("failedRequests"));
        assertEquals(250L, data.get("failedTokens"));
        assertEquals(globalBefore + 250, usageService.globalTokensToday(), "失败估算 token 应计入每日预算");
    }

    @Test
    void busyConversation_isRejectedBeforeCallingLlm() {
        long user = 9_500_005L;
        String cid = user + ":busy";
        String rateKey = RedisConstants.AGENT_RATE_KEY + user;
        stringRedisTemplate.delete(rateKey);
        stringRedisTemplate.delete(RedisConstants.AGENT_CONV_LOCK_KEY + cid);
        UserDTO dto = new UserDTO();
        dto.setId(user);
        dto.setNickName("busy-tester");
        UserHolder.saveUser(dto);
        String token = sessionService.tryLockConversation(cid);
        try {
            assertNotNull(token);
            ChatRequest request = new ChatRequest();
            request.setMessage("帮我签到");
            request.setConversationId(cid);
            request.setMode("auto");
            List<ServerSentEvent<String>> events = agentChatController
                    .chat(request, new MockHttpServletResponse())
                    .collectList().block();
            assertNotNull(events);
            assertEquals(1, events.size());
            assertEquals("error", events.get(0).event());
            assertTrue(events.get(0).data().contains("正在处理上一条消息"));
        } finally {
            sessionService.unlockConversation(cid, token);
            stringRedisTemplate.delete(rateKey);
            UserHolder.removeUser();
        }
    }

    @Test
    void actuatorHealth_isPubliclyReachable() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
