package com.zhiwei.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger 文档品牌化（README 重写配套）：标题同步"知味 Agent"
 *
 * @author xiongjie
 * @since 2026-12-09
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI zhiWeiOpenAPI() {
        return new OpenAPI().info(new Info()
                .title("知味 Agent")
                .description("知味——基于 Spring AI + Redis 的多 Agent 本地生活平台 API")
                .version("v1"));
    }
}