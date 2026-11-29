package com.zhiwei.service;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.Shop;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public interface IShopService extends IService<Shop> {

    //根据id查询店铺
    Result queryById(Long id);

    //修改
    Result update(Shop shop);

    Result getByLogicEx(Long id);

    Result queryShopByType(Integer typeId, Integer current, Double x, Double y);
}
