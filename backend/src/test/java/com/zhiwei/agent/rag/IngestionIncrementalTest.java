package com.zhiwei.agent.rag;

import com.zhiwei.entity.Blog;
import com.zhiwei.service.IBlogService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * RAG 增量灌库集成测试（2026-12-29，需 DashScope embedding Key；普通 mvn test 默认跳过，
 * 设置 RUN_RAG_EMBEDDING_TEST=true 才执行，避免常规测试/CI 产生真实 embedding 调用费用）：
 * 源数据删除后重灌，向量库里对应的旧文档应被清理，已入库 id 集合同步更新。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "RUN_RAG_EMBEDDING_TEST", matches = "true")
class IngestionIncrementalTest {

    private static final String PREFIX = "hmdp:doc:";

    @Resource
    private IngestionService ingestionService;

    @Resource
    private IBlogService blogService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Test
    void removedBlog_isPurgedOnReingest() {
        Blog blog = new Blog()
                .setUserId(1L)
                .setShopId(1L)
                .setTitle("增量灌库测试笔记")
                .setContent("这是一篇用于验证增量灌库会清理已删除笔记的测试内容，包含独特的词：青瓷纸面松墨朱砂竹青。")
                .setImages("/blogs/0/0/00000000-0000-0000-0000-000000000000.png")
                .setLiked(0)
                .setComments(0);
        blogService.save(blog);
        Long blogId = blog.getId();
        try {
            Map<String, Object> first = ingestionService.ingestAll();
            assertTrue(keysForBlog(blogId) > 0, "灌库后应存在该笔记的向量文档");

            blogService.removeById(blogId);
            Map<String, Object> second = ingestionService.ingestAll();
            assertEquals(0, keysForBlog(blogId), "源数据删除后重灌应清理旧文档");
            assertTrue(((Number) second.get("removed")).intValue() >= 1, "统计应记录被清理的文档数");
            assertFalse(stringRedisTemplate.opsForSet().members("agent:rag:doc:ids").stream()
                            .anyMatch(id -> id.startsWith("blog-" + blogId)), "已入库 id 集合不应再包含该笔记");
        } finally {
            blogService.removeById(blogId);
        }
    }

    private long keysForBlog(Long blogId) {
        ScanOptions options = ScanOptions.scanOptions().match(PREFIX + "blog-" + blogId + "*").count(100).build();
        long count = 0;
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                cursor.next();
                count++;
            }
        }
        return count;
    }
}
