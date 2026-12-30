package com.zhiwei.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.dto.OrderView;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.mapper.VoucherOrderMapper;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.zhiwei.service.IVoucherService;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.RedisIdWorker;
import com.zhiwei.utils.SystemConstants;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 秒杀订单服务：
 * <ol>
 *   <li>请求线程：{@link #seckillVoucher(Long, Long)} 执行 Lua 原子判库存/一人一单并 XADD 到 stream.orders，立即返回 orderId；</li>
 *   <li>消费线程：单线程 XREADGROUP 消费 → Redisson 用户级锁 → {@link #createVoucherOrder}（事务内一人一单复查 + CAS 扣库存 + 落库）→ ACK；</li>
 *   <li>异常消息留在 PEL，由 {@code handlePendingList} 重读。</li>
 * </ol>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Slf4j
@Service
public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

    @Resource
    private ISeckillVoucherService iSeckillVoucherService;

    @Resource
    private IVoucherService voucherService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;

    /** 下单后多少分钟未支付自动取消 */
    @Value("${zhiwei.order.pay-timeout-minutes:10}")
    private long payTimeoutMinutes;

    /**
     * 单线程消费：同一用户的消息串行处理，配合用户级锁保证一人一单。
     * 必须是实例级 executor（不能 static）：同一 JVM 里多个 Spring 上下文（测试/热重启）若共用静态单线程，
     * 第一个上下文的死循环消费者会永久占住线程，后续上下文的消费者永远排不上（CI 全套测试曾因此卡住毒消息用例）。
     */
    private final ExecutorService seckillOrderExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "voucher-order-consumer");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean running = true;

    private static final String STREAM_KEY = RedisConstants.ORDER_STREAM_KEY;
    private static final String GROUP_NAME = "g1";
    private static final String CONSUMER_NAME = "c1";
    /** 单条消息最多投递次数：超过即视为毒消息转入死信流 */
    private static final int MAX_DELIVERIES = 5;
    /** PEL 重试间隔：给数据库/网络抖动留恢复时间，也避免瞬间耗尽投递次数 */
    private static final long PEL_RETRY_BACKOFF_MS = 2_000;

    // 自注入事务代理（@Lazy 破循环）：消费线程没有 AopContext（ThreadLocal），用 self 调用保证 @Transactional 生效
    @Resource
    @Lazy
    private IVoucherOrderService self;

    @PostConstruct
    private void init() {
        // 必须先建组再启动消费线程：组不存在时 XREADGROUP 抛 NOGROUP，
        // handlePendingList 内层 catch 不 break 会死循环刷错误
        createGroupIfAbsent();
        seckillOrderExecutor.submit(new VoucherOrderHandler());
    }

    /**
     * 应用上下文关闭时中断消费线程，避免测试/重启用例留下僵尸消费者
     */
    @PreDestroy
    public void shutdown() {
        running = false;
        seckillOrderExecutor.shutdownNow();
    }

    private void createGroupIfAbsent() {
        try {
            // 三参 createGroup 底层固定 mkStream=true：stream 不存在则一并创建
            stringRedisTemplate.opsForStream().createGroup(STREAM_KEY, ReadOffset.latest(), GROUP_NAME);
            log.info("已创建消费组 {}:{}", STREAM_KEY, GROUP_NAME);
        } catch (Exception e) {
            String msg = NestedExceptionUtils.getMostSpecificCause(e).getMessage();
            if (msg != null && msg.contains("BUSYGROUP")) {
                log.info("消费组 {}:{} 已存在，跳过创建", STREAM_KEY, GROUP_NAME);
            } else {
                // Redis 连不上等真实故障必须暴露，阻止带病启动
                throw e;
            }
        }
    }

    /**
     * Stream 消费者：阻塞读新消息并 ACK；处理失败的消息留在 PEL，空闲时用 XCLAIM 重新认领重试
     *（每次认领投递计数 +1，超过上限转入死信流，见 {@link #evictPoisonMessages()}）。
     */
    private class VoucherOrderHandler implements Runnable {

        @Override
        public void run() {
            while (running) {
                try {
                    // 1.读取一条新消息（最多阻塞 2 秒）
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(GROUP_NAME, CONSUMER_NAME),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            StreamOffset.create(STREAM_KEY, ReadOffset.lastConsumed())
                    );
                    if (list == null || list.isEmpty()) {
                        // 2.空闲：重试 PEL 中未 ACK 的消息
                        retryPending();
                        continue;
                    }
                    // 3.处理并 ACK
                    MapRecord<String, Object, Object> record = list.get(0);
                    handleVoucherOrder(toOrder(record));
                    stringRedisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, record.getId());
                } catch (Exception e) {
                    if (!running) {
                        break;
                    }
                    log.error("处理订单异常:", e);
                    retryPending();
                }
            }
        }

        /**
         * 重试 PEL：先把投递次数超限的毒消息转存死信并 ACK，再用 XCLAIM 认领空闲超过重试间隔的消息重新处理。
         * 只认领空闲超过 {@link #PEL_RETRY_BACKOFF_MS} 的消息：刚失败的消息等一等再重试（给数据库/网络恢复时间），
         * 多实例下也不会抢走其他消费者正在处理的消息。
         */
        private void retryPending() {
            try {
                evictPoisonMessages();
                PendingMessages pending = stringRedisTemplate.opsForStream()
                        .pending(STREAM_KEY, GROUP_NAME, Range.unbounded(), 100);
                if (pending == null || pending.isEmpty()) {
                    return;
                }
                RecordId[] ids = pending.stream().map(PendingMessage::getId).toArray(RecordId[]::new);
                List<MapRecord<String, Object, Object>> claimed = stringRedisTemplate.opsForStream().claim(
                        STREAM_KEY, GROUP_NAME, CONSUMER_NAME, Duration.ofMillis(PEL_RETRY_BACKOFF_MS), ids);
                if (claimed == null) {
                    return;
                }
                for (MapRecord<String, Object, Object> record : claimed) {
                    try {
                        handleVoucherOrder(toOrder(record));
                        stringRedisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, record.getId());
                    } catch (Exception e) {
                        log.error("处理待确认订单异常:", e);
                    }
                }
            } catch (Exception e) {
                log.error("重试待确认订单失败:", e);
            }
        }

        /**
         * 毒消息处理：投递次数超过 {@link #MAX_DELIVERIES} 的消息复制到 stream.orders.dead（附失败原因）并 ACK，
         * 不再无限重试刷日志；消息本身已被删除（XDEL）则直接 ACK。
         */
        private void evictPoisonMessages() {
            PendingMessages pending = stringRedisTemplate.opsForStream()
                    .pending(STREAM_KEY, GROUP_NAME, Range.unbounded(), 1000);
            if (pending == null || pending.isEmpty()) {
                return;
            }
            for (PendingMessage message : pending) {
                if (message.getTotalDeliveryCount() < MAX_DELIVERIES) {
                    continue;
                }
                String id = message.getIdAsString();
                List<MapRecord<String, Object, Object>> records = stringRedisTemplate.opsForStream()
                        .range(STREAM_KEY, Range.closed(id, id));
                if (records == null || records.isEmpty()) {
                    stringRedisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, message.getId());
                    continue;
                }
                MapRecord<String, Object, Object> record = records.get(0);
                Map<Object, Object> dead = new LinkedHashMap<>(record.getValue());
                dead.put("deadReason", "exceeded " + MAX_DELIVERIES + " deliveries");
                dead.put("deadAt", LocalDateTime.now().toString());
                stringRedisTemplate.opsForStream().add(RedisConstants.ORDER_DEAD_STREAM_KEY, dead);
                // 死信保留 7 天供排查，避免无限增长
                stringRedisTemplate.expire(RedisConstants.ORDER_DEAD_STREAM_KEY, Duration.ofDays(7));
                stringRedisTemplate.opsForStream().acknowledge(STREAM_KEY, GROUP_NAME, record.getId());
                log.error("订单消息处理失败超过 {} 次已转入死信 {}: 消息 id {}，内容 {}", MAX_DELIVERIES,
                        RedisConstants.ORDER_DEAD_STREAM_KEY, id, dead);
            }
        }

        private VoucherOrder toOrder(MapRecord<String, Object, Object> record) {
            return BeanUtil.fillBeanWithMap(record.getValue(), new VoucherOrder(), true);
        }
    }

    // 消费侧落库前先拿用户级锁：同一用户的多个消息串行，一人一单复查不产生竞态
    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        RLock lock = redissonClient.getLock(RedisConstants.LOCK_ORDER_KEY + userId);
        boolean success = lock.tryLock();
        if (!success) {
            log.error("不允许重复下单");
            return;
        }
        try {
            self.createVoucherOrder(voucherOrder);
        } finally {
            lock.unlock();
        }
    }

    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;

    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
    }

    @Override
    public Result seckillVoucher(Long voucherId) {
        // servlet 线程取当前用户，委托显式 userId 重载
        return seckillVoucher(voucherId, UserHolder.getUser().getId());
    }

    @Override
    public Result seckillVoucher(Long voucherId, Long userId) {
        long orderId = redisIdWorker.nextId("order");
        // 1.执行 Lua：原子判时间窗 + 库存 + 一人一单 + 预扣 + 投递 stream.orders
        Long result = executeSeckill(voucherId, userId, orderId);
        // 2.时间窗 / 库存键缺失（Redis 重启或清库）：按数据库自愈一次后重试
        if (result != null && (result == 5 || result == 6)) {
            if (!voucherService.healSeckillKeys(voucherId)) {
                return Result.fail("活动不存在");
            }
            result = executeSeckill(voucherId, userId, orderId);
        }
        // 3.不为 0 代表没有资格
        if (result == null || result != 0) {
            int code = result == null ? -1 : result.intValue();
            String reason = switch (code) {
                case 1 -> "库存不足";
                case 2 -> "不能重复下单";
                case 3 -> "秒杀尚未开始";
                case 4 -> "秒杀已结束";
                case 5, 6 -> "活动暂不可用，请稍后再试";
                default -> "系统繁忙，请稍后再试";
            };
            return Result.fail(reason);
        }
        // 4.订单已投递异步队列，先返回订单 id（落库由消费线程完成）
        return Result.ok(orderId);
    }

    private Long executeSeckill(Long voucherId, Long userId, long orderId) {
        return stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString(), String.valueOf(orderId),
                String.valueOf(System.currentTimeMillis()));
    }

    /**
     * 真正落库（事务）：一人一单复查 + stock > 0 的 CAS 扣减 + 保存订单 + 按日统计埋点。
     * 复查失败只记录日志，不抛异常——Lua 已经保证资格，这里是 DB 层的最后一道防线。
     */
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();

        long count = query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count();
        if (count > 0) {
            log.error("用户已经买过");
            return;
        }
        boolean success = iSeckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherOrder.getVoucherId())
                .gt("stock", 0)
                .update();
        if (!success) {
            log.error("库存不足");
            return;
        }

        try {
            this.save(voucherOrder);
        } catch (DuplicateKeyException e) {
            // 数据库唯一索引兜底（uk_user_voucher_active）：Redis 资格判断之后仍有并发写入或 Redis 数据丢失时在此拦截
            log.error("用户已购，唯一索引拦截重复订单: userId={}, voucherId={}", userId, voucherOrder.getVoucherId());
            return;
        }

        // Phase 5：店铺按日订单统计埋点（Redis hash，管理端 /admin/stats 读取）
        Voucher voucher = voucherService.getById(voucherOrder.getVoucherId());
        if (voucher != null && voucher.getShopId() != null) {
            String day = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            stringRedisTemplate.opsForHash().increment(
                    RedisConstants.ADMIN_ORDER_STATS_KEY + voucher.getShopId(), day, 1);
        }

        // 超时关单：以支付截止时间为 score 投递到 ZSET 延迟队列，定时任务到期扫描取消
        long deadline = System.currentTimeMillis() + TimeUnit.MINUTES.toMillis(payTimeoutMinutes);
        stringRedisTemplate.opsForZSet().add(RedisConstants.ORDER_DELAY_KEY, String.valueOf(voucherOrder.getId()), deadline);
    }

    @Override
    public Result queryMyOrders(Integer status) {
        return Result.ok(queryMyOrders(UserHolder.getUser().getId(), status));
    }

    @Override
    public List<OrderView> queryMyOrders(Long userId, Integer status) {
        List<VoucherOrder> orders = query()
                .eq("user_id", userId)
                .eq(status != null, "status", status)
                .orderByDesc("create_time")
                .list();
        if (orders.isEmpty()) {
            return List.of();
        }
        List<Long> voucherIds = orders.stream().map(VoucherOrder::getVoucherId).distinct().toList();
        Map<Long, Voucher> vouchers = new HashMap<>();
        for (Voucher v : voucherService.listByIds(voucherIds)) {
            vouchers.put(v.getId(), v);
        }
        return orders.stream().map(order -> {
            Voucher voucher = vouchers.get(order.getVoucherId());
            return new OrderView(
                    order.getId(),
                    order.getVoucherId(),
                    voucher == null ? null : voucher.getTitle(),
                    voucher == null ? null : voucher.getPayValue(),
                    voucher == null ? null : voucher.getActualValue(),
                    order.getStatus(),
                    order.getCreateTime(),
                    order.getPayTime(),
                    order.getCreateTime() == null ? null : order.getCreateTime().plusMinutes(payTimeoutMinutes));
        }).toList();
    }

    @Override
    public Result payOrder(Long orderId) {
        return payOrder(orderId, UserHolder.getUser().getId());
    }

    @Override
    public Result payOrder(Long orderId, Long userId) {
        VoucherOrder order = getById(orderId);
        // 归属校验：只能支付本人订单
        if (order == null || !order.getUserId().equals(userId)) {
            return Result.fail("订单不存在或无权操作");
        }
        if (order.getStatus() == null || order.getStatus() != SystemConstants.ORDER_UNPAID) {
            return Result.fail("订单当前状态不可支付");
        }
        // 演示环境直接标记已支付（余额支付）；带状态条件的 CAS 更新防止与超时关单并发
        boolean paid = update()
                .set("status", SystemConstants.ORDER_PAID)
                .set("pay_time", LocalDateTime.now())
                .set("pay_type", 1)
                .eq("id", orderId)
                .eq("status", SystemConstants.ORDER_UNPAID)
                .update();
        if (!paid) {
            return Result.fail("订单已取消或已支付");
        }
        stringRedisTemplate.opsForZSet().remove(RedisConstants.ORDER_DELAY_KEY, String.valueOf(orderId));
        return Result.ok();
    }

    @Override
    public int cancelExpiredOrders() {
        RLock lock = redissonClient.getLock(RedisConstants.LOCK_ORDER_TIMEOUT_KEY);
        if (!lock.tryLock()) {
            // 其他实例正在扫描，本轮跳过
            return 0;
        }
        try {
            long now = System.currentTimeMillis();
            Set<String> due = stringRedisTemplate.opsForZSet().rangeByScore(RedisConstants.ORDER_DELAY_KEY, 0, now);
            if (due == null || due.isEmpty()) {
                return 0;
            }
            int cancelled = 0;
            for (String member : due) {
                Long orderId;
                try {
                    orderId = Long.valueOf(member);
                } catch (NumberFormatException e) {
                    stringRedisTemplate.opsForZSet().remove(RedisConstants.ORDER_DELAY_KEY, member);
                    continue;
                }
                // 原子认领：ZREM 成功的实例才有权处理，多实例不会重复取消
                Long removed = stringRedisTemplate.opsForZSet().remove(RedisConstants.ORDER_DELAY_KEY, member);
                if (removed == null || removed == 0) {
                    continue;
                }
                try {
                    if (self.cancelIfUnpaid(orderId)) {
                        cancelled++;
                    }
                } catch (Exception e) {
                    log.error("超时关单失败, orderId={}", orderId, e);
                    // 5 秒后重试
                    stringRedisTemplate.opsForZSet().add(RedisConstants.ORDER_DELAY_KEY, member, now + 5_000);
                }
            }
            return cancelled;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 未支付订单取消并回补库存（DB + Redis 预扣 + 一人一单集合，让用户可以再次抢购）。
     * 状态条件更新保证与支付操作互斥；非未支付状态直接返回 false。
     */
    @Transactional
    public boolean cancelIfUnpaid(Long orderId) {
        VoucherOrder order = getById(orderId);
        if (order == null) {
            return false;
        }
        boolean cancelled = update()
                .set("status", SystemConstants.ORDER_CANCELLED)
                .eq("id", orderId)
                .eq("status", SystemConstants.ORDER_UNPAID)
                .update();
        if (!cancelled) {
            return false;
        }
        iSeckillVoucherService.update()
                .setSql("stock = stock + 1")
                .eq("voucher_id", order.getVoucherId())
                .update();
        stringRedisTemplate.opsForValue().increment(RedisConstants.SECKILL_STOCK_KEY + order.getVoucherId());
        stringRedisTemplate.opsForSet().remove(RedisConstants.SECKILL_ORDER_KEY + order.getVoucherId(),
                String.valueOf(order.getUserId()));
        log.info("订单超时未支付已取消, orderId={}, userId={}, voucherId={}", orderId, order.getUserId(), order.getVoucherId());
        return true;
    }
}
