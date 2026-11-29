package com.zhiwei.service.impl;

import com.zhiwei.entity.SeckillVoucher;
import com.zhiwei.mapper.SeckillVoucherMapper;
import com.zhiwei.service.ISeckillVoucherService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;

/**
 * <p>
 * 秒杀优惠券表，与优惠券是一对一关系 服务实现类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class SeckillVoucherServiceImpl extends ServiceImpl<SeckillVoucherMapper, SeckillVoucher> implements ISeckillVoucherService {

}
