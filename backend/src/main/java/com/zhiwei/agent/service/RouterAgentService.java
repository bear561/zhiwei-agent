package com.zhiwei.agent.service;

import cn.hutool.core.util.StrUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zhiwei.agent.dto.RouteDecision;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 路由 Agent（Phase 4）：轻量 ChatClient（无工具无记忆），结构化输出 RouteDecision。
 * 实测中转站会截断 JSON 输出（缺闭括号），故取原始文本宽容解析：
 * 去 markdown 围栏 → 补截断的引号/括号重试 → 正则提取 agent 兜底 → 全失败兜底 EXPLORER。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Slf4j
@Service
public class RouterAgentService {

    private static final Pattern AGENT_PATTERN = Pattern.compile("\"agent\"\\s*:\\s*\"(EXPLORER|SERVICE|ORDER)\"");

    @Resource
    private ChatClient routerChatClient;

    @Resource
    private ObjectMapper objectMapper;

    public RouteDecision route(String message) {
        try {
            String raw = routerChatClient.prompt().user(message).call().content();
            RouteDecision decision = parseLenient(raw);
            if (decision != null) {
                return decision;
            }
            log.warn("路由输出无法解析，兜底 EXPLORER: {}", raw);
        } catch (Exception e) {
            log.warn("路由调用失败，兜底 EXPLORER: {}", e.getMessage());
        }
        return fallback();
    }

    /**
     * 宽容解析路由输出（包级可见便于单元测试）：去围栏 → 补截断 → 正则兜底
     */
    RouteDecision parseLenient(String raw) {
        if (StrUtil.isBlank(raw)) {
            return null;
        }
        String text = raw.trim();
        if (text.startsWith("```")) {
            text = text.replaceAll("^```[a-zA-Z]*\\s*", "").replaceAll("```$", "").trim();
        }
        for (String candidate : new String[]{text, repairTruncated(text)}) {
            try {
                RouteDecision decision = objectMapper.readValue(candidate, RouteDecision.class);
                if (decision != null && decision.agent() != null) {
                    return decision;
                }
            } catch (Exception ignored) {
                // 尝试下一个候选
            }
        }
        Matcher matcher = AGENT_PATTERN.matcher(text);
        if (matcher.find()) {
            return new RouteDecision(RouteDecision.AgentType.valueOf(matcher.group(1)), "输出截断，正则提取");
        }
        return null;
    }

    /**
     * 截断修复：补奇数个引号与缺失的闭括号
     */
    private String repairTruncated(String text) {
        StringBuilder sb = new StringBuilder(text);
        if (text.chars().filter(c -> c == '"').count() % 2 == 1) {
            sb.append('"');
        }
        long open = text.chars().filter(c -> c == '{').count();
        long close = text.chars().filter(c -> c == '}').count();
        for (long i = close; i < open; i++) {
            sb.append('}');
        }
        return sb.toString();
    }

    private RouteDecision fallback() {
        return new RouteDecision(RouteDecision.AgentType.EXPLORER, "路由解析失败，兜底探店专家");
    }
}