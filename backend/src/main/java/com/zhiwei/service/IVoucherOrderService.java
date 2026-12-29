package com.zhiwei.service;

import com.zhiwei.dto.OrderView;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * 秒杀订单服务：Lua 预扣下单、异步落库、支付与超时关单。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public interface IVoucherOrderService extends IService<VoucherOrder> {

    //秒杀
    Result seckillVoucher(Long voucherId);

    //显式 userId 重载：供 Agent 确认门在 servlet 线程调用（铁律 1/2）
    Result seckillVoucher(Long voucherId, Long userId);

    void createVoucherOrder(VoucherOrder voucherOrder);

    /** 当前用户的订单列表（可选按状态过滤），附带券信息与支付截止时间 */
    Result queryMyOrders(Integer status);

    List<OrderView> queryMyOrders(Long userId, Integer status);

    /** 支付订单（演示：直接标记已支付）；只能支付本人未支付订单 */
    Result payOrder(Long orderId);

    Result payOrder(Long orderId, Long userId);

    /** 未支付订单取消并回补库存；非未支付状态返回 false（供超时任务与测试调用） */
    boolean cancelIfUnpaid(Long orderId);

    /**
     * 扫描到期未支付的订单并取消、回补库存。
     * 由定时任务调用；多实例下用 Redisson 锁保证同一轮只有一个实例在扫。
     *
     * @return 本轮取消的订单数
     */
    int cancelExpiredOrders();
}
