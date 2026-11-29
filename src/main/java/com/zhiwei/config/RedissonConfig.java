package com.zhiwei.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RedissonConfig {

    @Value("${spring.data.redis.host:localhost}")
    private String host;

    @Value("${spring.data.redis.port:6379}")
    private int port;

    @Bean
    public RedissonClient redissonClient() {
        // 配置（host/port 外置，与 spring.data.redis 保持一致，避免硬编码漂移）
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + host + ":" + port);
        // 创建对象
        return Redisson.create(config);
    }
}
