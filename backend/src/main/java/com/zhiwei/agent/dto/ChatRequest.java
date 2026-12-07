package com.zhiwei.agent.dto;

import lombok.Data;

/**
 * Agent 对话请求体。conversationId 为客户端会话 id（可空，服务端生成），
 * 服务端拼 userId 前缀后才作为记忆键，防跨用户读历史。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Data
public class ChatRequest {

    private String message;

    private String conversationId;

    /** explorer（探店，默认）| service（客服，Phase 3） */
    private String mode;
}