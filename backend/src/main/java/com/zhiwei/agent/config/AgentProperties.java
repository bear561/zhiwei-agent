package com.zhiwei.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 聊天记忆配置（agent.memory.*）
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Data
@ConfigurationProperties(prefix = "agent.memory")
public class AgentProperties {

    /** 会话记忆 Redis 键过期天数 */
    private int ttlDays = 7;

    /** 记忆窗口保留的最大消息条数 */
    private int maxMessages = 40;
}