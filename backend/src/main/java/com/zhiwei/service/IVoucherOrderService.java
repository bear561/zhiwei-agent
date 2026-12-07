package com.zhiwei.service;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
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
}
