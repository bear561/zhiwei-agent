package com.zhiwei.agent.rag;

import cn.hutool.core.util.StrUtil;
import com.zhiwei.dto.Result;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.SlidingWindowRateLimiter;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 管理接口（Phase 2）：灌库 + 裸语义搜索（带分数，演示用）。
 * /agent/** 不在白名单，天然要求登录；2026-12-29 收紧：仅 agent.rag.admin-user-ids 白名单内的用户可以调用，
 * search 按用户限流（每次都会触发一次付费 embedding），ingest 用 Redis 锁防止并发重复灌库。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@RestController
@RequestMapping("/agent/rag")
public class RagAdminController {

    private static final int SEARCH_LIMIT_PER_MINUTE = 10;
    private static final int SEARCH_MAX_TOP_K = 20;
    private static final int SEARCH_MAX_QUERY_LENGTH = 200;
    private static final Duration INGEST_LOCK_TTL = Duration.ofMinutes(10);

    @Resource
    private IngestionService ingestionService;

    @Resource
    private VectorStore vectorStore;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private SlidingWindowRateLimiter rateLimiter;

    @Value("${agent.rag.admin-user-ids:}")
    private String adminUserIds;

    @PostMapping("/ingest")
    public Result ingest() {
        if (!isAdmin()) {
            return Result.fail("无权限：仅管理员可执行灌库");
        }
        String lockKey = RedisConstants.AGENT_RAG_LOCK_KEY;
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, String.valueOf(System.currentTimeMillis()), INGEST_LOCK_TTL);
        if (!Boolean.TRUE.equals(locked)) {
            return Result.fail("灌库正在进行中，请稍后再试");
        }
        try {
            return Result.ok(ingestionService.ingestAll());
        } finally {
            stringRedisTemplate.delete(lockKey);
        }
    }

    @GetMapping("/search")
    public Result search(@RequestParam("q") String q,
                         @RequestParam(value = "topK", defaultValue = "4") Integer topK) {
        if (!isAdmin()) {
            return Result.fail("无权限：仅管理员可执行检索测试");
        }
        if (StrUtil.isBlank(q)) {
            return Result.fail("查询内容不能为空");
        }
        if (q.length() > SEARCH_MAX_QUERY_LENGTH) {
            return Result.fail("查询内容过长，最多 " + SEARCH_MAX_QUERY_LENGTH + " 字");
        }
        Long userId = UserHolder.getUser().getId();
        if (!rateLimiter.tryAcquire(RedisConstants.AGENT_RAG_SEARCH_RATE_KEY + userId, SEARCH_LIMIT_PER_MINUTE, 60)) {
            return Result.fail("检索太频繁，请稍后再试");
        }
        int k = topK == null ? 4 : Math.max(1, Math.min(topK, SEARCH_MAX_TOP_K));
        List<Document> docs = vectorStore.similaritySearch(
                SearchRequest.builder().query(q).topK(k).build());
        List<Map<String, Object>> view = docs.stream().map(d -> {
            Map<String, Object> item = new HashMap<>();
            item.put("id", d.getId());
            item.put("score", d.getScore());
            item.put("text", d.getText());
            item.put("metadata", d.getMetadata());
            return item;
        }).toList();
        return Result.ok(view);
    }

    private boolean isAdmin() {
        if (UserHolder.getUser() == null || UserHolder.getUser().getId() == null || StrUtil.isBlank(adminUserIds)) {
            return false;
        }
        String current = String.valueOf(UserHolder.getUser().getId());
        for (String id : adminUserIds.split(",")) {
            if (current.equals(id.trim())) {
                return true;
            }
        }
        return false;
    }
}
