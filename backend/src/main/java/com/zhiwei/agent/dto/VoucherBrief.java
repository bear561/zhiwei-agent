package com.zhiwei.agent.dto;

import com.zhiwei.entity.Voucher;

/**
 * 优惠券工具视图（干净 DTO，不带 Result 包装）：金额已由分换算为元
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public record VoucherBrief(Long id, String title, String subTitle, String rules,
                           Double payValue, Double actualValue, Integer stock,
                           String beginTime, String endTime) {

    public static VoucherBrief from(Voucher voucher) {
        return new VoucherBrief(voucher.getId(), voucher.getTitle(), voucher.getSubTitle(), voucher.getRules(),
                voucher.getPayValue() == null ? null : voucher.getPayValue() / 100.0,
                voucher.getActualValue() == null ? null : voucher.getActualValue() / 100.0,
                voucher.getStock(),
                voucher.getBeginTime() == null ? null : voucher.getBeginTime().toString(),
                voucher.getEndTime() == null ? null : voucher.getEndTime().toString());
    }
}