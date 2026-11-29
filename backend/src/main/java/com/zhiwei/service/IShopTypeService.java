package com.zhiwei.service;

import com.zhiwei.dto.Result;
import com.zhiwei.entity.ShopType;
import com.baomidou.mybatisplus.extension.service.IService;

import java.util.List;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public interface IShopTypeService extends IService<ShopType> {

    //添加redis的商店类型列表
    Result queryShopList();
}
