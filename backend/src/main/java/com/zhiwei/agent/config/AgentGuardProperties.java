package com.zhiwei.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Agent 护栏配置（agent.guard.*，2026-12-23）：每用户滑动窗口限流与用量统计 TTL。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@Data
@ConfigurationProperties(prefix = "agent.guard")
public class AgentGuardProperties {

    /** 单个用户在限流窗口内最多发起的 LLM 对话次数 */
    private int rateLimitPerMinute = 10;

    /** 限流滑动窗口（秒） */
    private int windowSeconds = 60;

    /** 用户 token 用量 Hash 的过期天数（每次记录刷新） */
    private int usageTtlDays = 30;
}
