package com.zhiwei.agent.dto;

import org.springframework.ai.chat.metadata.Usage;

/**
 * LLM token 用量回传 holder（2026-12-23）：与 UiSink 同理经 ToolContext 共享引用，
 * 流式 ChatResponse 的末块 usage 写入此对象，流结束后 Controller 记入 Redis agent:usage:<userId>。
 * 仅在 provider 返回 usage 时记录（OpenAI 兼容流式需 stream-usage=true）。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public class UsageSink {

    private volatile Integer promptTokens;
    private volatile Integer completionTokens;

    /**
     * 捕获一次响应块的 usage：流式 usage 在末块汇总，取各字段最大值避免中间块重复计数
     */
    public void capture(Usage usage) {
        if (usage == null) {
            return;
        }
        Integer prompt = usage.getPromptTokens();
        Integer completion = usage.getCompletionTokens();
        if (prompt != null && prompt > 0) {
            promptTokens = promptTokens == null ? prompt : Math.max(promptTokens, prompt);
        }
        if (completion != null && completion > 0) {
            completionTokens = completionTokens == null ? completion : Math.max(completionTokens, completion);
        }
    }

    public boolean hasUsage() {
        return promptTokens != null || completionTokens != null;
    }

    public int promptTokens() {
        return promptTokens == null ? 0 : promptTokens;
    }

    public int completionTokens() {
        return completionTokens == null ? 0 : completionTokens;
    }
}
