package com.zhiwei.auth;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.zhiwei.dto.LoginFormDTO;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.Merchant;
import com.zhiwei.service.IMerchantService;
import com.zhiwei.service.IUserService;
import com.zhiwei.utils.PasswordEncoder;
import com.zhiwei.utils.RedisConstants;
import jakarta.annotation.Resource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 登录防护集成测试（2026-12-29）：发码频率限制、验证码一次性消费、
 * C 端与商家端登录失败次数锁定。使用独立测试手机号，@AfterEach 清理 Redis 计数与测试商家。
 *
 * @author xiongjie
 * @since 2026-12-29
 */
@SpringBootTest
class LoginGuardTest {

    private static final String PHONE = "13700009901";
    private static final String MERCHANT_PHONE = "13700009902";

    @Resource
    private IUserService userService;

    @Resource
    private IMerchantService merchantService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @AfterEach
    void cleanup() {
        stringRedisTemplate.delete(RedisConstants.LOGIN_CODE_KEY + PHONE);
        stringRedisTemplate.delete(RedisConstants.LOGIN_CODE_LIMIT_KEY + PHONE);
        stringRedisTemplate.delete(RedisConstants.LOGIN_FAIL_KEY + PHONE);
        stringRedisTemplate.delete(RedisConstants.LOGIN_MERCHANT_FAIL_KEY + MERCHANT_PHONE);
        merchantService.remove(new QueryWrapper<Merchant>().eq("phone", MERCHANT_PHONE));
    }

    @Test
    void sendCode_isRateLimitedPerPhone() {
        assertTrue(Boolean.TRUE.equals(userService.sendCode(PHONE, null).getSuccess()), "首次发码应成功");
        Result second = userService.sendCode(PHONE, null);
        assertFalse(Boolean.TRUE.equals(second.getSuccess()), "一分钟内第二次发码应被限流");
        assertEquals("发送太频繁，请稍后再试", second.getErrorMsg());
    }

    @Test
    void codeIsConsumedAfterSuccessfulLogin_andFailuresAreLocked() {
        userService.sendCode(PHONE, null);
        String code = stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY + PHONE);

        // 连续错 5 次：每次都返回失败，且不消耗真实验证码
        for (int i = 0; i < 5; i++) {
            Result wrong = userService.login(form(PHONE, "000000"), null);
            assertFalse(Boolean.TRUE.equals(wrong.getSuccess()));
        }
        assertEquals(code, stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY + PHONE), "错误尝试不应消耗验证码");

        // 第 6 次：失败次数已达上限，即使验证码正确也被拒绝
        Result locked = userService.login(form(PHONE, code), null);
        assertFalse(Boolean.TRUE.equals(locked.getSuccess()), "失败达上限后即使验证码正确也应被拒绝");
        assertEquals("尝试次数过多，请稍后再试", locked.getErrorMsg());

        // 清掉计数后正确验证码登录成功，且验证码被一次性消费
        stringRedisTemplate.delete(RedisConstants.LOGIN_FAIL_KEY + PHONE);
        Result ok = userService.login(form(PHONE, code), null);
        assertTrue(Boolean.TRUE.equals(ok.getSuccess()), "正确验证码应登录成功");
        assertFalse(Boolean.TRUE.equals(userService.login(form(PHONE, code), null).getSuccess()),
                "同一验证码不应能重复登录");
    }

    private static LoginFormDTO form(String phone, String code) {
        LoginFormDTO dto = new LoginFormDTO();
        dto.setPhone(phone);
        dto.setCode(code);
        return dto;
    }

    @Test
    void merchantLogin_isLockedAfterRepeatedFailures() {
        Merchant merchant = new Merchant()
                .setPhone(MERCHANT_PHONE)
                .setPassword(PasswordEncoder.encode("secret123"))
                .setShopId(999_996L)
                .setName("登录防护测试商家");
        merchantService.save(merchant);
        for (int i = 0; i < 5; i++) {
            assertFalse(Boolean.TRUE.equals(merchantService.login(MERCHANT_PHONE, "wrong").getSuccess()));
        }
        Result locked = merchantService.login(MERCHANT_PHONE, "secret123");
        assertFalse(Boolean.TRUE.equals(locked.getSuccess()), "失败 5 次后正确密码也应被锁定");
        assertEquals("尝试次数过多，请 10 分钟后再试", locked.getErrorMsg());
    }
}
