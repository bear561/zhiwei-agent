package com.zhiwei.agent.dto;

/**
 * 历史会话摘要（GET /agent/conversations）：标题取首条用户消息，lastActiveAt 由记忆键剩余 TTL 反推。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public record ConversationSummary(String id, String title, int messageCount, String lastActiveAt) {
}
