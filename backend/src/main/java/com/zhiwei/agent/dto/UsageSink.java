package com.zhiwei.agent.dto;

import org.springframework.ai.chat.metadata.Usage;

import java.util.concurrent.atomic.AtomicInteger;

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
    /** 独立的一次性调用（如路由）用量，与流式捕获的专家用量相加 */
    private final AtomicInteger extraPromptTokens = new AtomicInteger();
    private final AtomicInteger extraCompletionTokens = new AtomicInteger();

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
        return promptTokens != null || completionTokens != null
                || extraPromptTokens.get() > 0 || extraCompletionTokens.get() > 0;
    }

    public int promptTokens() {
        return (promptTokens == null ? 0 : promptTokens) + extraPromptTokens.get();
    }

    public int completionTokens() {
        return (completionTokens == null ? 0 : completionTokens) + extraCompletionTokens.get();
    }

    /**
     * 累加一次非流式调用（如路由）的 usage：与流式专家用量相加而不是取最大值
     */
    public void addTokens(Integer prompt, Integer completion) {
        if (prompt != null && prompt > 0) {
            extraPromptTokens.addAndGet(prompt);
        }
        if (completion != null && completion > 0) {
            extraCompletionTokens.addAndGet(completion);
        }
    }
}
