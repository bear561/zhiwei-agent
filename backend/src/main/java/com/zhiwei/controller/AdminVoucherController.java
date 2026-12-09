package com.zhiwei.controller;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.entity.Voucher;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.MerchantHolder;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

/**
 * 管理端券发放（Phase 5）：shopId 强制为绑定店铺，替代 curl 造券
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@RestController
@RequestMapping("/admin")
public class AdminVoucherController {

    @Resource
    private IVoucherService voucherService;

    @GetMapping("/vouchers")
    public Result myVouchers() {
        Merchant merchant = MerchantHolder.getMerchant();
        return voucherService.queryVoucherOfShop(merchant.getShopId());
    }

    @PostMapping("/voucher")
    public Result addVoucher(@RequestBody Voucher voucher) {
        voucher.setShopId(MerchantHolder.getMerchant().getShopId());
        voucherService.save(voucher);
        return Result.ok(voucher.getId());
    }

    @PostMapping("/voucher/seckill")
    public Result addSeckillVoucher(@RequestBody Voucher voucher) {
        voucher.setShopId(MerchantHolder.getMerchant().getShopId());
        voucherService.addSeckillVoucher(voucher);
        return Result.ok(voucher.getId());
    }
}