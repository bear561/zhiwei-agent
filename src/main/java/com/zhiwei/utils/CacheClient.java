package com.zhiwei.utils;


import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.zhiwei.entity.Shop;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

@Slf4j
@Component
public class CacheClient {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    //过期时间
    public void set(String key, Object value, Long time, TimeUnit unit) {
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(value), time, unit);
    }

    //逻辑过期时间
    public void setWithLogicalExpire(String key, Object value, Long time, TimeUnit unit) {
        //使用包装类
        RedisData redisData = new RedisData();
        redisData.setData(value);
        redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
        //存入redis
        stringRedisTemplate.opsForValue().set(key, JSONUtil.toJsonStr(redisData));
    }

    //缓存穿透
    public <T, ID>  T getPassThrogh(String keyPerfix, ID id, Class<T> type, Function<ID, T> dbFallBack, Long time, TimeUnit unit) {
        String key = keyPerfix + id;
        //查redis
        String jsonObj = stringRedisTemplate.opsForValue().get(key);

        if(StrUtil.isNotBlank(jsonObj)) {
            return JSONUtil.toBean(jsonObj, type);
        }
        //判断是否为空值
        if(jsonObj != null) {
            return null;
        }

        //不存在，去数据库查
        T t = dbFallBack.apply(id);

        if(t == null) {
            this.set(key, "", time, unit);
            return null;
        }
        //存在，返回redis
        this.set(key, t, time, unit);

        return t;
    }

    //加锁
    private boolean tryLock(String key) {
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);
    }
    //释放锁
    private void unlock(String key) {
        stringRedisTemplate.delete(key);
    }

    //逻辑过期时间解决逻辑击穿
    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);


    //基于逻辑过期时间的查询
    public <T, ID> T getWithLogicExpire(String keyPerfix,  ID id, Class<T> type, Long time, TimeUnit unit, Function<ID, T> dbFallBack) {
        String key = keyPerfix + id;
        // 1.查询redis缓存
        String shopJson = stringRedisTemplate.opsForValue().get(key);
        // 2.不存在 直接返回
        if(StrUtil.isBlank(shopJson)) {
            return null;
        }
        // 3.存在，没过期， 直接返回
        RedisData redisData = JSONUtil.toBean(shopJson, RedisData.class);

        T t = JSONUtil.toBean((JSONObject)redisData.getData(), type);
        LocalDateTime expireTime = redisData.getExpireTime();

        if(expireTime.isAfter(LocalDateTime.now())) {
            return t;
        }

        String lockKey = RedisConstants.LOCK_SHOP_KEY + id;
        // 4.过期, 请求锁，请求成功，修改redis，返回数据
        if (tryLock(lockKey)) {
            CACHE_REBUILD_EXECUTOR.submit(() -> {
                try {
                    //写入数据库
                    T t2 = dbFallBack.apply(id);
                    //写入缓存
                    this.setWithLogicalExpire(key, t2, time, unit);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    //释放锁
                    unlock(lockKey);
                }
            });
        }

        // 5.请求失败，直接返回旧数据

        // 6.不管请求成功还是失败，最后都返回shop
        return t;
    }


}
