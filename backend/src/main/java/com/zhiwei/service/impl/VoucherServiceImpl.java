package com.zhiwei.service.impl;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.mapper.VoucherMapper;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * 优惠券服务实现。
 * 秒杀键约定：库存 {@code seckill:stock:<voucherId>}（发券写入、Lua 预扣、关单回补）；
 * 时间窗 {@code seckill:window:<voucherId>} = "beginMillis:endMillis"（Lua 原子判断活动时间）。
 * 两类键都可能因 Redis 重启/清库丢失，由启动同步、管理端重建接口和请求自愈三条路径从数据库补建。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Slf4j
@Service
public class VoucherServiceImpl extends ServiceImpl<VoucherMapper, Voucher> implements IVoucherService {

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Result queryVoucherOfShop(Long shopId) {
        List<Voucher> vouchers = getBaseMapper().queryVoucherOfShop(shopId);
        return Result.ok(vouchers);
    }

    @Override
    @Transactional
    public void addSeckillVoucher(Voucher voucher) {
        if (voucher.getStock() == null || voucher.getBeginTime() == null || voucher.getEndTime() == null) {
            throw new IllegalArgumentException("秒杀券须填写库存与起止时间");
        }
        if (voucher.getBeginTime().isAfter(voucher.getEndTime())) {
            throw new IllegalArgumentException("秒杀结束时间不能早于开始时间");
        }
        if (voucher.getStock() < 1) {
            throw new IllegalArgumentException("秒杀库存至少为 1");
        }
        // 保存优惠券
        save(voucher);
        // 保存秒杀信息
        SeckillVoucher seckillVoucher = new SeckillVoucher();
        seckillVoucher.setVoucherId(voucher.getId());
        seckillVoucher.setStock(voucher.getStock());
        seckillVoucher.setBeginTime(voucher.getBeginTime());
        seckillVoucher.setEndTime(voucher.getEndTime());
        seckillVoucherService.save(seckillVoucher);

        // Redis 键在事务提交后再写：提交失败时不会留下孤儿库存键
        Long voucherId = voucher.getId();
        Integer stock = voucher.getStock();
        LocalDateTime beginTime = voucher.getBeginTime();
        LocalDateTime endTime = voucher.getEndTime();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_STOCK_KEY + voucherId, String.valueOf(stock));
                writeWindow(voucherId, beginTime, endTime);
            }
        });
    }

    @Override
    public int syncSeckillKeys(Long shopId) {
        LocalDateTime now = LocalDateTime.now();
        List<SeckillVoucher> seckillVouchers = seckillVoucherService.list();
        int healed = 0;
        for (SeckillVoucher seckillVoucher : seckillVouchers) {
            if (seckillVoucher.getEndTime() == null || seckillVoucher.getEndTime().isBefore(now)) {
                continue;
            }
            Long voucherId = seckillVoucher.getVoucherId();
            if (shopId != null) {
                Voucher voucher = getById(voucherId);
                if (voucher == null || !Objects.equals(shopId, voucher.getShopId())) {
                    continue;
                }
            }
            if (healKeys(seckillVoucher)) {
                healed++;
            }
        }
        log.info("秒杀 Redis 键同步完成，补建库存键 {} 张", healed);
        return healed;
    }

    @Override
    public boolean healSeckillKeys(Long voucherId) {
        SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);
        if (seckillVoucher == null || seckillVoucher.getBeginTime() == null || seckillVoucher.getEndTime() == null) {
            return false;
        }
        healKeys(seckillVoucher);
        return true;
    }

    /**
     * 库存键只在缺失时按数据库补建（SETNX，不覆盖运行中的预扣值），时间窗键始终以数据库为准刷新
     */
    private boolean healKeys(SeckillVoucher seckillVoucher) {
        Long voucherId = seckillVoucher.getVoucherId();
        String stockKey = RedisConstants.SECKILL_STOCK_KEY + voucherId;
        boolean healed = false;
        if (seckillVoucher.getStock() != null
                && Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(stockKey, String.valueOf(seckillVoucher.getStock())))) {
            log.warn("秒杀库存键缺失，已按数据库补建: voucherId={}, stock={}", voucherId, seckillVoucher.getStock());
            healed = true;
        }
        writeWindow(voucherId, seckillVoucher.getBeginTime(), seckillVoucher.getEndTime());
        return healed;
    }

    private void writeWindow(Long voucherId, LocalDateTime beginTime, LocalDateTime endTime) {
        String window = toMillis(beginTime) + ":" + toMillis(endTime);
        stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_WINDOW_KEY + voucherId, window);
    }

    private static long toMillis(LocalDateTime time) {
        return time.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }
}
