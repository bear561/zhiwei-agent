package com.zhiwei.utils;

import com.zhiwei.entity.Merchant;

/**
 * 商家上下文（Phase 5）：AdminAuthInterceptor 在 servlet 线程写入
 *
 * @author xiongjie
 * @since 2026-12-10
 */
public class MerchantHolder {

    private static final ThreadLocal<Merchant> tl = new ThreadLocal<>();

    public static void saveMerchant(Merchant merchant) {
        tl.set(merchant);
    }

    public static Merchant getMerchant() {
        return tl.get();
    }

    public static void removeMerchant() {
        tl.remove();
    }
}