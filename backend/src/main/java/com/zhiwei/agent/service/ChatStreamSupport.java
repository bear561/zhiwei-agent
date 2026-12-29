package com.zhiwei.agent.service;

import com.zhiwei.agent.dto.UsageSink;
import org.springframework.ai.chat.model.ChatResponse;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * Agent 流式响应适配（2026-12-23）：
 * 用 chatResponse() 替代 content()，在保持逐块文本输出的同时捕获每块响应元数据里的 token 用量，
 * 写入 ToolContext 中的 UsageSink（无 usage 时与 content() 行为一致）。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
final class ChatStreamSupport {

    private ChatStreamSupport() {
    }

    static Flux<String> toContent(Flux<ChatResponse> responses, Map<String, Object> toolContext) {
        UsageSink usageSink = toolContext != null && toolContext.get("usageSink") instanceof UsageSink sink
                ? sink : null;
        return responses.mapNotNull(response -> {
            // 只统计 result 非空的分块：结果结束后还有 result=null 的尾随分块会重复历史 usage（探针实测）
            if (usageSink != null && response.getMetadata() != null && response.getResult() != null) {
                usageSink.capture(response.getMetadata().getUsage());
            }
            if (response.getResult() == null || response.getResult().getOutput() == null) {
                return null;
            }
            return response.getResult().getOutput().getText();
        });
    }
}
