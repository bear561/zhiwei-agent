package com.zhiwei.agent.tool;

import com.zhiwei.agent.dto.VoucherBrief;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Voucher;
import com.zhiwei.service.IVoucherService;
import jakarta.annotation.Resource;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 优惠券工具：包装现有 IVoucherService（XML 联查库存/时间窗），金额分→元。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Component
public class VoucherTools {

    @Resource
    private IVoucherService voucherService;

    @Tool(description = "查询指定店铺的优惠券列表：标题、副标题、使用规则、售价与抵扣金额（单位元）、库存、生效/失效时间")
    public List<VoucherBrief> listShopVouchers(@ToolParam(description = "店铺ID") Long shopId) {
        Result result = voucherService.queryVoucherOfShop(shopId);
        if (!Boolean.TRUE.equals(result.getSuccess()) || !(result.getData() instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(v -> VoucherBrief.from((Voucher) v)).toList();
    }
}