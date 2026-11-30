package com.zhiwei.agent.rag;

import com.zhiwei.dto.Result;
import jakarta.annotation.Resource;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * RAG 管理接口（Phase 2）：灌库 + 裸语义搜索（带分数，演示用）。
 * /agent/** 不在白名单，天然要求登录。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@RestController
@RequestMapping("/agent/rag")
public class RagAdminController {

    @Resource
    private IngestionService ingestionService;

    @Resource
    private VectorStore vectorStore;

    @PostMapping("/ingest")
    public Result ingest() {
        return Result.ok(ingestionService.ingestAll());
    }

    @GetMapping("/search")
    public Result search(@RequestParam("q") String q,
                         @RequestParam(value = "topK", defaultValue = "4") Integer topK) {
        List<Document> docs = vectorStore.similaritySearch(
                SearchRequest.builder().query(q).topK(topK).build());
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
}