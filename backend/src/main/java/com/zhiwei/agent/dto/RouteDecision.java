package com.zhiwei.agent.dto;

/**
 * 路由决策（Phase 4）：RouterAgent 结构化输出（BeanOutputConverter）。
 * 解析失败兜底 EXPLORER（见 RouterAgentService）。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
public record RouteDecision(AgentType agent, String reason) {

    public enum AgentType {
        EXPLORER, SERVICE, ORDER
    }
}