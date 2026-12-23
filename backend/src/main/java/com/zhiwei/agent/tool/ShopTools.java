package com.zhiwei.agent.tool;

import com.zhiwei.agent.dto.ShopBrief;
import com.zhiwei.agent.dto.ShopCard;
import com.zhiwei.agent.dto.UiSink;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Shop;
import com.zhiwei.service.IShopService;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 店铺工具：包装现有 IShopService（缓存/GEO 路径零改动）。
 * 只读工具不触碰 UserHolder，可安全运行在 Reactor 线程。
 * 命中店铺同时写入 ToolContext 中的 UiSink，供 Controller 发 SSE ui 事件渲染店铺卡片。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Component
public class ShopTools {

    private static final String TYPE_LEGEND =
            "typeId 图例：1美食 2KTV 3丽人美发 4健身运动 5按摩足疗 6美容SPA 7亲子游乐 8酒吧 9轰趴馆 10美睫美甲";

    @Resource
    private IShopService shopService;

    @Tool(description = "根据店铺ID查询店铺详情：名称、商圈、地址、人均价格（元）、评分（5分制）、销量、评论数、营业时间")
    public ShopBrief getShopById(@ToolParam(description = "店铺ID") Long id, ToolContext toolContext) {
        Result result = shopService.queryById(id);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof Shop shop)) {
            return null;
        }
        recordShop(toolContext, shop);
        return ShopBrief.from(shop);
    }

    @Tool(description = "按名称关键字模糊搜索店铺，返回店铺列表（含ID、名称、商圈、人均价格、评分）")
    public List<ShopBrief> searchShopsByName(@ToolParam(description = "店铺名称关键字") String name,
                                             ToolContext toolContext) {
        return toBriefs(shopService.queryShopByName(name, 1), toolContext);
    }

    @Tool(description = "按类型分页查询店铺列表。" + TYPE_LEGEND)
    public List<ShopBrief> listShopsByType(
            @ToolParam(description = "店铺类型ID（图例见工具描述）") Integer typeId,
            @ToolParam(description = "页码，从1开始") Integer current,
            ToolContext toolContext) {
        return toBriefs(shopService.queryShopByType(typeId, current == null ? 1 : current, null, null), toolContext);
    }

    @Tool(description = "按坐标搜索附近5公里内指定类型的店铺，按距离由近到远排序，distance 单位为米。" + TYPE_LEGEND)
    public List<ShopBrief> nearbyShops(
            @ToolParam(description = "店铺类型ID（图例见工具描述）") Integer typeId,
            @ToolParam(description = "经度 x，例如 120.149993") Double x,
            @ToolParam(description = "纬度 y，例如 30.334229") Double y,
            @ToolParam(description = "页码，从1开始") Integer current,
            ToolContext toolContext) {
        return toBriefs(shopService.queryShopByType(typeId, current == null ? 1 : current, x, y), toolContext);
    }

    @SuppressWarnings("unchecked")
    private List<ShopBrief> toBriefs(Result result, ToolContext toolContext) {
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof List<?> list)) {
            return List.of();
        }
        List<Shop> shops = (List<Shop>) list;
        shops.forEach(shop -> recordShop(toolContext, shop));
        return shops.stream().map(ShopBrief::from).toList();
    }

    private void recordShop(ToolContext toolContext, Shop shop) {
        UiSink sink = uiSink(toolContext);
        if (sink != null && shop != null) {
            sink.addShop(ShopCard.from(shop));
        }
    }

    private UiSink uiSink(ToolContext toolContext) {
        if (toolContext != null && toolContext.getContext().get("uiSink") instanceof UiSink sink) {
            return sink;
        }
        return null;
    }
}
