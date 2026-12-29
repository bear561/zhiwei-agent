package com.zhiwei.agent.service;

import com.zhiwei.agent.config.AgentGuardProperties;
import com.zhiwei.agent.dto.UsageSink;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * LLM 用量账本（2026-12-23）：每用户 Hash agent:usage:<userId>
 * 记录 requests / promptTokens / completionTokens / totalTokens；
 * 仅在 provider 返回 usage 时累加 token（流式需 stream-usage=true），请求数始终累加。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@Service
public class AgentUsageService {

    private static final String F_REQUESTS = "requests";
    private static final String F_PROMPT = "promptTokens";
    private static final String F_COMPLETION = "completionTokens";
    private static final String F_TOTAL = "totalTokens";
    private static final String F_FAILED_REQUESTS = "failedRequests";
    private static final String F_FAILED_TOKENS = "failedTokens";

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private AgentGuardProperties properties;

    public void record(Long userId, UsageSink sink) {
        if (userId == null) {
            return;
        }
        String key = RedisConstants.AGENT_USAGE_KEY + userId;
        var hash = stringRedisTemplate.opsForHash();
        hash.increment(key, F_REQUESTS, 1L);
        if (sink != null && sink.hasUsage()) {
            int prompt = sink.promptTokens();
            int completion = sink.completionTokens();
            if (prompt > 0) {
                hash.increment(key, F_PROMPT, (long) prompt);
            }
            if (completion > 0) {
                hash.increment(key, F_COMPLETION, (long) completion);
            }
            if (prompt + completion > 0) {
                hash.increment(key, F_TOTAL, (long) (prompt + completion));
            }
        }
        stringRedisTemplate.expire(key, properties.getUsageTtlDays(), TimeUnit.DAYS);
        // 全站每日用量账本：用于每日 token 预算判断，保留 2 天
        String globalKey = globalKeyToday();
        hash.increment(globalKey, F_REQUESTS, 1L);
        if (sink != null && sink.hasUsage()) {
            int prompt = sink.promptTokens();
            int completion = sink.completionTokens();
            if (prompt > 0) {
                hash.increment(globalKey, F_PROMPT, (long) prompt);
            }
            if (completion > 0) {
                hash.increment(globalKey, F_COMPLETION, (long) completion);
            }
            if (prompt + completion > 0) {
                hash.increment(globalKey, F_TOTAL, (long) (prompt + completion));
            }
        }
        stringRedisTemplate.expire(globalKey, 2, TimeUnit.DAYS);
    }

    /**
     * 今日全站已消耗 token（prompt + completion）
     */
    public long globalTokensToday() {
        var global = stringRedisTemplate.opsForHash().entries(globalKeyToday());
        return toLong(global.get(F_TOTAL)) + toLong(global.get(F_FAILED_TOKENS));
    }

    /**
     * 失败/超时的模型调用（没有 provider usage）：按消息长度估算一个保守 token 数计入请求数与预算，
     * 避免反复失败/超时的请求绕过每日额度。只影响账本与预算，不影响用户可见的 token 口径（单独记 failedTokens）。
     */
    public void recordFailure(Long userId, long estimatedTokens) {
        if (userId == null) {
            return;
        }
        long estimate = Math.max(1L, estimatedTokens);
        String userKey = RedisConstants.AGENT_USAGE_KEY + userId;
        var hash = stringRedisTemplate.opsForHash();
        hash.increment(userKey, F_REQUESTS, 1L);
        hash.increment(userKey, F_FAILED_REQUESTS, 1L);
        hash.increment(userKey, F_FAILED_TOKENS, estimate);
        stringRedisTemplate.expire(userKey, properties.getUsageTtlDays(), TimeUnit.DAYS);

        String globalKey = globalKeyToday();
        hash.increment(globalKey, F_REQUESTS, 1L);
        hash.increment(globalKey, F_FAILED_REQUESTS, 1L);
        hash.increment(globalKey, F_FAILED_TOKENS, estimate);
        stringRedisTemplate.expire(globalKey, 2, TimeUnit.DAYS);
    }

    private String globalKeyToday() {
        return RedisConstants.AGENT_USAGE_GLOBAL_KEY + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    /**
     * 读取用户累计用量（缺失字段补 0，便于接口直接展示）
     */
    public Map<String, Long> getUsage(Long userId) {
        Map<Object, Object> entries = stringRedisTemplate.opsForHash()
                .entries(RedisConstants.AGENT_USAGE_KEY + userId);
        Map<String, Long> result = new LinkedHashMap<>();
        result.put(F_REQUESTS, toLong(entries.get(F_REQUESTS)));
        result.put(F_PROMPT, toLong(entries.get(F_PROMPT)));
        result.put(F_COMPLETION, toLong(entries.get(F_COMPLETION)));
        result.put(F_TOTAL, toLong(entries.get(F_TOTAL)));
        result.put(F_FAILED_REQUESTS, toLong(entries.get(F_FAILED_REQUESTS)));
        result.put(F_FAILED_TOKENS, toLong(entries.get(F_FAILED_TOKENS)));
        return result;
    }

    private long toLong(Object value) {
        if (value == null) {
            return 0L;
        }
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
