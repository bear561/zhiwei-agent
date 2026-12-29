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

    private final AtomicInteger streamPromptTokens = new AtomicInteger();
    private final AtomicInteger streamCompletionTokens = new AtomicInteger();
    /** 独立的一次性调用（如路由）用量，与流式捕获的专家用量相加 */
    private final AtomicInteger extraPromptTokens = new AtomicInteger();
    private final AtomicInteger extraCompletionTokens = new AtomicInteger();
    /** 上一次流式 usage 快照：同一轮内的多个 chunk 会重复同一组值，只有变化时才累加 */
    private Integer lastPrompt;
    private Integer lastCompletion;

    /**
     * 捕获一次流式响应块的 usage（调用方只对 result 非空的 ChatResponse 调用）。
     * 当前模型中转站的行为（2026-12-29 探针实测）：同一次模型调用内所有 chunk 重复同一组 usage，
     * 工具循环进入下一次模型调用时 usage 变成新的（prompt/completion 都变大）；最终结果后还会有
     * result=null 的尾随分块重复历史 usage（由 ChatStreamSupport 过滤）。这里按"快照变化即新轮次"累加，
     * 同一快照重复只记一次。换模型/中转站后需重新用探针确认该行为。
     */
    public synchronized void capture(Usage usage) {
        if (usage == null) {
            return;
        }
        Integer prompt = usage.getPromptTokens();
        Integer completion = usage.getCompletionTokens();
        if ((prompt == null || prompt <= 0) && (completion == null || completion <= 0)) {
            return;
        }
        int p = prompt == null || prompt < 0 ? 0 : prompt;
        int c = completion == null || completion < 0 ? 0 : completion;
        if (lastPrompt != null && lastPrompt == p && lastCompletion == c) {
            return;
        }
        lastPrompt = p;
        lastCompletion = c;
        streamPromptTokens.addAndGet(p);
        streamCompletionTokens.addAndGet(c);
    }

    public boolean hasUsage() {
        return streamPromptTokens.get() > 0 || streamCompletionTokens.get() > 0
                || extraPromptTokens.get() > 0 || extraCompletionTokens.get() > 0;
    }

    public int promptTokens() {
        return streamPromptTokens.get() + extraPromptTokens.get();
    }

    public int completionTokens() {
        return streamCompletionTokens.get() + extraCompletionTokens.get();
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
