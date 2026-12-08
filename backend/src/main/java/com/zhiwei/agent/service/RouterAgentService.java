package com.zhiwei.agent.service;

import com.zhiwei.agent.dto.RouteDecision;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

/**
 * 路由 Agent（Phase 4）：轻量 ChatClient（无工具无记忆），
 * 结构化输出 RouteDecision；解析失败兜底 EXPLORER。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Slf4j
@Service
public class RouterAgentService {

    @Resource
    private ChatClient routerChatClient;

    public RouteDecision route(String message) {
        try {
            RouteDecision decision = routerChatClient.prompt().user(message).call().entity(RouteDecision.class);
            if (decision == null || decision.agent() == null) {
                return fallback();
            }
            return decision;
        } catch (Exception e) {
            log.warn("路由决策解析失败，兜底 EXPLORER: {}", e.getMessage());
            return fallback();
        }
    }

    private RouteDecision fallback() {
        return new RouteDecision(RouteDecision.AgentType.EXPLORER, "路由解析失败，兜底探店专家");
    }
}