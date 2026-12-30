package com.zhiwei.order;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单消息死信集成测试（2026-12-29）：user_id 无法落库的消息反复投递失败后应转入 stream.orders.dead 并 ACK，
 * 不再无限重试阻塞消费组。用真实测试券让失败发生在落库阶段（库存不足分支只记日志不抛异常，不算毒消息）。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
class DeadLetterTest {

    private static final String POISON_ORDER_ID = "930000000001";
    private static final long TEST_SHOP_ID = 999_994L;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private IVoucherOrderService voucherOrderService;

    private Long voucherId;

    @BeforeEach
    void createVoucher() {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("死信测试秒杀券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        voucherService.save(voucher);
        voucherId = voucher.getId();
        seckillVoucherService.save(new SeckillVoucher()
                .setVoucherId(voucherId)
                .setStock(5)
                .setBeginTime(LocalDateTime.now().minusHours(1))
                .setEndTime(LocalDateTime.now().plusHours(1)));
        voucherService.healSeckillKeys(voucherId);
    }

    @AfterEach
    void cleanup() {
        deleteMatching(RedisConstants.ORDER_STREAM_KEY);
        deleteMatching(RedisConstants.ORDER_DEAD_STREAM_KEY);
        voucherOrderService.remove(new QueryWrapper<VoucherOrder>().eq("id", Long.parseLong(POISON_ORDER_ID)));
        if (voucherId != null) {
            seckillVoucherService.removeById(voucherId);
            voucherService.removeById(voucherId);
            stringRedisTemplate.delete(RedisConstants.SECKILL_STOCK_KEY + voucherId);
            stringRedisTemplate.delete(RedisConstants.SECKILL_WINDOW_KEY + voucherId);
            stringRedisTemplate.delete(RedisConstants.ADMIN_ORDER_STATS_KEY + TEST_SHOP_ID);
        }
    }

    @Test
    void poisonMessage_isMovedToDeadLetterAfterMaxDeliveries() throws Exception {
        // user_id 无法转换为数字 → 落库时违反非空约束；券真实存在，扣库存分支会先成功再随事务回滚
        stringRedisTemplate.opsForStream().add(RedisConstants.ORDER_STREAM_KEY,
                Map.of("userId", "not-a-number", "voucherId", String.valueOf(voucherId), "id", POISON_ORDER_ID));

        // 消费线程每 2 秒重新认领一次，5 次投递约需 10 秒
        // 每次重试需等待 PEL 重试间隔（2s），5 次投递在负载较高的 CI 机器上可能需要 40s+，留足等待时间
        long deadline = System.currentTimeMillis() + Duration.ofSeconds(90).toMillis();
        boolean deadLettered = false;
        while (System.currentTimeMillis() < deadline && !deadLettered) {
            Thread.sleep(500);
            deadLettered = contains(RedisConstants.ORDER_DEAD_STREAM_KEY);
        }
        assertTrue(deadLettered, "毒消息应在投递次数超限后转入死信流");
        assertNull(voucherOrderService.getById(Long.parseLong(POISON_ORDER_ID)), "毒消息不应落库");
        assertEqualsStockRestored();

        // 原消息已 ACK：不再出现在消费组的 PEL 中
        PendingMessages pending = stringRedisTemplate.opsForStream().pending(
                RedisConstants.ORDER_STREAM_KEY, "g1", Range.unbounded(), 1000);
        if (pending != null) {
            for (PendingMessage message : pending) {
                assertFalse(POISON_ORDER_ID.equals(payloadOrderId(message.getId())),
                        "转入死信后的原消息不应再留在 PEL: " + message.getIdAsString());
            }
        }
    }

    private void assertEqualsStockRestored() {
        Integer stock = seckillVoucherService.getById(voucherId).getStock();
        assertTrue(stock != null && stock == 5, "失败事务应回滚库存扣减，实际 stock=" + stock);
    }

    private boolean contains(String streamKey) {
        List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
                .range(streamKey, Range.unbounded());
        if (records == null) {
            return false;
        }
        return records.stream().anyMatch(r -> POISON_ORDER_ID.equals(String.valueOf(r.getValue().get("id"))));
    }

    private String payloadOrderId(RecordId id) {
        List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
                .range(RedisConstants.ORDER_STREAM_KEY, Range.closed(id.getValue(), id.getValue()));
        if (records == null || records.isEmpty()) {
            return null;
        }
        return String.valueOf(records.get(0).getValue().get("id"));
    }

    private void deleteMatching(String streamKey) {
        List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream().range(streamKey, Range.unbounded());
        if (records == null) {
            return;
        }
        for (MapRecord<String, Object, Object> record : records) {
            if (POISON_ORDER_ID.equals(String.valueOf(record.getValue().get("id")))) {
                stringRedisTemplate.opsForStream().delete(streamKey, record.getId());
            }
        }
    }
}
