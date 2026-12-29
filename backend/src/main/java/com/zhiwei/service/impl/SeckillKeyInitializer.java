package com.zhiwei.service.impl;

import com.zhiwei.service.IVoucherService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * 启动时同步秒杀 Redis 键：Redis 重启/清库后库存键会丢失，Lua 会把缺失视为"活动不可用"，
 * 这里按 tb_seckill_voucher 为未结束的活动补建库存键并刷新时间窗键，避免所有秒杀券集体失效。
 * 库存键只补缺失的（SETNX），不覆盖运行中的预扣值。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Slf4j
@Component
public class SeckillKeyInitializer implements ApplicationRunner {

    @Resource
    private IVoucherService voucherService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            voucherService.syncSeckillKeys(null);
        } catch (Exception e) {
            // 同步失败不阻止启动：请求路径还有按券自愈的兜底
            log.error("启动同步秒杀 Redis 键失败", e);
        }
    }
}
