package com.zhiwei.agent;

import com.zhiwei.agent.config.ChatClientConfig;
import org.junit.jupiter.api.Test;
import org.springframework.ai.tool.execution.ToolExecutionException;
import org.springframework.ai.tool.execution.ToolExecutionExceptionProcessor;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 工具异常隔离（2026-12-29）：回传给模型的工具错误文案不得包含原始异常细节（SQL/表名等）。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
class ToolErrorIsolationTest {

    @Test
    void toolError_isSanitizedBeforeReturningToModel() {
        ToolExecutionExceptionProcessor processor = new ChatClientConfig().toolExecutionExceptionProcessor();
        RuntimeException root = new RuntimeException(
                "java.sql.SQLSyntaxErrorException: Table 'zhiwei.tb_voucher_order' doesn't exist (SELECT id FROM ...)");
        ToolDefinition definition = DefaultToolDefinition.builder().name("myOrders").description("query orders").inputSchema("{}").build();
        String message = processor.process(new ToolExecutionException(definition, root));

        assertTrue(message.contains("myOrders"), "应告知模型是哪个工具失败");
        assertFalse(message.contains("tb_voucher_order"), "不得泄漏表名");
        assertFalse(message.contains("SELECT"), "不得泄漏 SQL");
        assertFalse(message.contains("Exception"), "不得泄漏异常类名");
    }
}
