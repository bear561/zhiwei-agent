package com.zhiwei.agent.config;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.JedisPooled;

import java.io.File;
import java.net.URI;

/**
 * 向量库装配（Phase 2）。默认 redis：复用业务 redis-stack 的 RediSearch，
 * 声明过滤用 metadata 字段（tag: docType/area，numeric: shopId/typeId，Phase 3 客服过滤依赖）。
 * agent.rag.store=simple 回退 SimpleVectorStore + 文件持久化（无 Docker 环境后路）。
 *
 * @author xiongjie
 * @since 2026-12-01
 */
@Configuration
public class VectorStoreConfig {

    @Bean
    @ConditionalOnProperty(name = "agent.rag.store", havingValue = "redis", matchIfMissing = true)
    public VectorStore redisVectorStore(
            EmbeddingModel embeddingModel,
            @Value("${spring.ai.vectorstore.redis.uri:redis://localhost:6380}") String uri,
            @Value("${spring.ai.vectorstore.redis.index-name:hmdp-index}") String indexName,
            @Value("${spring.ai.vectorstore.redis.prefix:hmdp:doc:}") String prefix,
            @Value("${spring.ai.vectorstore.redis.initialize-schema:true}") boolean initializeSchema) {
        URI parsed = URI.create(uri);
        JedisPooled jedis = new JedisPooled(parsed.getHost(), parsed.getPort());
        return RedisVectorStore.builder(jedis, embeddingModel)
                .indexName(indexName)
                .prefix(prefix)
                .initializeSchema(initializeSchema)
                .metadataFields(MetadataField.tag("docType"), MetadataField.tag("area"),
                        MetadataField.numeric("shopId"), MetadataField.numeric("typeId"))
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "agent.rag.store", havingValue = "simple")
    public VectorStore simpleVectorStore(
            EmbeddingModel embeddingModel,
            @Value("${agent.rag.simple-file:data/simple-vector-store.json}") String file) {
        SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
        File persisted = new File(file);
        if (persisted.exists()) {
            store.load(persisted);
        }
        return store;
    }
}