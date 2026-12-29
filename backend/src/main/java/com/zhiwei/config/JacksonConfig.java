package com.zhiwei.config;

import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Jackson 配置：Long / long 统一序列化为字符串。
 * <p>
 * 原因：秒杀订单号由 {@link com.zhiwei.utils.RedisIdWorker} 按 timestamp &lt;&lt; 32 生成，
 * 当前量级约 1.3×10^17，超过 JavaScript 安全整数上限 2^53（9×10^15），JSON number 发到前端会被四舍五入
 *（如 134572702752047343 变成 134572702752047340），前端再用它支付/查询就会"订单不存在"。
 * 序列化为字符串后前端按不透明 id 处理；请求侧 Jackson 默认允许把数字字符串反序列化回 Long。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Configuration
public class JacksonConfig {

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer longToStringCustomizer() {
        return builder -> builder
                .serializerByType(Long.class, ToStringSerializer.instance)
                .serializerByType(Long.TYPE, ToStringSerializer.instance);
    }
}
