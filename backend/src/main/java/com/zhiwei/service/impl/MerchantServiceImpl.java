package com.zhiwei.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.mapper.MerchantMapper;
import com.zhiwei.service.IMerchantService;
import com.zhiwei.utils.PasswordEncoder;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 商家登录（Phase 5）：密码校验（课程 PasswordEncoder salt@md5），
 * 登录态独立命名空间 login:merchant:<token>，与 C 端 login:token 隔离。
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@Service
public class MerchantServiceImpl extends ServiceImpl<MerchantMapper, Merchant> implements IMerchantService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Result login(String phone, String password) {
        if (StrUtil.isBlank(phone) || StrUtil.isBlank(password)) {
            return Result.fail("手机号和密码不能为空");
        }
        Merchant merchant = lambdaQuery().eq(Merchant::getPhone, phone).one();
        if (merchant == null || !PasswordEncoder.matches(merchant.getPassword(), password)) {
            return Result.fail("手机号或密码错误");
        }
        String token = UUID.randomUUID().toString(true);
        Map<String, Object> map = BeanUtil.beanToMap(merchant, new HashMap<>(),
                CopyOptions.create().setIgnoreNullValue(true)
                        .setFieldValueEditor((name, value) -> value.toString()));
        // 密码不落登录态
        map.remove("password");
        stringRedisTemplate.opsForHash().putAll(RedisConstants.LOGIN_MERCHANT_KEY + token, map);
        stringRedisTemplate.expire(RedisConstants.LOGIN_MERCHANT_KEY + token,
                RedisConstants.LOGIN_MERCHANT_TTL, TimeUnit.MINUTES);
        return Result.ok(token);
    }

    @Override
    public Result logout(String token) {
        if (StrUtil.isNotBlank(token)) {
            stringRedisTemplate.delete(RedisConstants.LOGIN_MERCHANT_KEY + token);
        }
        return Result.ok();
    }
}