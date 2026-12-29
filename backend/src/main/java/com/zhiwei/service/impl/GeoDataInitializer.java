package com.zhiwei.service.impl;

import com.zhiwei.entity.Shop;
import com.zhiwei.service.IShopService;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 启动时按数据库店铺坐标重建 GEO 索引（2026-12-29）：
 * 之前 shop:geo:* 只有读取方没有写入方，docker compose down -v / Redis 清库后"附近"查询和 AI nearbyShops 都会为空。
 * GEOADD 按 member 幂等更新，每次启动重建一遍即可保证数据与 tb_shop 一致。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@Slf4j
@Component
public class GeoDataInitializer implements ApplicationRunner {

    @Resource
    private IShopService shopService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void run(ApplicationArguments args) {
        try {
            List<Shop> shops = shopService.list();
            int indexed = 0;
            for (Shop shop : shops) {
                if (shop.getId() == null || shop.getTypeId() == null || shop.getX() == null || shop.getY() == null) {
                    continue;
                }
                stringRedisTemplate.opsForGeo().add(RedisConstants.SHOP_GEO_KEY + shop.getTypeId(),
                        new Point(shop.getX(), shop.getY()), String.valueOf(shop.getId()));
                indexed++;
            }
            log.info("GEO 索引同步完成：{} 家店铺写入类型坐标集合", indexed);
        } catch (Exception e) {
            // 启动失败不阻塞应用；GEO 数据缺失只会导致附近查询为空
            log.error("GEO 索引同步失败", e);
        }
    }
}
