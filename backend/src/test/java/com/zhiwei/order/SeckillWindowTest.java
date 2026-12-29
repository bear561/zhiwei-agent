package com.zhiwei.order;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 秒杀时间窗与 Redis 键自愈集成测试（2026-12-29）：
 * 未开始/已结束拒绝、不存在的券拒绝、时间窗或库存键缺失时按数据库自愈后可继续抢购、发券参数校验。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
class SeckillWindowTest {

    private static final long TEST_SHOP_ID = 999_995L;
    private static final long USER = 9_300_001L;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private Long voucherId;

    @AfterEach
    void cleanup() {
        if (voucherId == null) {
            return;
        }
        for (VoucherOrder order : voucherOrderService.query().eq("voucher_id", voucherId).list()) {
            stringRedisTemplate.opsForZSet().remove(RedisConstants.ORDER_DELAY_KEY, String.valueOf(order.getId()));
        }
        voucherOrderService.remove(new QueryWrapper<VoucherOrder>().eq("voucher_id", voucherId));
        seckillVoucherService.removeById(voucherId);
        voucherService.removeById(voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_STOCK_KEY + voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_ORDER_KEY + voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_WINDOW_KEY + voucherId);
        stringRedisTemplate.delete(RedisConstants.ADMIN_ORDER_STATS_KEY + TEST_SHOP_ID);
        voucherId = null;
    }

    @Test
    void rejectsWhenNotStartedOrEnded() {
        createVoucher(5, LocalDateTime.now().plusHours(1), LocalDateTime.now().plusHours(2));
        assertEquals("秒杀尚未开始", voucherOrderService.seckillVoucher(voucherId, USER).getErrorMsg());

        seckillVoucherService.update()
                .set("begin_time", LocalDateTime.now().minusHours(2))
                .set("end_time", LocalDateTime.now().minusHours(1))
                .eq("voucher_id", voucherId)
                .update();
        voucherService.healSeckillKeys(voucherId);
        assertEquals("秒杀已结束", voucherOrderService.seckillVoucher(voucherId, USER).getErrorMsg());
    }

    @Test
    void unknownVoucher_isRejectedWithoutHealing() {
        Result result = voucherOrderService.seckillVoucher(99_999_999L, USER);
        assertFalse(Boolean.TRUE.equals(result.getSuccess()));
        assertEquals("活动不存在", result.getErrorMsg());
    }

    @Test
    void missingRedisKeys_areHealedFromDatabaseAndSeckillSucceeds() {
        createVoucher(3, LocalDateTime.now().minusHours(1), LocalDateTime.now().plusHours(1));
        // 模拟 Redis 清库：库存键与时间窗键都不存在
        stringRedisTemplate.delete(RedisConstants.SECKILL_STOCK_KEY + voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_WINDOW_KEY + voucherId);

        Result result = voucherOrderService.seckillVoucher(voucherId, USER);
        assertTrue(Boolean.TRUE.equals(result.getSuccess()), "键缺失应按数据库自愈后成功");
        assertEquals("2", stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId), "自愈后预扣 1");
        assertTrue(Boolean.TRUE.equals(stringRedisTemplate.hasKey(RedisConstants.SECKILL_WINDOW_KEY + voucherId)));
        Long orderSetTtl = stringRedisTemplate.getExpire(RedisConstants.SECKILL_ORDER_KEY + voucherId);
        assertTrue(orderSetTtl != null && orderSetTtl > 0, "一人一单集合应设置活动结束后过期的 TTL");

        // 运行中的预扣值不会被重建覆盖：再删掉库存键前先改成 1，重建应按数据库补建（数据库仍是 3）
        stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_STOCK_KEY + voucherId, "1");
        voucherService.syncSeckillKeys(TEST_SHOP_ID);
        assertEquals("1", stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId), "同步不得覆盖已有的预扣值");
    }

    @Test
    void addSeckillVoucher_validatesTimeWindowAndStock() {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("参数校验券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1)
                .setStock(1)
                .setBeginTime(LocalDateTime.now().plusHours(2))
                .setEndTime(LocalDateTime.now().plusHours(1));
        assertThrows(IllegalArgumentException.class, () -> voucherService.addSeckillVoucher(voucher), "结束早于开始应被拒绝");

        Voucher noStock = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("参数校验券2")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        assertThrows(IllegalArgumentException.class, () -> voucherService.addSeckillVoucher(noStock), "缺少库存/时间应被拒绝");
    }

    private void createVoucher(int stock, LocalDateTime begin, LocalDateTime end) {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("时间窗测试秒杀券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        voucherService.save(voucher);
        voucherId = voucher.getId();
        seckillVoucherService.save(new SeckillVoucher()
                .setVoucherId(voucherId)
                .setStock(stock)
                .setBeginTime(begin)
                .setEndTime(end));
        stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_STOCK_KEY + voucherId, String.valueOf(stock));
        stringRedisTemplate.delete(RedisConstants.SECKILL_ORDER_KEY + voucherId);
        voucherService.healSeckillKeys(voucherId);
    }
}
