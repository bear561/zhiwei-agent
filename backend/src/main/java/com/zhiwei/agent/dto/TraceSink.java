package com.zhiwei.agent.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Agent 调用链 holder（2026-12-29）：与 UiSink/UsageSink 同理经 ToolContext 共享引用，
 * 由 {@link com.zhiwei.agent.tool.TracingToolCallback} 记录每次工具调用的名称、参数摘要、耗时与结果状态，
 * Controller 在流结束后汇总成 trace JSON（路由 + 工具调用 + token + 延迟）发给前端并挂到助手记忆。
 * 工具循环跑在 Reactor 线程，所有读写加锁。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
public class TraceSink {

    /** 单个工具参数摘要的最大长度，避免把整段 JSON 塞进 trace */
    private static final int MAX_ARG_LENGTH = 200;
    /** 单轮最多记录的工具调用数（正常一轮 1~3 次） */
    private static final int MAX_CALLS = 20;

    /**
     * 一次工具调用记录
     *
     * @param name       工具名
     * @param args       参数摘要（截断）
     * @param durationMs 耗时（毫秒）
     * @param ok         是否正常返回
     * @param error      异常摘要（ok=false 时）
     */
    public record ToolCall(String name, String args, long durationMs, boolean ok, String error) {
    }

    private final List<ToolCall> calls = new ArrayList<>();

    public synchronized void record(String name, String args, long durationMs, boolean ok, String error) {
        if (name == null || calls.size() >= MAX_CALLS) {
            return;
        }
        String summary = args == null ? "" : args;
        if (summary.length() > MAX_ARG_LENGTH) {
            summary = summary.substring(0, MAX_ARG_LENGTH) + "…";
        }
        String err = error == null ? null : (error.length() > 120 ? error.substring(0, 120) + "…" : error);
        calls.add(new ToolCall(name, summary, durationMs, ok, err));
    }

    public synchronized List<ToolCall> calls() {
        return List.copyOf(calls);
    }

    public synchronized boolean isEmpty() {
        return calls.isEmpty();
    }
}
