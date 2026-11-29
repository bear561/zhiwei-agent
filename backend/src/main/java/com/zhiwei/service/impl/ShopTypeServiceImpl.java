package com.zhiwei.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.ShopType;
import com.zhiwei.mapper.ShopTypeMapper;
import com.zhiwei.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.utils.RedisConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;
import java.util.List;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Result queryShopList() {
        String key = RedisConstants.SHOP_TYPE_LIST;

        // 1. 查询Redis缓存
        List<String> shopTypeJsonList = stringRedisTemplate.opsForList().range(key, 0, -1);

        // 2. 缓存命中则返回
        if (shopTypeJsonList != null && !shopTypeJsonList.isEmpty()) {
            // 将JSON字符串转换为ShopType对象列表
            List<ShopType> shopTypes = shopTypeJsonList.stream()
                    .map(json -> JSONUtil.toBean(json, ShopType.class))
                    .collect(Collectors.toList());
            return Result.ok(shopTypes);
        }

        // 3. 缓存未命中，查询数据库
        List<ShopType> list = query().list();

        // 4. 数据库查询结果为空
        if (list == null || list.isEmpty()) {
            return Result.fail("店铺类型不存在");
        }

        // 5. 查询成功，存入Redis并返回
        List<String> jsonList = list.stream()
                .map(shopType -> JSONUtil.toJsonStr(shopType))
                .collect(Collectors.toList());
        stringRedisTemplate.opsForList().rightPushAll(key, jsonList);

        return Result.ok(list);
    }

}
