package com.zhiwei.agent.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.RouteDecision;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Agent 分发器（Phase 4）：按路由决策分发到三个专家（共享同一 conversationId 记忆）。
 * 路由决策 LPUSH+LTRIM 记入 agent:route:log（可观测性演示，保留 200 条）。
 * 2026-12-29：不再记录用户消息原文（隐私），只记长度；日志键设置 7 天过期，避免无限堆积。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Slf4j
@Service
public class AgentDispatcher {

    private static final int LOG_KEEP = 200;

    @Resource
    private ExplorerAgentService explorerAgentService;

    @Resource
    private ServiceAgentService serviceAgentService;

    @Resource
    private OrderAgentService orderAgentService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private ObjectMapper objectMapper;

    public Flux<String> dispatch(RouteDecision decision, String conversationId, Long userId,
                                 String message, Map<String, Object> toolContext) {
        recordLog(decision, conversationId, userId, message);
        return switch (decision.agent()) {
            case SERVICE -> serviceAgentService.streamChat(conversationId, userId, message, toolContext);
            case ORDER -> orderAgentService.streamChat(conversationId, userId, message, toolContext);
            default -> explorerAgentService.streamChat(conversationId, userId, message, toolContext);
        };
    }

    private void recordLog(RouteDecision decision, String conversationId, Long userId, String message) {
        try {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("time", LocalDateTime.now().toString());
            entry.put("userId", userId);
            entry.put("conversationId", conversationId);
            entry.put("agent", decision.agent().name());
            entry.put("reason", decision.reason());
            entry.put("messageLength", message.length());
            String json = objectMapper.writeValueAsString(entry);
            stringRedisTemplate.opsForList().leftPush(RedisConstants.AGENT_ROUTE_LOG_KEY, json);
            stringRedisTemplate.opsForList().trim(RedisConstants.AGENT_ROUTE_LOG_KEY, 0, LOG_KEEP - 1);
            stringRedisTemplate.expire(RedisConstants.AGENT_ROUTE_LOG_KEY, Duration.ofDays(7));
        } catch (Exception e) {
            // 日志失败不影响对话主路径
            log.warn("路由日志写入失败: {}", e.getMessage());
        }
    }
}
