package com.zhiwei.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.OrderConfirmRequest;
import com.zhiwei.dto.OrderView;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Long 序列化回归测试（2026-12-29）：订单号超过 JS 安全整数上限，必须以字符串下发，
 * 且字符串形式的 voucherId 仍能反序列化回 Long（确认门请求体）。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
class JacksonLongIdTest {

    private ObjectMapper mapper() {
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        new JacksonConfig().longToStringCustomizer().customize(builder);
        return builder.build();
    }

    @Test
    void longIds_areSerializedAsStrings_butIntegerStatusStaysNumber() throws Exception {
        long snowflakeOrderId = 134_572_702_752_047_343L;
        OrderView view = new OrderView(snowflakeOrderId, 14L, "测试券", 500L, 2000L, 1,
                LocalDateTime.now(), null, LocalDateTime.now());
        JsonNode node = mapper().readTree(mapper().writeValueAsString(view));

        assertTrue(node.get("id").isTextual(), "订单号必须序列化为字符串");
        assertEquals("134572702752047343", node.get("id").asText(), "字符串保持完整精度");
        assertEquals("14", node.get("voucherId").asText());
        assertEquals("500", node.get("payValue").asText());
        assertTrue(node.get("status").isInt(), "Integer 状态码仍为数字，前端 === 1 判断不受影响");
    }

    @Test
    void stringLongFields_stillDeserializeIntoRequestDto() throws Exception {
        OrderConfirmRequest request = mapper().readValue("{\"voucherId\":\"14\"}", OrderConfirmRequest.class);
        assertEquals(14L, request.getVoucherId(), "前端回传的字符串 id 应能解析回 Long");
    }
}
