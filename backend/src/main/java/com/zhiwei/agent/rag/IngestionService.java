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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.io.File;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 全量灌库（Phase 2）：shop + blog → 向量库。
 * 确定性 id 幂等重灌；统计写 Redis hash agent:rag:stats。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@Slf4j
@Service
public class IngestionService {

    private static final String STATS_KEY = "agent:rag:stats";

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

    public Map<String, Object> ingestAll() {
        List<Shop> shops = shopService.list();
        List<Blog> blogs = blogService.list();
        Map<Long, Shop> shopIndex = shops.stream().collect(Collectors.toMap(Shop::getId, Function.identity()));

        List<Document> docs = new ArrayList<>(documentBuilder.shopDocuments(shops));
        docs.addAll(documentBuilder.blogDocuments(blogs, shopIndex));
        vectorStore.add(docs);
        if (vectorStore instanceof SimpleVectorStore simple) {
            simple.save(new File(simpleFile));
        }

        Map<String, Object> stats = new HashMap<>();
        stats.put("shops", shops.size());
        stats.put("blogs", blogs.size());
        stats.put("documents", docs.size());
        stats.put("ingestTime", LocalDateTime.now().toString());
        Map<String, String> hash = stats.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> String.valueOf(e.getValue())));
        stringRedisTemplate.opsForHash().putAll(STATS_KEY, hash);
        log.info("RAG 灌库完成: {}", stats);
        return stats;
    }
}