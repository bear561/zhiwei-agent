package com.zhiwei.order;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhiwei.dto.OrderView;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.SystemConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单生命周期集成测试（2026-12-29）：下单（异步落库）→ 支付 / 超时关单（回补库存、允许再次抢购）。
 * 测试券绑定 shopId=999998，与业务数据隔离，@AfterEach 清理。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
class OrderLifecycleTest {

    private static final long TEST_SHOP_ID = 999_998L;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private Long voucherId;

    @BeforeEach
    void createVoucher() {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("生命周期测试秒杀券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        voucherService.save(voucher);
        voucherId = voucher.getId();
        seckillVoucherService.save(new SeckillVoucher()
                .setVoucherId(voucherId)
                .setStock(2)
                .setBeginTime(LocalDateTime.now().minusHours(1))
                .setEndTime(LocalDateTime.now().plusHours(1)));
        stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_STOCK_KEY + voucherId, "2");
        stringRedisTemplate.delete(RedisConstants.SECKILL_ORDER_KEY + voucherId);
    }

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
        stringRedisTemplate.delete(RedisConstants.ADMIN_ORDER_STATS_KEY + TEST_SHOP_ID);
        voucherId = null;
    }

    @Test
    void pay_marksOrderPaidAndRejectsRepeatOrForeignPay() throws Exception {
        long owner = 9_200_001L;
        long other = 9_200_002L;
        Result seckill = voucherOrderService.seckillVoucher(voucherId, owner);
        assertTrue(Boolean.TRUE.equals(seckill.getSuccess()), "应能成功下单");
        Long orderId = (Long) seckill.getData();

        // 异步落库后可查到未支付订单，并带支付截止时间
        VoucherOrder order = awaitOrder(orderId);
        assertEquals(SystemConstants.ORDER_UNPAID, order.getStatus());
        List<OrderView> views = voucherOrderService.queryMyOrders(owner, null);
        assertEquals(1, views.size());
        assertEquals("生命周期测试秒杀券", views.get(0).voucherTitle());
        assertNotNull(views.get(0).payDeadline());
        assertTrue(voucherOrderService.queryMyOrders(other, null).isEmpty(), "他人看不到我的订单");

        // 支付：成功后状态已支付、记录支付时间、延迟队列移除
        assertTrue(Boolean.TRUE.equals(voucherOrderService.payOrder(orderId, owner).getSuccess()));
        VoucherOrder paid = voucherOrderService.getById(orderId);
        assertEquals(SystemConstants.ORDER_PAID, paid.getStatus());
        assertNotNull(paid.getPayTime());
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.opsForZSet()
                .score(RedisConstants.ORDER_DELAY_KEY, String.valueOf(orderId)) != null), "支付后应移出延迟队列");

        // 重复支付、他人支付均被拒绝
        assertFalse(Boolean.TRUE.equals(voucherOrderService.payOrder(orderId, owner).getSuccess()), "重复支付应被拒绝");
        assertFalse(Boolean.TRUE.equals(voucherOrderService.payOrder(orderId, other).getSuccess()), "他人支付应被拒绝");
    }

    @Test
    void timeout_cancelsOrderRestoresStockAndAllowsRebuy() throws Exception {
        long userId = 9_200_003L;
        Result seckill = voucherOrderService.seckillVoucher(voucherId, userId);
        assertTrue(Boolean.TRUE.equals(seckill.getSuccess()));
        Long orderId = (Long) seckill.getData();
        awaitOrder(orderId);
        assertEquals("1", stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId));

        // 把支付截止时间拨到过去，驱动延迟队列到期（测试上下文中的定时任务也会扫，按结果轮询而非依赖返回值）
        stringRedisTemplate.opsForZSet().add(RedisConstants.ORDER_DELAY_KEY, String.valueOf(orderId),
                System.currentTimeMillis() - 1_000);
        long deadline = System.currentTimeMillis() + 10_000;
        VoucherOrder cancelledOrder = null;
        while (System.currentTimeMillis() < deadline) {
            voucherOrderService.cancelExpiredOrders();
            cancelledOrder = voucherOrderService.getById(orderId);
            if (cancelledOrder != null && cancelledOrder.getStatus() == SystemConstants.ORDER_CANCELLED) {
                break;
            }
            Thread.sleep(200);
        }
        assertTrue(cancelledOrder != null && cancelledOrder.getStatus() == SystemConstants.ORDER_CANCELLED, "到期订单应被取消");

        // 状态已取消，DB/Redis 库存与一人一单集合均已回补，订单可再次抢购
        assertEquals(2, seckillVoucherService.getById(voucherId).getStock(), "DB 库存应回补");
        assertEquals("2", stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId), "Redis 库存应回补");
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.opsForSet()
                .isMember(RedisConstants.SECKILL_ORDER_KEY + voucherId, String.valueOf(userId))), "一人一单集合应移除");

        assertFalse(Boolean.TRUE.equals(voucherOrderService.payOrder(orderId, userId).getSuccess()), "已取消订单不可支付");
        assertTrue(Boolean.TRUE.equals(voucherOrderService.seckillVoucher(voucherId, userId).getSuccess()), "取消后可重新抢购");

        // 同一订单再次到期不会重复回补库存（状态条件更新兜底）
        stringRedisTemplate.opsForZSet().add(RedisConstants.ORDER_DELAY_KEY, String.valueOf(orderId),
                System.currentTimeMillis() - 1_000);
        voucherOrderService.cancelExpiredOrders();
        assertEquals(2, seckillVoucherService.getById(voucherId).getStock(), "已取消订单不应再次回补库存");
    }

    @Test
    void uniqueIndex_blocksSecondActiveOrder_butAllowsAfterCancel() throws Exception {
        long userId = 9_200_004L;
        Result seckill = voucherOrderService.seckillVoucher(voucherId, userId);
        assertTrue(Boolean.TRUE.equals(seckill.getSuccess()));
        Long orderId = (Long) seckill.getData();
        awaitOrder(orderId);

        // 同一用户同一券的第二条有效订单被唯一索引拦截（uk_user_voucher_active）
        VoucherOrder duplicate = new VoucherOrder()
                .setId(9_300_100_001L)
                .setUserId(userId)
                .setVoucherId(voucherId)
                .setStatus(SystemConstants.ORDER_UNPAID);
        assertThrows(DuplicateKeyException.class, () -> voucherOrderService.save(duplicate));

        // 取消后 active_flag 变为 NULL，不再占用一人一名额，可以再次下单
        assertTrue(voucherOrderService.cancelIfUnpaid(orderId));
        voucherOrderService.save(duplicate.setId(9_300_100_002L));
        assertEquals(SystemConstants.ORDER_UNPAID, voucherOrderService.getById(9_300_100_002L).getStatus());
    }

    private VoucherOrder awaitOrder(Long orderId) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 15_000;
        VoucherOrder order = null;
        while (System.currentTimeMillis() < deadline) {
            order = voucherOrderService.getById(orderId);
            if (order != null) {
                return order;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("订单未在超时时间内异步落库: " + orderId);
    }
}
