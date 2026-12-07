package com.zhiwei.agent.rag;

import com.zhiwei.entity.Blog;
import com.zhiwei.entity.Shop;
import com.zhiwei.entity.ShopType;
import com.zhiwei.service.IShopTypeService;
import jakarta.annotation.Resource;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 业务数据 → RAG 文档（Phase 2）。
 * 确定性 id（shop-&lt;id&gt; / blog-&lt;id&gt;[-c&lt;i&gt;]）保证幂等重灌；
 * metadata 带 docType/shopId/typeId/area 供向量过滤。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@Component
public class DocumentBuilder {

    /** 超过该字符数的笔记正文切块，避免超 embedding 单条上限 */
    private static final int SPLIT_THRESHOLD = 600;

    @Resource
    private IShopTypeService shopTypeService;

    private final TokenTextSplitter splitter = new TokenTextSplitter();

    public List<Document> shopDocuments(List<Shop> shops) {
        Map<Long, String> typeNames = shopTypeService.list().stream()
                .collect(Collectors.toMap(ShopType::getId, ShopType::getName));
        List<Document> docs = new ArrayList<>(shops.size());
        for (Shop shop : shops) {
            String text = """
                    【店铺】%s。类型：%s；商圈：%s；地址：%s；人均 %d 元；评分 %.1f 分（5 分制）；\
                    销量 %d；评论 %d 条；营业时间 %s。""".formatted(
                    shop.getName(), typeNames.getOrDefault(shop.getTypeId(), "未知"),
                    shop.getArea(), shop.getAddress(), shop.getAvgPrice(),
                    shop.getScore() == null ? 0 : shop.getScore() / 10.0,
                    shop.getSold(), shop.getComments(), shop.getOpenHours());
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("docType", "shop");
            metadata.put("shopId", shop.getId());
            metadata.put("typeId", shop.getTypeId());
            metadata.put("area", shop.getArea() == null ? "" : shop.getArea());
            docs.add(new Document("shop-" + shop.getId(), text, metadata));
        }
        return docs;
    }

    /**
     * 业务规则文档（Phase 3）：classpath rag/rules.md，docType=rule 供客服 QA advisor 过滤检索
     */
    public List<Document> ruleDocuments() {
        String text;
        try (var in = new org.springframework.core.io.ClassPathResource("rag/rules.md").getInputStream()) {
            text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("读取 rag/rules.md 失败", e);
        }
        Map<String, Object> metadata = new HashMap<>();
        metadata.put("docType", "rule");
        if (text.length() > SPLIT_THRESHOLD) {
            List<Document> chunks = splitter.apply(List.of(new Document(text, metadata)));
            List<Document> docs = new ArrayList<>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                docs.add(new Document("rules-c" + i, chunks.get(i).getText(), chunks.get(i).getMetadata()));
            }
            return docs;
        }
        return List.of(new Document("rules-main", text, metadata));
    }

    public List<Document> blogDocuments(List<Blog> blogs, Map<Long, Shop> shopIndex) {
        List<Document> docs = new ArrayList<>();
        for (Blog blog : blogs) {
            String text = "【探店笔记】" + blog.getTitle() + "\n" + blog.getContent();
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("docType", "blog");
            metadata.put("shopId", blog.getShopId());
            Shop shop = blog.getShopId() == null ? null : shopIndex.get(blog.getShopId());
            if (shop != null) {
                metadata.put("typeId", shop.getTypeId());
                metadata.put("area", shop.getArea() == null ? "" : shop.getArea());
            }
            if (text.length() > SPLIT_THRESHOLD) {
                List<Document> chunks = splitter.apply(List.of(new Document(text, metadata)));
                for (int i = 0; i < chunks.size(); i++) {
                    docs.add(new Document("blog-" + blog.getId() + "-c" + i,
                            chunks.get(i).getText(), chunks.get(i).getMetadata()));
                }
            } else {
                docs.add(new Document("blog-" + blog.getId(), text, metadata));
            }
        }
        return docs;
    }
}