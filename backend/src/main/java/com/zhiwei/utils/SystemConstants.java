package com.zhiwei.utils;

public class SystemConstants {
    public static final String USER_NICK_NAME_PREFIX = "user_";
    public static final int DEFAULT_PAGE_SIZE = 5;
    public static final int MAX_PAGE_SIZE = 10;

    /** 订单状态：未支付（下单初始态） */
    public static final int ORDER_UNPAID = 1;
    /** 订单状态：已支付 */
    public static final int ORDER_PAID = 2;
    /** 订单状态：已取消（超时未支付或用户取消） */
    public static final int ORDER_CANCELLED = 4;
}
