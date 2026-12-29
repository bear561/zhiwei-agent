package com.zhiwei.agent.tool;

import com.zhiwei.agent.dto.TraceSink;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.Arrays;
import java.util.function.Supplier;

/**
 * 工具调用链包装（2026-12-29）：把 @Tool 方法解析出的 ToolCallback 包一层，
 * 记录每次调用的耗时与结果状态到 ToolContext 中的 {@link TraceSink}，其余行为原样委托。
 * 工具方法本身无需改动；异常原样抛出，交给 Spring AI 的 ToolExecutionExceptionProcessor 处理。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
public class TracingToolCallback implements ToolCallback {

    private final ToolCallback delegate;

    private TracingToolCallback(ToolCallback delegate) {
        this.delegate = delegate;
    }

    /**
     * 把若干 @Tool 工具对象解析并包装为带调用链记录的 ToolCallback 数组
     */
    public static ToolCallback[] wrap(Object... toolObjects) {
        return Arrays.stream(ToolCallbacks.from(toolObjects))
                .map(TracingToolCallback::new)
                .toArray(ToolCallback[]::new);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return traced(toolInput, null, () -> delegate.call(toolInput));
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        return traced(toolInput, toolContext, () -> delegate.call(toolInput, toolContext));
    }

    private String traced(String toolInput, ToolContext toolContext, Supplier<String> action) {
        long start = System.nanoTime();
        TraceSink sink = toolContext != null && toolContext.getContext().get("traceSink") instanceof TraceSink s
                ? s : null;
        String name = delegate.getToolDefinition().name();
        try {
            String result = action.get();
            if (sink != null) {
                sink.record(name, toolInput, elapsedMs(start), true, null);
            }
            return result;
        } catch (RuntimeException e) {
            if (sink != null) {
                sink.record(name, toolInput, elapsedMs(start), false,
                        e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            }
            throw e;
        }
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0, (System.nanoTime() - startNanos) / 1_000_000);
    }
}
