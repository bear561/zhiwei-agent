package com.zhiwei.agent.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * 结构化 UI 回传 holder（与 ProposalSink 同理）：Spring AI 的 ToolContext Map 不可变/会被拷贝，
 * 但 value 引用共享——工具把命中的店铺/订单写入此 sink，Controller 在流结束后发 SSE ui 事件。
 * 工具循环可能运行在 Reactor 线程，故所有读写方法加锁。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public class UiSink {

    /** 单次回复最多展示的卡片数量，避免上下文/页面过长 */
    private static final int MAX_ITEMS = 8;

    private final List<ShopCard> shops = new ArrayList<>();
    private final List<OrderBrief> orders = new ArrayList<>();

    public synchronized void addShop(ShopCard card) {
        if (card == null || card.id() == null || shops.size() >= MAX_ITEMS) {
            return;
        }
        if (shops.stream().noneMatch(s -> s.id().equals(card.id()))) {
            shops.add(card);
        }
    }

    public synchronized void addOrder(OrderBrief order) {
        if (order == null || order.id() == null || orders.size() >= MAX_ITEMS) {
            return;
        }
        if (orders.stream().noneMatch(o -> o.id().equals(order.id()))) {
            orders.add(order);
        }
    }

    public synchronized List<ShopCard> shops() {
        return List.copyOf(shops);
    }

    public synchronized List<OrderBrief> orders() {
        return List.copyOf(orders);
    }

    public synchronized boolean isEmpty() {
        return shops.isEmpty() && orders.isEmpty();
    }
}
