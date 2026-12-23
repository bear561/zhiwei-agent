package com.zhiwei.agent;

import com.zhiwei.agent.dto.OrderBrief;
import com.zhiwei.agent.dto.UiSink;
import com.zhiwei.agent.tool.OrderTools;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.IVoucherOrderService;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单工具安全与结构化回传测试（2026-12-23）：
 * 铁律 1：userId 只来自 ToolContext；铁律 2 配套：订单详情/列表严格归属校验（防提示注入 IDOR）；
 * 命中订单写入 UiSink 供 SSE ui 事件渲染卡片。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
@SpringBootTest
class OrderToolsSecurityTest {

    private static final long USER_A = 9_300_001L;
    private static final long USER_B = 9_300_002L;

    @Resource
    private OrderTools orderTools;

    @Resource
    private IVoucherOrderService voucherOrderService;

    private VoucherOrder orderA;
    private VoucherOrder orderB;

    @BeforeEach
    void setUp() {
        orderA = newOrder(USER_A, 1);
        orderB = newOrder(USER_B, 2);
        voucherOrderService.save(orderA);
        voucherOrderService.save(orderB);
    }

    @AfterEach
    void tearDown() {
        if (orderA != null) {
            voucherOrderService.removeById(orderA.getId());
        }
        if (orderB != null) {
            voucherOrderService.removeById(orderB.getId());
        }
    }

    @Test
    void orderDetail_onlyOwnerCanRead() {
        UiSink sink = new UiSink();
        // 用户 B 试图查用户 A 的订单 → 拒绝且不写入卡片
        assertNull(orderTools.orderDetail(orderA.getId(), context(USER_B, sink)));
        assertTrue(sink.isEmpty());

        // 用户 A 查自己的订单 → 返回并写入 UiSink
        OrderBrief brief = orderTools.orderDetail(orderA.getId(), context(USER_A, sink));
        assertNotNull(brief);
        assertEquals(orderA.getId(), brief.id());
        assertEquals(1, sink.orders().size());
        assertEquals(orderA.getId(), sink.orders().get(0).id());
    }

    @Test
    void myOrders_onlyReturnsCurrentUserAndFillsSink() {
        UiSink sinkA = new UiSink();
        List<OrderBrief> listA = orderTools.myOrders(context(USER_A, sinkA), null);
        assertEquals(1, listA.size());
        assertEquals(orderA.getId(), listA.get(0).id());
        assertFalse(sinkA.orders().stream().anyMatch(o -> o.id().equals(orderB.getId())));
        assertEquals(1, sinkA.orders().size());

        UiSink sinkB = new UiSink();
        List<OrderBrief> listB = orderTools.myOrders(context(USER_B, sinkB), 2);
        assertEquals(1, listB.size());
        assertEquals(orderB.getId(), listB.get(0).id());

        // 状态过滤生效：用户 A 只有未支付(1)，查已支付(2)为空
        UiSink sinkEmpty = new UiSink();
        assertTrue(orderTools.myOrders(context(USER_A, sinkEmpty), 2).isEmpty());
    }

    private ToolContext context(long userId, UiSink sink) {
        Map<String, Object> map = new HashMap<>();
        map.put("userId", userId);
        map.put("uiSink", sink);
        return new ToolContext(map);
    }

    private VoucherOrder newOrder(long userId, int status) {
        VoucherOrder order = new VoucherOrder()
                .setId(System.nanoTime())
                .setUserId(userId)
                .setVoucherId(10L)
                .setPayType(1)
                .setStatus(status)
                .setCreateTime(LocalDateTime.now());
        return order;
    }
}
