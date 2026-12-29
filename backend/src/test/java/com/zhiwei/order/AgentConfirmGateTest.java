package com.zhiwei.order;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhiwei.agent.controller.AgentOrderController;
import com.zhiwei.agent.dto.ChatMessageView;
import com.zhiwei.agent.dto.OrderConfirmRequest;
import com.zhiwei.agent.service.AgentSessionService;
import com.zhiwei.dto.Result;
import com.zhiwei.dto.UserDTO;
import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 秒杀确认门测试（2026-12-23）：
 * 未提议/过期被拒、GETDEL 一次性消费（重复点击被拒）、重提后仍被 Lua 一人一单拒绝、仅生成一条订单。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
class AgentConfirmGateTest {

    private static final long TEST_SHOP_ID = 999_998L;
    private static final long TEST_USER_ID = 9_200_001L;
    private static final String STREAM_KEY = "stream.orders";
    private static final String CONV_ID = TEST_USER_ID + ":confirmtest";

    @Resource
    private AgentOrderController agentOrderController;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private ISeckillVoucherService seckillVoucherService;

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private AgentSessionService agentSessionService;

    private Long voucherId;

    @AfterEach
    void cleanup() {
        UserHolder.removeUser();
        if (voucherId == null) {
            return;
        }
        voucherOrderService.remove(new QueryWrapper<VoucherOrder>().eq("voucher_id", voucherId));
        seckillVoucherService.removeById(voucherId);
        voucherService.removeById(voucherId);
        stringRedisTemplate.delete(RedisConstants.SECKILL_STOCK_KEY + voucherId);
        stringRedisTemplate.delete("seckill:order:" + voucherId);
        stringRedisTemplate.delete(RedisConstants.AGENT_CONFIRM_KEY + TEST_USER_ID + ":" + voucherId);
        stringRedisTemplate.delete(RedisConstants.ADMIN_ORDER_STATS_KEY + TEST_SHOP_ID);
        stringRedisTemplate.delete("agent:chat:mem:" + CONV_ID);
        cleanStreamRecords();
        voucherId = null;
    }

    @Test
    void confirmGate_atomicConsumeAndDuplicateRejected() throws Exception {
        createVoucher(2);
        UserDTO user = new UserDTO();
        user.setId(TEST_USER_ID);
        user.setNickName("confirm-tester");
        UserHolder.saveUser(user);

        OrderConfirmRequest request = new OrderConfirmRequest();
        request.setVoucherId(voucherId);
        request.setConversationId(CONV_ID);

        // 1) 未提议/已过期：拒绝
        Result noProposal = agentOrderController.confirm(request);
        assertFalse(noProposal.getSuccess());
        assertTrue(noProposal.getErrorMsg().contains("过期"));

        // 2) 写入待确认提议 → 首次确认成功，键被 GETDEL 消费
        seedProposal();
        Result first = agentOrderController.confirm(request);
        assertTrue(first.getSuccess(), "首次确认应成功: " + first.getErrorMsg());
        assertNotNull(first.getData());
        assertFalse(Boolean.TRUE.equals(stringRedisTemplate.hasKey(confirmKey())), "确认后提议键应被原子删除");
        List<ChatMessageView> memory = agentSessionService.listMessages(TEST_USER_ID, CONV_ID);
        assertTrue(memory.stream().anyMatch(m -> "assistant".equals(m.role())
                        && m.content().contains("已确认下单成功")),
                "确认成功结果应写回会话记忆（下一轮模型能看到已下单事实）");

        // 3) 重复点击：键已不存在 → 拒绝，不会二次下单
        Result second = agentOrderController.confirm(request);
        assertFalse(second.getSuccess());
        assertTrue(second.getErrorMsg().contains("过期"));

        // 4) 重新提议再确认：确认门放行后仍被 Lua 一人一单拦截
        seedProposal();
        Result duplicateOrder = agentOrderController.confirm(request);
        assertFalse(duplicateOrder.getSuccess());
        assertEquals("不能重复下单", duplicateOrder.getErrorMsg());

        // 5) 异步落库仅一条订单
        assertEquals(1, awaitOrderCount(1, 10_000), "同一用户只应落库一条订单");
        Thread.sleep(300);
        assertEquals(1, voucherOrderService.query().eq("voucher_id", voucherId).count());
    }

    @Test
    void confirmGate_rejectsNullVoucherId() {
        UserDTO user = new UserDTO();
        user.setId(TEST_USER_ID);
        UserHolder.saveUser(user);
        OrderConfirmRequest request = new OrderConfirmRequest();
        Result result = agentOrderController.confirm(request);
        assertFalse(result.getSuccess());
        assertEquals("voucherId 不能为空", result.getErrorMsg());
    }

    private String confirmKey() {
        return RedisConstants.AGENT_CONFIRM_KEY + TEST_USER_ID + ":" + voucherId;
    }

    private void seedProposal() {
        stringRedisTemplate.opsForValue().set(confirmKey(),
                "{\"needConfirm\":true,\"voucherId\":" + voucherId + "}", 5, TimeUnit.MINUTES);
    }

    private void createVoucher(int stock) {
        Voucher voucher = new Voucher()
                .setShopId(TEST_SHOP_ID)
                .setTitle("确认门测试券")
                .setPayValue(100L)
                .setActualValue(1000L)
                .setType(1)
                .setStatus(1);
        voucherService.save(voucher);
        voucherId = voucher.getId();
        seckillVoucherService.save(new SeckillVoucher()
                .setVoucherId(voucherId)
                .setStock(stock)
                .setBeginTime(LocalDateTime.now().minusHours(1))
                .setEndTime(LocalDateTime.now().plusHours(1)));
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
        }
    }
}
