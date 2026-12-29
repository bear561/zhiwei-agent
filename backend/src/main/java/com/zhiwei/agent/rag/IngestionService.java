package com.zhiwei.agent.rag;

import com.zhiwei.entity.Blog;
import com.zhiwei.entity.Shop;
import com.zhiwei.service.IBlogService;
import com.zhiwei.service.IShopService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 全量灌库（Phase 2）：shop + blog + rules → 向量库。
 * 确定性 id 幂等重灌；已入库 id 记录在 Redis Set agent:rag:doc:ids，源数据已删除/切块数变少的旧文档会被清理（增量同步）。
 * 统计写 Redis hash agent:rag:stats。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@Slf4j
@Service
public class IngestionService {

    private static final String STATS_KEY = "agent:rag:stats";
    /** 已入库文档 id 集合（增量灌库时据此删除源数据已不存在的旧文档） */
    private static final String DOC_IDS_KEY = "agent:rag:doc:ids";

    /** DashScope 兼容模式 embedding 单请求条数上限 */
    private static final int EMBED_BATCH_SIZE = 10;

    @Resource
    private VectorStore vectorStore;

    @Resource
    private IShopService shopService;

    @Resource
    private IBlogService blogService;

    @Resource
    private DocumentBuilder documentBuilder;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Value("${agent.rag.simple-file:data/simple-vector-store.json}")
    private String simpleFile;

    @Value("${spring.ai.vectorstore.redis.prefix:hmdp:doc:}")
    private String redisPrefix;

    public Map<String, Object> ingestAll() {
        List<Shop> shops = shopService.list();
        List<Blog> blogs = blogService.list();
        Map<Long, Shop> shopIndex = shops.stream().collect(Collectors.toMap(Shop::getId, Function.identity()));

        List<Document> docs = new ArrayList<>(documentBuilder.shopDocuments(shops));
        docs.addAll(documentBuilder.blogDocuments(blogs, shopIndex));
        docs.addAll(documentBuilder.ruleDocuments());
        // 1.增量同步：源数据已删除、或切块数变少的旧文档不再需要，先删后灌
        Set<String> currentIds = docs.stream().map(Document::getId).collect(Collectors.toSet());
        List<String> staleIds = new ArrayList<>();
        for (String known : knownDocumentIds()) {
            if (!currentIds.contains(known)) {
                staleIds.add(known);
            }
        }
        if (!staleIds.isEmpty()) {
            vectorStore.delete(staleIds);
            log.info("RAG 增量清理旧文档 {} 篇: {}", staleIds.size(), staleIds);
        }
        // 2.灌库
        // DashScope 兼容模式单请求 input ≤10 条；默认 BatchingStrategy 按 token 切不按条数切，须按条分批
        for (int i = 0; i < docs.size(); i += EMBED_BATCH_SIZE) {
            vectorStore.add(docs.subList(i, Math.min(i + EMBED_BATCH_SIZE, docs.size())));
        }
        if (vectorStore instanceof SimpleVectorStore simple) {
            // SimpleVectorStore.save 不建父目录，须先 mkdirs
            File persisted = new File(simpleFile);
            File parent = persisted.getParentFile();
            if (parent != null) {
                parent.mkdirs();
            }
            simple.save(persisted);
        }
        // 3.记录本次入库的 id 集合
        stringRedisTemplate.delete(DOC_IDS_KEY);
        if (!currentIds.isEmpty()) {
            stringRedisTemplate.opsForSet().add(DOC_IDS_KEY, currentIds.toArray(String[]::new));
        }

        Map<String, Object> stats = new HashMap<>();
        stats.put("shops", shops.size());
        stats.put("blogs", blogs.size());
        stats.put("documents", docs.size());
        stats.put("removed", staleIds.size());
        stats.put("ingestTime", LocalDateTime.now().toString());
        Map<String, String> hash = stats.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue())));
        stringRedisTemplate.opsForHash().putAll(STATS_KEY, hash);
        log.info("RAG 灌库完成: {}", stats);
        return stats;
    }

    /**
     * 向量库里现有的文档 id：Redis 向量库直接扫描前缀键（能发现历史遗留的文档），
     * SimpleVectorStore 则只能依赖 agent:rag:doc:ids 的记录。
     */
    private Set<String> knownDocumentIds() {
        Set<String> known = new HashSet<>();
        if (vectorStore instanceof RedisVectorStore) {
            ScanOptions options = ScanOptions.scanOptions().match(redisPrefix + "*").count(500).build();
            try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
                while (cursor.hasNext()) {
                    String key = cursor.next();
                    if (key.startsWith(redisPrefix)) {
                        known.add(key.substring(redisPrefix.length()));
                    }
                }
            }
        }
        Set<String> tracked = stringRedisTemplate.opsForSet().members(DOC_IDS_KEY);
        if (tracked != null) {
            known.addAll(tracked);
        }
        return known;
    }
}
