package com.zhiwei.agent.service;

import com.zhiwei.agent.dto.RouteDecision;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 路由输出宽容解析测试（2026-12-23）：
 * 覆盖中转站截断 JSON、Markdown 围栏、脏输出兜底；不调用 LLM，确定性可回归。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
class RouterAgentServiceTest {

    @Resource
    private RouterAgentService routerAgentService;

    @Test
    void parseLenient_normalAndFencedJson() {
        RouteDecision normal = routerAgentService.parseLenient(
                "{\"agent\":\"EXPLORER\",\"reason\":\"附近找店\"}");
        assertNotNull(normal);
        assertEquals(RouteDecision.AgentType.EXPLORER, normal.agent());
        assertEquals("附近找店", normal.reason());

        RouteDecision fenced = routerAgentService.parseLenient("""
                ```json
                {"agent":"SERVICE","reason":"规则解读"}
                ```
                """);
        assertNotNull(fenced);
        assertEquals(RouteDecision.AgentType.SERVICE, fenced.agent());
    }

    @Test
    void parseLenient_repairsTruncatedOutput() {
        // 截断在闭括号前
        RouteDecision missingBrace = routerAgentService.parseLenient(
                "{\"agent\":\"ORDER\",\"reason\":\"秒杀提议\"");
        assertNotNull(missingBrace);
        assertEquals(RouteDecision.AgentType.ORDER, missingBrace.agent());

        // 截断在字符串中间：补引号 + 闭括号后仍可解析
        RouteDecision cutString = routerAgentService.parseLenient(
                "{\"agent\":\"SERVICE\",\"reason\":\"规则");
        assertNotNull(cutString);
        assertEquals(RouteDecision.AgentType.SERVICE, cutString.agent());

        // 完全坏的输出：返回 null，由 route() 兜底 EXPLORER
        assertNull(routerAgentService.parseLenient("我觉得应该找探店专家"));
    }
}
