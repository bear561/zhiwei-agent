package com.zhiwei.controller;

import com.zhiwei.dto.Result;
import com.zhiwei.service.IVoucherOrderService;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 秒杀订单接口：下单（Lua 预扣 + 异步落库）、我的订单列表、支付（演示）。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@RestController
@RequestMapping("/voucher-order")
public class VoucherOrderController {

    @Resource
    private IVoucherOrderService iVoucherOrderService;

    /**
     * 秒杀下单：资格校验通过即返回订单号，订单由消费线程异步落库
     */
    @PostMapping("seckill/{id}")
    public Result seckillVoucher(@PathVariable("id") Long voucherId) {
        return iVoucherOrderService.seckillVoucher(voucherId);
    }

    /**
     * 我的订单（可选按状态过滤：1 未支付 2 已支付 3 已核销 4 已取消 5 退款中 6 已退款）
     */
    @GetMapping("list")
    public Result myOrders(@RequestParam(value = "status", required = false) Integer status) {
        return iVoucherOrderService.queryMyOrders(status);
    }

    /**
     * 支付订单（演示：余额支付，直接标记已支付）；只能支付本人未支付订单
     */
    @PostMapping("pay/{id}")
    public Result payOrder(@PathVariable("id") Long orderId) {
        return iVoucherOrderService.payOrder(orderId);
    }
}
