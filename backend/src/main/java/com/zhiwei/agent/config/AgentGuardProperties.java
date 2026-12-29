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

    /** 全站滑动窗口内最多 LLM 请求数（所有用户合计） */
    private int globalRateLimitPerMinute = 300;

    /** 全站每日 token 预算（prompt + completion，超过后拒绝新对话） */
    private long dailyTokenBudget = 1_000_000L;

    /** 路由 LLM 调用超时（秒）：超时回退探店专家，避免长时间占用请求 */
    private int routerTimeoutSeconds = 30;

    /** SSE 流两次事件之间的空闲超时（秒） */
    private int streamTimeoutSeconds = 120;

    /** 路由连续失败（含解析失败/异常/超时）多少次后打开熔断器 */
    private int routerFailureThreshold = 3;

    /** 路由熔断后多少秒内直接回退探店专家（跳过 LLM 路由） */
    private int routerOpenSeconds = 60;
}
