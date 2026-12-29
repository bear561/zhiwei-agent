package com.zhiwei.service.impl;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Shop;
import com.zhiwei.mapper.ShopMapper;
import com.zhiwei.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.SystemConstants;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 店铺服务：cache-aside + 空值缓存（防穿透）、GEO 按距离分页、名称关键字搜索。
 * 逻辑过期/互斥重建的实现见 {@link com.zhiwei.utils.CacheClient}（已实现，未接入主路径）。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Result queryById(Long id) {
        String key = RedisConstants.CACHE_SHOP_KEY + id;
        // 1.从redis中查询缓存
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        // 2.判断是否存在
        if (StrUtil.isNotBlank(shopJson)) {
            // 3.存在直接返回
            Shop shop = JSONUtil.toBean(shopJson, Shop.class);
            return Result.ok(shop);
        }
        // 命中空值（之前查不到时写入的 ""）：防缓存穿透
        if (shopJson != null) {
            return Result.fail("店铺不存在");
        }

        // 4.不存在就查询数据库
        Shop shop = getById(id);
        if (shop == null) {
            // 5.数据库也不存在：写空值缓存（短 TTL）
            stringRedisTemplate.opsForValue().set(key, "", RedisConstants.CACHE_NULL_TTL, TimeUnit.MINUTES);
            return Result.fail("店铺不存在");
        }
        // 6.数据库存在，写入 redis 后返回
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(shop), RedisConstants.CACHE_SHOP_TTL, TimeUnit.MINUTES);
        return Result.ok(shop);
    }

    @Transactional
    @Override
    public Result update(Shop shop) {
        Long id = shop.getId();
        if (id == null) {
            return Result.fail("店铺id不能为空");
        }
        // 1.更新数据库
        updateById(shop);
        // 2.事务提交后再删缓存：提交前删除的话，并发读会把旧值回填并停留到 TTL 到期
        String key = RedisConstants.CACHE_SHOP_KEY + id;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                stringRedisTemplate.delete(key);
            }
        });
        return Result.ok();
    }

    @Override
    public Result queryShopByType(Integer typeId, Integer current, Double x, Double y) {
        int page = Math.max(1, current == null ? 1 : current);
        // 不带坐标：按类型分页
        if (x == null || y == null) {
            Page<Shop> result = query()
                    .eq("type_id", typeId)
                    .page(new Page<>(page, SystemConstants.DEFAULT_PAGE_SIZE));
            return Result.ok(result.getRecords());
        }

        // 带坐标：GEO 5km 内按距离排序，截取第 current 页
        int from = (page - 1) * SystemConstants.DEFAULT_PAGE_SIZE;
        int end = page * SystemConstants.DEFAULT_PAGE_SIZE;
        String key = RedisConstants.SHOP_GEO_KEY + typeId;
        GeoResults<RedisGeoCommands.GeoLocation<String>> results = stringRedisTemplate.opsForGeo().search(
                key,
                GeoReference.fromCoordinate(x, y),
                new Distance(5000),
                RedisGeoCommands.GeoSearchCommandArgs.newGeoSearchArgs().includeDistance().limit(end)
        );
        if (results == null) {
            return Result.ok(Collections.emptyList());
        }
        List<GeoResult<RedisGeoCommands.GeoLocation<String>>> content = results.getContent();
        if (content.size() <= from) {
            return Result.ok(Collections.emptyList());
        }
        List<Long> ids = new ArrayList<>(content.size());
        Map<String, Distance> distanceMap = new HashMap<>(content.size());
        content.stream().skip(from).forEach(r -> {
            String shopIdStr = r.getContent().getName();
            ids.add(Long.valueOf(shopIdStr));
            distanceMap.put(shopIdStr, r.getDistance());
        });
        // 根据ids批量查询，并按 GEO 的距离顺序回填
        String join = StrUtil.join(",", ids);
        List<Shop> shops = query().in("id", ids).last("ORDER BY FIELD(id," + join + ")").list();
        for (Shop shop : shops) {
            shop.setDistance(distanceMap.get(shop.getId().toString()).getValue());
        }
        return Result.ok(shops);
    }

    @Override
    public Result queryShopByName(String name, Integer current) {
        int page = Math.max(1, current == null ? 1 : current);
        // 根据名称关键字分页查询（与 Agent 工具共用单一代码路径）
        Page<Shop> result = query()
                .like(StrUtil.isNotBlank(name), "name", escapeLike(name))
                .page(new Page<>(page, SystemConstants.MAX_PAGE_SIZE));
        return Result.ok(result.getRecords());
    }

    /**
     * 转义 LIKE 通配符，避免用户输入 "%" / "_" 时变成全表匹配
     */
    private static String escapeLike(String value) {
        if (value == null) {
            return null;
        }
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

}
