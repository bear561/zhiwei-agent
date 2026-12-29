package com.zhiwei.dto;

import java.time.LocalDateTime;

/**
 * C 端「我的订单」视图：订单 + 券的展示字段（金额单位分，由前端格式化为元）。
 *
 * @param id           订单 id
 * @param voucherId    券 id
 * @param voucherTitle 券名
 * @param payValue     实付金额（分）
 * @param actualValue  抵扣金额（分）
 * @param status       订单状态码（1 未支付 2 已支付 3 已核销 4 已取消 5 退款中 6 已退款）
 * @param createTime   下单时间
 * @param payTime      支付时间
 * @param payDeadline  支付截止时间（未支付时有值，超时自动取消）
 * @author xiongjie
 * @since 2026-12-29
 */
public record OrderView(Long id, Long voucherId, String voucherTitle, Long payValue, Long actualValue,
                        Integer status, LocalDateTime createTime, LocalDateTime payTime, LocalDateTime payDeadline) {
}
