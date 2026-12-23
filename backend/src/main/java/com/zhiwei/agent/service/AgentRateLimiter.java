package com.zhiwei.agent.service;

import com.zhiwei.agent.config.AgentGuardProperties;
import com.zhiwei.utils.RedisConstants;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.Resource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * LLM 调用每用户限流（2026-12-23）：Redis ZSet 滑动窗口 + Lua 原子判限，
 * 防止单用户刷爆模型成本；被限流计入 zhiwei.agent.rate_limited 计数器。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@Service
public class AgentRateLimiter {

    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT;
    static {
        RATE_LIMIT_SCRIPT = new DefaultRedisScript<>();
        RATE_LIMIT_SCRIPT.setLocation(new ClassPathResource("rate_limit.lua"));
        RATE_LIMIT_SCRIPT.setResultType(Long.class);
    }

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private AgentGuardProperties properties;

    @Resource
    private MeterRegistry meterRegistry;

    /**
     * 尝试获取一次调用配额
     */
    public boolean tryAcquire(Long userId) {
        long now = System.currentTimeMillis();
        long windowMs = properties.getWindowSeconds() * 1000L;
        String key = RedisConstants.AGENT_RATE_KEY + userId;
        String member = now + ":" + ThreadLocalRandom.current().nextLong();
        Long result = stringRedisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key),
                String.valueOf(now), String.valueOf(windowMs),
                String.valueOf(properties.getRateLimitPerMinute()), member);
        boolean allowed = result != null && result == 1L;
        if (!allowed) {
            meterRegistry.counter("zhiwei.agent.rate_limited").increment();
        }
        return allowed;
    }

    public int limitPerWindow() {
        return properties.getRateLimitPerMinute();
    }
}
