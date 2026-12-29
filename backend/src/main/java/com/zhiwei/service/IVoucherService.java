package com.zhiwei.service;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.Voucher;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * 优惠券服务：店铺券查询、秒杀券发放、秒杀 Redis 键（库存 / 时间窗）同步与自愈。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public interface IVoucherService extends IService<Voucher> {

    Result queryVoucherOfShop(Long shopId);

    /**
     * 发放秒杀券：写库 + 事务提交后写 Redis 库存与时间窗键
     */
    void addSeckillVoucher(Voucher voucher);

    /**
     * 同步秒杀 Redis 键：对未结束的秒杀券补建缺失的库存键（SETNX，不覆盖已有预扣值）并刷新时间窗键。
     *
     * @param shopId 只同步该店铺的券；null 表示全部
     * @return 本次补建库存键的数量
     */
    int syncSeckillKeys(Long shopId);

    /**
     * 自愈单张券的 Redis 键（请求时发现时间窗/库存键缺失时调用）；券不存在或不是秒杀券返回 false
     */
    boolean healSeckillKeys(Long voucherId);
}
