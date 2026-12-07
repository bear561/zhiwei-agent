package com.zhiwei.agent.dto;

import com.zhiwei.entity.VoucherOrder;

import java.util.Map;

/**
 * 订单工具视图（干净 DTO）：状态码翻译为中文
 *
 * @author xiongjie
 * @since 2026-12-08
 */
public record OrderBrief(Long id, Long voucherId, Integer status, String statusText,
                         Integer payType, String createTime) {

    private static final Map<Integer, String> STATUS_TEXT = Map.of(
            1, "未支付", 2, "已支付", 3, "已核销", 4, "已取消", 5, "退款中", 6, "已退款");

    public static OrderBrief from(VoucherOrder order) {
        return new OrderBrief(order.getId(), order.getVoucherId(), order.getStatus(),
                STATUS_TEXT.getOrDefault(order.getStatus(), "未知"), order.getPayType(),
                order.getCreateTime() == null ? null : order.getCreateTime().toString());
    }
}