package com.zhiwei.agent.dto;

/**
 * 提议回传 holder（Phase 3）：Spring AI 的 ToolContext Map 不可变/会被拷贝，
 * 但 value 引用共享——工具写 holder，Controller 流结束后读，发 confirm 事件。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
public class ProposalSink {

    public volatile OrderProposal value;
}