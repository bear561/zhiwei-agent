package com.zhiwei.agent.service;

import com.zhiwei.agent.config.AgentGuardProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路由熔断器状态机测试：达到阈值打开、冷却后半开放行、成功复位、半开再失败立即重开。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
class RouterCircuitBreakerTest {

    @Test
    void opensAfterThreshold_andRecoversAfterSuccess() throws Exception {
        AgentGuardProperties props = new AgentGuardProperties();
        props.setRouterFailureThreshold(2);
        props.setRouterOpenSeconds(1);
        RouterCircuitBreaker breaker = new RouterCircuitBreaker(props);

        assertTrue(breaker.allow());
        breaker.recordFailure();
        assertTrue(breaker.allow(), "未达阈值仍放行");
        breaker.recordFailure();
        assertFalse(breaker.allow(), "达到阈值应打开熔断");

        Thread.sleep(1100);
        assertTrue(breaker.allow(), "冷却到期进入半开，放行探测");
        breaker.recordFailure();
        assertFalse(breaker.allow(), "半开探测失败应立即重开");

        Thread.sleep(1100);
        assertTrue(breaker.allow());
        breaker.recordSuccess();
        assertTrue(breaker.allow());
        breaker.recordFailure();
        assertTrue(breaker.allow(), "成功复位后重新计数");
    }
}
