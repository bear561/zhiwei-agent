package com.zhiwei.agent.dto;

import com.zhiwei.entity.Shop;

/**
 * 店铺工具视图（干净 DTO，不带 Result 包装）：评分已换算 5 分制，距离单位米
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public record ShopBrief(Long id, String name, String area, String address, Long avgPrice,
                        Double score, Integer sold, Integer comments, String openHours, Double distance) {

    public static ShopBrief from(Shop shop) {
        return new ShopBrief(shop.getId(), shop.getName(), shop.getArea(), shop.getAddress(),
                shop.getAvgPrice(), shop.getScore() == null ? null : shop.getScore() / 10.0,
                shop.getSold(), shop.getComments(), shop.getOpenHours(), shop.getDistance());
    }
}