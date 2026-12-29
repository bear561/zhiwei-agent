package com.zhiwei.agent.dto;

/**
 * 历史消息视图（GET /agent/conversations/{id}/messages）：role 为 user / assistant。
 * route / ui / trace 为该轮助手回复的结构化展示数据（由记忆条目持久化还原），无则 null。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public record ChatMessageView(String role, String content, Object route, Object ui, Object trace) {
}
