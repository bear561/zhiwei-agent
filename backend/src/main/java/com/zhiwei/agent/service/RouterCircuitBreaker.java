package com.zhiwei.agent.service;

import com.zhiwei.agent.config.AgentGuardProperties;
import org.springframework.stereotype.Component;

/**
 * 路由 LLM 的本地熔断器（2026-12-29）：连续失败（异常/解析失败/超时）达到阈值后打开，
 * 在冷却时间内跳过路由模型调用、直接回退探店专家；冷却后进入半开状态放行探测，成功即恢复。
 * 仅本机内存状态（单实例部署语义）；多实例时每个实例各自熔断，不会跨实例共享。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Component
public class RouterCircuitBreaker {

    private final AgentGuardProperties properties;
    private int consecutiveFailures;
    private long openUntilMillis;

    public RouterCircuitBreaker(AgentGuardProperties properties) {
        this.properties = properties;
    }

    /**
     * 当前是否允许调用路由模型：熔断打开期间返回 false；冷却到期后半开放行
     */
    public synchronized boolean allow() {
        return System.currentTimeMillis() >= openUntilMillis;
    }

    public synchronized void recordSuccess() {
        consecutiveFailures = 0;
        openUntilMillis = 0L;
    }

    public synchronized void recordFailure() {
        consecutiveFailures++;
        if (consecutiveFailures >= Math.max(1, properties.getRouterFailureThreshold())) {
            openUntilMillis = System.currentTimeMillis() + Math.max(1, properties.getRouterOpenSeconds()) * 1000L;
        }
    }
}
