package com.zhiwei.agent.service;

import com.zhiwei.agent.config.AgentGuardProperties;
import com.zhiwei.utils.SlidingWindowRateLimiter;
import com.zhiwei.utils.RedisConstants;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

/**
 * LLM 调用每用户限流（2026-12-23）：Redis ZSet 滑动窗口 + Lua 原子判限，
 * 防止单用户刷爆模型成本；被限流计入 zhiwei.agent.rate_limited 计数器。
 * 底层脚本复用 {@link SlidingWindowRateLimiter}（登录防护等场景共用）。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@Service
public class AgentRateLimiter {

    @Resource
    private SlidingWindowRateLimiter rateLimiter;

    @Resource
    private AgentGuardProperties properties;

    @Resource
    private MeterRegistry meterRegistry;

    /**
     * 尝试获取一次调用配额
     */
    public boolean tryAcquire(Long userId) {
        String key = RedisConstants.AGENT_RATE_KEY + userId;
        boolean allowed = rateLimiter.tryAcquire(key, properties.getRateLimitPerMinute(), properties.getWindowSeconds());
        if (!allowed) {
            meterRegistry.counter("zhiwei.agent.rate_limited").increment();
        }
        return allowed;
    }

    /**
     * 全站级滑动窗口限流：所有用户共享一个配额，防止整体调用量把模型成本打爆
     */
    public boolean tryAcquireGlobal() {
        boolean allowed = rateLimiter.tryAcquire(RedisConstants.AGENT_RATE_GLOBAL_KEY,
                properties.getGlobalRateLimitPerMinute(), properties.getWindowSeconds());
        if (!allowed) {
            meterRegistry.counter("zhiwei.agent.rate_limited").increment();
        }
        return allowed;
    }

    public int limitPerWindow() {
        return properties.getRateLimitPerMinute();
    }
}
