package com.zhiwei.controller;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.entity.Shop;
import com.zhiwei.service.IShopService;
import com.zhiwei.utils.MerchantHolder;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

/**
 * 管理端本店维护（Phase 5）：归属强制——只能读改自己绑定的店铺
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@RestController
@RequestMapping("/admin/shop")
public class AdminShopController {

    @Resource
    private IShopService shopService;

    @GetMapping
    public Result myShop() {
        Merchant merchant = MerchantHolder.getMerchant();
        return shopService.queryById(merchant.getShopId());
    }

    @PutMapping
    public Result updateMyShop(@RequestBody Shop shop) {
        Merchant merchant = MerchantHolder.getMerchant();
        if (shop.getId() != null && !shop.getId().equals(merchant.getShopId())) {
            return Result.fail("只能修改自己绑定的店铺");
        }
        shop.setId(merchant.getShopId());
        return shopService.update(shop);
    }
}