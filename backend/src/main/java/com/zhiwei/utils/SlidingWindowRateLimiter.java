package com.zhiwei.utils;

import jakarta.annotation.Resource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 通用 Redis ZSet 滑动窗口限流（复用 rate_limit.lua）：
 * {@link #tryAcquire} 原子判限并占用一个名额，用于发码频率、登录失败次数等场景；
 * {@link #count} 只统计窗口内次数不占用名额，{@link #record} 只记录一次事件。
 * 键格式由调用方决定（建议放 RedisConstants），窗口过期由 Lua 的 PEXPIRE 维护。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Component
public class SlidingWindowRateLimiter {

    private static final DefaultRedisScript<Long> RATE_LIMIT_SCRIPT;

    static {
        RATE_LIMIT_SCRIPT = new DefaultRedisScript<>();
        RATE_LIMIT_SCRIPT.setLocation(new ClassPathResource("rate_limit.lua"));
        RATE_LIMIT_SCRIPT.setResultType(Long.class);
    }

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 尝试占用一个名额：窗口内已达到 limit 则拒绝
     */
    public boolean tryAcquire(String key, int limit, int windowSeconds) {
        long now = System.currentTimeMillis();
        String member = now + ":" + ThreadLocalRandom.current().nextLong();
        Long result = stringRedisTemplate.execute(RATE_LIMIT_SCRIPT, List.of(key),
                String.valueOf(now), String.valueOf(windowSeconds * 1000L), String.valueOf(limit), member);
        return result != null && result == 1L;
    }

    /**
     * 窗口内已记录的次数（不占用名额）
     */
    public long count(String key, int windowSeconds) {
        stringRedisTemplate.opsForZSet().removeRangeByScore(key, Double.NEGATIVE_INFINITY,
                System.currentTimeMillis() - windowSeconds * 1000L);
        Long size = stringRedisTemplate.opsForZSet().zCard(key);
        return size == null ? 0 : size;
    }

    /**
     * 记录一次事件（如登录失败），并刷新窗口过期
     */
    public void record(String key, int windowSeconds) {
        long now = System.currentTimeMillis();
        stringRedisTemplate.opsForZSet().add(key, now + ":" + ThreadLocalRandom.current().nextLong(), now);
        stringRedisTemplate.expire(key, windowSeconds + 1L, java.util.concurrent.TimeUnit.SECONDS);
    }

    /**
     * 清空某个键的计数（登录成功后调用，避免历史失败累计误锁）
     */
    public void reset(String key) {
        stringRedisTemplate.delete(key);
    }
}
