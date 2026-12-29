package com.zhiwei.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zhiwei.dto.LoginFormDTO;
import com.zhiwei.dto.Result;
import com.zhiwei.dto.UserDTO;
import com.zhiwei.entity.User;
import com.zhiwei.mapper.UserMapper;
import com.zhiwei.service.IUserService;
import com.zhiwei.utils.RedisConstants;
import com.zhiwei.utils.SlidingWindowRateLimiter;
import com.zhiwei.utils.RegexUtils;
import com.zhiwei.utils.UserHolder;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import jakarta.annotation.Resource;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 用户服务：短信验证码登录（Redis 存码 + token 登录态）、登出、Bitmap 签到与连续签到统计。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private SlidingWindowRateLimiter rateLimiter;

    /** 发码频率：同一手机号每分钟 1 条 */
    private static final int CODE_LIMIT_PER_MINUTE = 1;
    /** 登录失败锁定：2 分钟内错 5 次即拒绝继续尝试 */
    private static final int LOGIN_FAIL_LIMIT = 5;
    private static final int LOGIN_FAIL_WINDOW_SECONDS = 120;

    // 发送短信验证码（演示环境不接短信网关，验证码写 Redis，2 分钟有效）
    @Override
    public Result sendCode(String phone, HttpSession session) {
        // 1.校验手机号
        if (RegexUtils.isPhoneInvalid(phone)) {
            return Result.fail("手机号格式错误");
        }
        // 2.发码限流：防刷短信/刷 Redis
        if (!rateLimiter.tryAcquire(RedisConstants.LOGIN_CODE_LIMIT_KEY + phone, CODE_LIMIT_PER_MINUTE, 60)) {
            return Result.fail("发送太频繁，请稍后再试");
        }
        // 3.生成验证码并保存到 redis
        String code = RandomUtil.randomNumbers(6);
        stringRedisTemplate.opsForValue().set(RedisConstants.LOGIN_CODE_KEY + phone, code, RedisConstants.LOGIN_CODE_TTL, TimeUnit.MINUTES);
        // 4.发送短信（演示环境不真正发送；验证码不落日志）
        return Result.ok();
    }

    // 手机号 + 验证码登录，成功返回 token
    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        //  1.验证手机号
        if (RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            return Result.fail("手机号格式错误");
        }
        //  2.失败次数过多直接拒绝（防 6 位验证码被暴力枚举）
        String failKey = RedisConstants.LOGIN_FAIL_KEY + loginForm.getPhone();
        if (rateLimiter.count(failKey, LOGIN_FAIL_WINDOW_SECONDS) >= LOGIN_FAIL_LIMIT) {
            return Result.fail("尝试次数过多，请稍后再试");
        }
        //  3.校验 redis 中的验证码（校验成功才消费，失败不消耗，避免误伤真实用户）
        String code = stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY + loginForm.getPhone());
        if (code == null || !code.equals(loginForm.getCode())) {
            rateLimiter.record(failKey, LOGIN_FAIL_WINDOW_SECONDS);
            return Result.fail("验证码错误");
        }
        stringRedisTemplate.delete(RedisConstants.LOGIN_CODE_KEY + loginForm.getPhone());
        rateLimiter.reset(failKey);

        //  3.查询用户，不存在则注册
        User user = lambdaQuery().eq(User::getPhone, loginForm.getPhone()).one();
        if (user == null) {
            user = saveWithPhone(loginForm.getPhone());
        }

        //  4.生成 token，以 Hash 形式把用户信息存入 redis（login:token:<token>）
        String token = UUID.randomUUID().toString(true);
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));
        if (userMap.isEmpty()) {
            return Result.fail("登录失败");
        }
        stringRedisTemplate.opsForHash().putAll(RedisConstants.LOGIN_USER_KEY + token, userMap);
        stringRedisTemplate.expire(RedisConstants.LOGIN_USER_KEY + token, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return Result.ok(token);
    }

    @Override
    public Result logout(String token) {
        if (StrUtil.isBlank(token)) {
            // 幂等：无 token 直接成功（实际到不了这里——拦截器已先 401）
            return Result.ok();
        }
        stringRedisTemplate.delete(RedisConstants.LOGIN_USER_KEY + token);
        return Result.ok();
    }

    @Override
    public Result sign() {
        // 获取当前登录的用户（servlet 线程），委托显式 userId 重载
        return sign(UserHolder.getUser().getId());
    }

    @Override
    public Result sign(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        String key = RedisConstants.USER_SIGN_KEY + userId + now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        // 本月第几天 → bit offset（从 0 开始）
        stringRedisTemplate.opsForValue().setBit(key, now.getDayOfMonth() - 1, true);
        return Result.ok();
    }

    @Override
    public Result getSignCount() {
        // servlet 线程取当前用户，委托显式 userId 重载
        return getSignCount(UserHolder.getUser().getId());
    }

    @Override
    public Result getSignCount(Long userId) {
        LocalDateTime now = LocalDateTime.now();
        String key = RedisConstants.USER_SIGN_KEY + userId + now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        // 取本月从第 1 天到今天的所有位，低位在右
        List<Long> result = stringRedisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create()
                        .get(BitFieldSubCommands.BitFieldType.unsigned(now.getDayOfMonth()))
                        .valueAt(0)
        );
        if (result == null || result.isEmpty()) {
            return Result.ok(0);
        }
        // 从今天往前数连续为 1 的位数即连续签到天数
        long num = result.getFirst() == null ? 0 : result.getFirst();
        int count = 0;
        while ((num & 1) == 1) {
            count++;
            num >>>= 1;
        }
        return Result.ok(count);
    }

    //使用手机号注册新用户
    private User saveWithPhone(String phone) {
        User user = new User();
        user.setNickName("user_" + RandomUtil.randomString(10));
        user.setPhone(phone);
        save(user);
        return user;
    }
}
