package com.zhiwei.service.impl;

import com.zhiwei.service.IVoucherOrderService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 超时关单定时任务：每轮调用 {@link IVoucherOrderService#cancelExpiredOrders()} 扫描 ZSET 延迟队列，
 * 到期未支付的订单取消并回补库存。扫描间隔由 zhiwei.order.timeout-scan-ms 配置。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Slf4j
@Component
public class OrderTimeoutTask {

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Scheduled(fixedDelayString = "${zhiwei.order.timeout-scan-ms:1000}",
            initialDelayString = "${zhiwei.order.timeout-scan-ms:1000}")
    public void scan() {
        try {
            int cancelled = voucherOrderService.cancelExpiredOrders();
            if (cancelled > 0) {
                log.info("超时关单完成，本轮取消 {} 笔", cancelled);
            }
        } catch (Exception e) {
            log.error("超时关单扫描失败", e);
        }
    }
}
