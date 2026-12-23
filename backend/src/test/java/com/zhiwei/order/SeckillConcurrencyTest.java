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
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 秒杀并发集成测试（2026-12-23）：
 * 验证 Lua 预扣 + Stream 异步落库在并发下不超卖、一人一单、DB 库存与订单一致。
 * 测试券绑定 shopId=999999，统计 key 与业务数据隔离，@AfterEach 清理。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
class SeckillConcurrencyTest {

    private static final long TEST_SHOP_ID = 999_999L;
    private static final String STREAM_KEY = "stream.orders";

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
        voucherOrderService.remove(new QueryWrapper<VoucherOrder>().eq("voucher_id", voucherId));
        seckillVoucherService.removeById(voucherId);
        voucherService.removeById(voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_STOCK_KEY + voucherId);
        stringRedisTemplate.delete("seckill:order:" + voucherId);
        stringRedisTemplate.delete(RedisConstants.ADMIN_ORDER_STATS_KEY + TEST_SHOP_ID);
        cleanStreamRecords();
        voucherId = null;
    }

    @Test
    void concurrentSeckill_neverOversells() throws Exception {
        int stock = 10;
        int users = 60;
        createVoucher(stock);

        // 线程数须 ≥ 并发任务数，否则等待栅栏的线程占满池、其余任务入队永远无法就绪
        ExecutorService pool = Executors.newFixedThreadPool(users);
        CountDownLatch ready = new CountDownLatch(users);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Result>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < users; i++) {
                long userId = 9_000_000L + i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    go.await(10, TimeUnit.SECONDS);
                    return voucherOrderService.seckillVoucher(voucherId, userId);
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS), "压测线程未就绪");
            go.countDown();

            int success = 0;
            for (Future<Result> future : futures) {
                Result result = future.get(20, TimeUnit.SECONDS);
                if (Boolean.TRUE.equals(result.getSuccess())) {
                    success++;
                }
            }
            assertEquals(stock, success, "成功预扣数应恰好等于库存（不超卖）");
        } finally {
            pool.shutdownNow();
        }

        assertEquals("0", stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId),
                "Redis 库存应扣至 0");
        // Stream 异步消费，轮询等待落库
        long count = awaitOrderCount(stock, 15_000);
        assertEquals(stock, count, "订单落库数应等于库存");
        assertEquals(0, seckillVoucherService.getById(voucherId).getStock(), "DB 库存应扣至 0");

        List<VoucherOrder> orders = voucherOrderService.query().eq("voucher_id", voucherId).list();
        assertEquals(stock, orders.stream().map(VoucherOrder::getUserId).distinct().count(), "每人仅一单");
    }

    @Test
    void sameUser_canOnlySeckillOnce() throws Exception {
        int stock = 5;
        createVoucher(stock);
        long userId = 9_100_001L;

        int success = 0;
        for (int i = 0; i < 10; i++) {
            Result result = voucherOrderService.seckillVoucher(voucherId, userId);
            if (Boolean.TRUE.equals(result.getSuccess())) {
                success++;
            }
        }
        assertEquals(1, success, "同一用户重复请求只能成功一次");
        assertEquals(String.valueOf(stock - 1),
                stringRedisTemplate.opsForValue().get(RedisConstants.SECKILL_STOCK_KEY + voucherId));
        assertEquals(1, awaitOrderCount(1, 10_000), "DB 仅一条订单");
    }

    private void createVoucher(int stock) {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("并发测试秒杀券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        voucherService.save(voucher);
        voucherId = voucher.getId();
        SeckillVoucher seckill = new SeckillVoucher()
                .setVoucherId(voucherId)
                .setStock(stock)
                .setBeginTime(LocalDateTime.now().minusHours(1))
                .setEndTime(LocalDateTime.now().plusHours(1));
        seckillVoucherService.save(seckill);
        stringRedisTemplate.opsForValue().set(RedisConstants.SECKILL_STOCK_KEY + voucherId, String.valueOf(stock));
        stringRedisTemplate.delete("seckill:order:" + voucherId);
    }

    private long awaitOrderCount(long expected, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        long count = 0;
        while (System.currentTimeMillis() < deadline) {
            count = voucherOrderService.query().eq("voucher_id", voucherId).count();
            if (count >= expected) {
                return count;
            }
            Thread.sleep(150);
        }
        return count;
    }

    private void cleanStreamRecords() {
        try {
            List<MapRecord<String, Object, Object>> records =
                    stringRedisTemplate.opsForStream().range(STREAM_KEY, Range.unbounded());
            if (records == null) {
                return;
            }
            for (MapRecord<String, Object, Object> record : records) {
                Object v = record.getValue().get("voucherId");
                if (v != null && String.valueOf(v).equals(String.valueOf(voucherId))) {
                    stringRedisTemplate.opsForStream().delete(STREAM_KEY, record.getId());
                }
            }
        } catch (Exception ignored) {
            // Redis 不可用等由测试环境问题暴露在断言侧
        }
    }
}
