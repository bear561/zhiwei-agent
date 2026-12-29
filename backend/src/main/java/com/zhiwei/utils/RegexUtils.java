package com.zhiwei.utils;

import cn.hutool.core.util.StrUtil;

/**
 * @author xiongjie
 * @since 2026-11-30
 */
public class RegexUtils {
    /**
     * 是否是无效手机格式
     * @param phone 要校验的手机号
     * @return true 表示格式无效，false 表示格式正确
     */
    public static boolean isPhoneInvalid(String phone){
        return mismatch(phone, RegexPatterns.PHONE_REGEX);
    }

    // 不符合正则格式返回 true
    private static boolean mismatch(String str, String regex){
        if (StrUtil.isBlank(str)) {
            return true;
        }
        return !str.matches(regex);
    }
}
