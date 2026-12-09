package com.zhiwei.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Voucher;
import com.zhiwei.entity.VoucherOrder;
import com.zhiwei.mapper.VoucherOrderMapper;
import com.zhiwei.service.ISeckillVoucherService;
import com.zhiwei.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.RedisIdWorker;
import com.zhiwei.utils.UserHolder;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

/**
 * <p>
 *  服务实现类
 * </p>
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
    private com.zhiwei.service.IVoucherService voucherService;

    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private RedissonClient redissonClient;
    //阻塞队列
    private BlockingQueue<VoucherOrder> orderTask = new ArrayBlockingQueue<>(1024*1024);

    //线程池
    private static final ExecutorService  SECKILL_ORDER_EXECUTOR = Executors.newSingleThreadExecutor();

    private static final String STREAM_KEY = "stream.orders";
    private static final String GROUP_NAME = "g1";
    private static final String CONSUMER_NAME = "c1";

    @PostConstruct
    private void init() {
        // 必须先建组再启动消费线程：组不存在时 XREADGROUP 抛 NOGROUP，
        // handlePendingList 内层 catch 不 break 会死循环刷错误
        createGroupIfAbsent();
        SECKILL_ORDER_EXECUTOR.submit(new VoucherOrderHandker());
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

    /*private class VoucherOrderHandker implements Runnable {

        @Override
        public void run() {
            while(true) {
                try {
                    // 1.获取队列中的队列中的订单信息
                    VoucherOrder voucherOrder = orderTask.take();
                    // 2.创建订单
                    handleVoucherOrder(voucherOrder);
                } catch (Exception e) {
                    log.error("处理订单异常:", e);
                }
            }
        }
    }

    //处理订单
    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        //获取锁

        boolean success = lock.tryLock();
        //判断是否获取锁成功
        if (!success) {
            //获取锁失败
            log.error("不允许重复下单");
            return;
        }
        //获取代理对象
        try {
            proxy.createVoucherOrder(voucherOrder);
        } catch (IllegalStateException e) {
            throw new RuntimeException(e);
        } finally {
            //释放锁
            lock.unlock();
        }
    }*/

    private class VoucherOrderHandker implements Runnable {

        String queueName = STREAM_KEY;
        @Override
        public void run() {
            while(true) {
                try {
                    // 1.获取消息队列里面的信息
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(GROUP_NAME, CONSUMER_NAME),
                            StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
                            StreamOffset.create(queueName, ReadOffset.lastConsumed())
                    );
                    // 2.如果为空 那么就continue
                    if(list == null || list.isEmpty()) {
                        continue;
                    }
                    // 3.如果获取成功，那么就执行业务
                    MapRecord<String, Object, Object> record = list.get(0);
                    Map<Object, Object> value = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
                    handleVoucherOrder(voucherOrder);
                    // 4.然后进行ACK判断，再次while执行没成功的业务
                    stringRedisTemplate.opsForStream().acknowledge(queueName, GROUP_NAME, record.getId());
                } catch (Exception e) {
                    log.error("处理订单异常:", e);
                    handlePendingList();
                }
            }
        }

        private void handlePendingList() {
            while(true) {
                try {
                    // 1.获取消息队列里面的信息
                    List<MapRecord<String, Object, Object>> list = stringRedisTemplate.opsForStream().read(
                            Consumer.from(GROUP_NAME, CONSUMER_NAME),
                            StreamReadOptions.empty().count(1),
                            StreamOffset.create(queueName, ReadOffset.from("0"))
                    );
                    // 2.如果为空 那么就continue
                    if(list == null || list.isEmpty()) {
                        break;
                    }
                    // 3.如果获取成功，那么就执行业务
                    MapRecord<String, Object, Object> record = list.get(0);
                    Map<Object, Object> value = record.getValue();
                    VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(value, new VoucherOrder(), true);
                    handleVoucherOrder(voucherOrder);
                    // 4.然后进行ACK判断，再次while执行没成功的业务
                    stringRedisTemplate.opsForStream().acknowledge(queueName, GROUP_NAME, record.getId());
                } catch (Exception e) {
                    log.error("处理订单异常:", e);
                }
            }
        }
    }

    //处理订单
    private void handleVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        //获取锁

        boolean success = lock.tryLock();
        //判断是否获取锁成功
        if (!success) {
            //获取锁失败
            log.error("不允许重复下单");
            return;
        }
        //自注入代理保证 @Transactional 生效（消费线程不能用 AopContext）
        try {
            self.createVoucherOrder(voucherOrder);
        } finally {
            //释放锁
            lock.unlock();
        }
    }


    //秒杀优惠卷


    /*public Result seckillVoucher(Long voucherId) {
        // 1.查询优惠卷
        SeckillVoucher voucher = iSeckillVoucherService.getById(voucherId);
        // 2.判断是否秒杀开始
        if (voucher.getBeginTime().isAfter(LocalDateTime.now())) {
            // 没开始
            return Result.fail("秒杀尚未开始");
        }
        // 3.判断秒杀是否结束
        if (voucher.getEndTime().isBefore(LocalDateTime.now())) {
            //已经结束
            return Result.fail("秒杀已经结束");
        }
        // 4.判断库存是否充足
        if(voucher.getStock() < 1) {
            return Result.fail("库存不足!");
        }
        Long userId = UserHolder.getUser().getId();
        //创建锁对象
//        SimpleRedisLock simpleRedisLock = new SimpleRedisLock(stringRedisTemplate, "order:" + userId);
        RLock lock = redissonClient.getLock("lock:order:" + userId);
        //获取锁
//        boolean isLock = simpleRedisLock.tryLock(5);
        boolean success = lock.tryLock();
        //判断是否获取锁成功
        if (!success) {
            //获取锁失败
            Result.fail("不可重复下单");
        }
        //获取代理对象
        try {
            IVoucherOrderService proxy = (IVoucherOrderService) AopContext.currentProxy();
            return proxy.createVoucherOrder(voucherId);
        } catch (IllegalStateException e) {
            throw new RuntimeException(e);
        } finally {
            //释放锁
//            simpleRedisLock.unlock();
            lock.unlock();
        }

    }*/


    private static final DefaultRedisScript<Long> SECKILL_SCRIPT;
    static {
        SECKILL_SCRIPT = new DefaultRedisScript<>();
        SECKILL_SCRIPT.setLocation(new ClassPathResource("seckill.lua"));
        SECKILL_SCRIPT.setResultType(Long.class);
    }
    // 自注入事务代理（@Lazy 破循环）：消费线程无 AopContext（ThreadLocal），取代共享 mutable proxy 字段
    @Resource
    @Lazy
    private IVoucherOrderService self;

    @Override
    public Result seckillVoucher(Long voucherId) {
        // servlet 线程取当前用户，委托显式 userId 重载
        return seckillVoucher(voucherId, UserHolder.getUser().getId());
    }

    @Override
    public Result seckillVoucher(Long voucherId, Long userId) {
        long orderId = redisIdWorker.nextId("order");
        // 1.执行lua脚本
        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString(), String.valueOf(orderId)
        );
        // 2.判单是否为0
        if(result != 0) {
            // 3.不为零 代表没有资格
            return Result.fail(result == 1 ? "库存不足" : "不能重复下单");
        }

        return Result.ok(orderId);

    }
    /*public Result seckillVoucher(Long voucherId) {
        Long userId = UserHolder.getUser().getId();
        // 1.执行lua脚本
        Long result = stringRedisTemplate.execute(
                SECKILL_SCRIPT,
                Collections.emptyList(),
                voucherId.toString(), userId.toString()
        );
        // 2.判单是否为0
        if(result != 0) {
            // 3.不为零 代表没有资格
            return Result.fail(result == 1 ? "库存不足" : "不能重复下单");
        }

        // 4.为零 有资格购买 把下单信息保留给阻塞队列
        long orderId = redisIdWorker.nextId("order");
        VoucherOrder voucherOrder = new VoucherOrder();
        voucherOrder.setVoucherId(voucherId);
        voucherOrder.setId(orderId);
        voucherOrder.setUserId(userId);
        orderTask.add(voucherOrder);
        // 5.返回订单id

        //获取代理对象
        proxy = (IVoucherOrderService) AopContext.currentProxy();
        return Result.ok(orderId);

    }*/

    //创建订单
    @Transactional
    public void createVoucherOrder(VoucherOrder voucherOrder) {
        Long userId = voucherOrder.getUserId();

        long count = query().eq("user_id", userId).eq("voucher_id", voucherOrder.getVoucherId()).count();
        if(count > 0) {
            // 用户已经购买
            log.error("用户已经买过");
            return;
        }
        // 5.扣除库存
        boolean success = iSeckillVoucherService.update()
                .setSql("stock = stock - 1")
                .eq("voucher_id", voucherOrder.getVoucherId())
                .gt("stock", 0) // where id = ? and stock > 1
                .update();
        if(!success) {
            log.error("库存不足");
            return;
        }

        //存进数据库
        this.save(voucherOrder);

        // Phase 5：店铺按日订单统计埋点（Redis hash，管理端 /admin/stats 读取）
        Voucher voucher = voucherService.getById(voucherOrder.getVoucherId());
        if (voucher != null && voucher.getShopId() != null) {
            String day = LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd"));
            stringRedisTemplate.opsForHash().increment(
                    RedisConstants.ADMIN_ORDER_STATS_KEY + voucher.getShopId(), day, 1);
        }
    }
}
