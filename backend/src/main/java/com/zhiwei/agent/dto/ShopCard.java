package com.zhiwei.agent.dto;

import com.zhiwei.entity.Shop;

/**
 * 对话内店铺卡片（SSE ui 事件的店铺结构）：只保留前端卡片所需字段。
 * image 取店铺首图原始路径（种子数据为完整 URL 或 /imgs 路径，前端直接使用）。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public record ShopCard(Long id, String name, String area, String address, Long avgPrice,
                       Double score, Double distance, String image) {

    public static ShopCard from(Shop shop) {
        String firstImage = null;
        if (shop.getImages() != null && !shop.getImages().isBlank()) {
            firstImage = shop.getImages().split(",")[0].trim();
        }
        return new ShopCard(shop.getId(), shop.getName(), shop.getArea(), shop.getAddress(),
                shop.getAvgPrice(), shop.getScore() == null ? null : shop.getScore() / 10.0,
                shop.getDistance(), firstImage);
    }
}
