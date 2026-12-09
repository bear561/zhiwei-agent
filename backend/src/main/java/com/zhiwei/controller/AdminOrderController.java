package com.zhiwei.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.MerchantHolder;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 管理端本店订单与统计（Phase 5）：
 * 订单按本店券 id 过滤；按日统计读 Redis hash（下单消费线程埋点）。
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@RestController
@RequestMapping("/admin")
public class AdminOrderController {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    @Resource
    private IVoucherOrderService voucherOrderService;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @GetMapping("/orders")
    public Result orders(@RequestParam(value = "current", defaultValue = "1") Integer current,
                         @RequestParam(value = "status", required = false) Integer status) {
        List<Long> voucherIds = myVoucherIds();
        if (voucherIds.isEmpty()) {
            return Result.ok(List.of(), 0L);
        }
        Page<VoucherOrder> page = voucherOrderService.query()
                .in("voucher_id", voucherIds)
                .eq(status != null, "status", status)
                .orderByDesc("create_time")
                .page(new Page<>(current, 10));
        return Result.ok(page.getRecords(), page.getTotal());
    }

    @GetMapping("/stats")
    public Result stats() {
        Merchant merchant = MerchantHolder.getMerchant();
        List<Long> voucherIds = myVoucherIds();
        long total = voucherIds.isEmpty() ? 0
                : voucherOrderService.query().in("voucher_id", voucherIds).count();
        Map<Object, Object> daily = stringRedisTemplate.opsForHash()
                .entries(RedisConstants.ADMIN_ORDER_STATS_KEY + merchant.getShopId());
        LocalDate today = LocalDate.now();
        List<Map<String, Object>> last7 = new ArrayList<>(7);
        long todayCount = 0;
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            String field = day.format(DAY);
            Object v = daily.get(field);
            long count = v == null ? 0 : Long.parseLong(v.toString());
            if (i == 0) {
                todayCount = count;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("date", day.toString());
            item.put("count", count);
            last7.add(item);
        }
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalOrders", total);
        stats.put("todayOrders", todayCount);
        stats.put("last7Days", last7);
        return Result.ok(stats);
    }

    private List<Long> myVoucherIds() {
        Merchant merchant = MerchantHolder.getMerchant();
        return voucherService.query().eq("shop_id", merchant.getShopId()).list()
                .stream().map(Voucher::getId).toList();
    }
}