package com.zhiwei.controller;

import com.zhiwei.dto.Result;
import com.zhiwei.service.IVoucherService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

/**
 * 优惠券查询接口（C 端只读）。发券统一走 /admin/**（AdminVoucherController）。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@RestController
@RequestMapping("/voucher")
public class VoucherController {

    @Resource
    private IVoucherService voucherService;

    /**
     * 查询店铺的优惠券列表
     * @param shopId 店铺id
     * @return 优惠券列表
     */
    @GetMapping("/list/{shopId}")
    public Result queryVoucherOfShop(@PathVariable("shopId") Long shopId) {
        return voucherService.queryVoucherOfShop(shopId);
    }
}
