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
import com.zhiwei.utils.RegexUtils;
import com.zhiwei.utils.UserHolder;
import jakarta.servlet.http.HttpSession;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.RedisTemplate;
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
 * <p>
 * 服务实现类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    //短信登陆
    /*@Override
    public Result sendCode(String phone, HttpSession session) {
        // 1.校验手机号
        if(RegexUtils.isPhoneInvalid(phone)) {
            // 2.如果不符合 返回
            return Result.fail("手机号格式错误");
        }

        // 3.生成验证码
        String code = RandomUtil.randomNumbers(6);
        // 4.保存到session
        session.setAttribute("code", code);
        // 5.发送验证码
        log.debug("发送短信验证码成功,验证码:{}" +  code);
        return Result.ok();
    }*/

    //基于redis的验证码
    @Override
    public Result sendCode(String phone, HttpSession session) {
        // 1.校验手机号
        if(RegexUtils.isPhoneInvalid(phone)) {
            // 2.如果不符合 返回
            return Result.fail("手机号格式错误");
        }

        // 3.生成验证码
        String code = RandomUtil.randomNumbers(6);
        // 4.保存到redis   set key value ex...
        stringRedisTemplate.opsForValue().set(RedisConstants.LOGIN_CODE_KEY + phone, code, RedisConstants.LOGIN_CODE_TTL, TimeUnit.MINUTES);
        // 5.发送验证码
        log.debug("发送短信验证码成功,验证码:{}" +  code);
        return Result.ok();
    }

    //登录
    /*@Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        // 1.校验手机号
        if(RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            return Result.fail("手机号格式错误");
        }
        // 2.校验验证码
        Object code = session.getAttribute("code");
        if(code == null || !code.toString().equals(loginForm.getCode())) {
            //3.不一致 报错
            return Result.fail("验证码错误");
        }

        // 4.一致，数据库查询用户
        User user = lambdaQuery().eq(User::getPhone, loginForm.getPhone()).one();

        // 5.判断用户是否存在
        if(user == null) {
            user = saveWithPhone(loginForm.getPhone());
        }
        //6.存在

        //7.不存在

        // 8.保存用户信息到session
        session.setAttribute("user", user);
        return Result.ok();
    }

    //使用手机号注册新用户
    private User saveWithPhone(String phone) {
        User user = new User();
        // 1.设置昵称
        user.setNickName("user_" + RandomUtil.randomString(10));
        user.setPhone(phone);
        //存进数据库
        save(user);
        return user;
    }*/

    //基于redis的实现
    @Override
    public Result login(LoginFormDTO loginForm, HttpSession session) {
        //  1.验证手机号
        if(RegexUtils.isPhoneInvalid(loginForm.getPhone())) {
            return Result.fail("手机号格式错误");
        }
        //  2.查询redis看看是否存在这个code
        String code = stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY + loginForm.getPhone());
        if(code == null || !code.equals(loginForm.getCode())) {
            //  3.不存在或不一致 返回
            return Result.fail("验证码错误");
        }

        //  4.存在 查询是否有这个用户
        User user = lambdaQuery().eq(User::getPhone, loginForm.getPhone()).one();

        if(user == null) {
            //  5.没有, 则注册用户
            user = saveWithPhone(loginForm.getPhone());
        }


        //  6.新增一个token
        String token = UUID.randomUUID().toString(true);
        System.out.println(token);
        //  7.把数据存在 hashCode里面
        UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
        Map<String, Object> stringObjectMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                CopyOptions.create()
                        .setIgnoreNullValue(true)
                        .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));

        stringRedisTemplate.opsForHash().putAll(RedisConstants.LOGIN_USER_KEY + token, stringObjectMap);
        if(stringObjectMap.isEmpty()) {
            return Result.fail("错误");
        }
        stringRedisTemplate.expire(RedisConstants.LOGIN_USER_KEY + token, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        //  8.把token 返回给前端

        //  9.返回结果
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
        //获取日期
        String keyPrefix = now.format(DateTimeFormatter.ofPattern(":yyyyMM"));
        String key = RedisConstants.USER_SIGN_KEY + userId + keyPrefix;
        //拼接key
        int dayOfMonth = now.getDayOfMonth();
        //获取今天是本月的第几天
        stringRedisTemplate.opsForValue().setBit(key, dayOfMonth - 1, true);
        // 写入redis setbit key offset 1
        return Result.ok();
    }

    @Override
    public Result getSignCount() {
        // servlet 线程取当前用户，委托显式 userId 重载
        return getSignCount(UserHolder.getUser().getId());
    }

    @Override
    public Result getSignCount(Long userId) {
        // 1.从redis拿到sign
        String dataSub = LocalDateTime.now().format(DateTimeFormatter.ofPattern(":yyyyMM"));
        int dayOfMonth = LocalDateTime.now().getDayOfMonth();
        String key = RedisConstants.USER_SIGN_KEY + userId + dataSub;

        List<Long> result = stringRedisTemplate.opsForValue().bitField(key,
                BitFieldSubCommands.create()
                        .get(BitFieldSubCommands.BitFieldType.unsigned(dayOfMonth))
                        .valueAt(0)
        );
        if(result == null || result.isEmpty()) {
            //没有签到
            return Result.ok(0);
        }
        // 2.计算连续签到天数
        Long num = result.getFirst();
        if(num == null || num == 0) {
            return Result.ok(0);
        }
        int count = 0;
        while(true) {
            if ((num & 1) == 0) {
                break;
            } else {
                //有签到就加一
                count++;
            }
            num >>>= 1;
        }
        // 3.返回结果
        return Result.ok(count);
    }

    //使用手机号注册新用户
    private User saveWithPhone(String phone) {
        User user = new User();
        // 1.设置昵称
        user.setNickName("user_" + RandomUtil.randomString(10));
        user.setPhone(phone);
        //存进数据库
        save(user);
        return user;
    }
}
