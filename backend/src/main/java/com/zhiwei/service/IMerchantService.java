package com.zhiwei.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;

/**
 * 商家服务（Phase 5 管理端）
 *
 * @author xiongjie
 * @since 2026-12-10
 */
public interface IMerchantService extends IService<Merchant> {

    Result login(String phone, String password);

    Result logout(String token);
}