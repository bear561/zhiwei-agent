package com.zhiwei.controller;

import com.zhiwei.dto.AdminLoginRequest;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.service.IMerchantService;
import com.zhiwei.utils.MerchantHolder;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

/**
 * 管理端登录/登出/当前商家（Phase 5）。
 * /admin/login 公开；其余 /admin/** 由 AdminAuthInterceptor 鉴权。
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@RestController
@RequestMapping("/admin")
public class AdminAuthController {

    @Resource
    private IMerchantService merchantService;

    @PostMapping("/login")
    public Result login(@RequestBody AdminLoginRequest request) {
        return merchantService.login(request.getPhone(), request.getPassword());
    }

    @PostMapping("/logout")
    public Result logout(@RequestHeader(value = "authorization", required = false) String token) {
        return merchantService.logout(token);
    }

    @GetMapping("/me")
    public Result me() {
        Merchant merchant = MerchantHolder.getMerchant();
        merchant.setPassword(null);
        return Result.ok(merchant);
    }
}