package com.zhiwei.utils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;

/**
 * 上传接口鉴权（2026-12-23 安全收紧）：
 * /upload/** 仍跳过 LoginIntercepor（否则持有商家 token 的管理端会被误拦），
 * 但必须满足其一：C 端用户已登录（RefreshTokenIntercepor 写入 UserHolder）
 * 或请求头携带有效商家 token（login:merchant:* 存在），否则 401。
 *
 * @author xiongjie
 * @since 2026-12-23
 */
public class UploadAuthInterceptor implements HandlerInterceptor {

    private final StringRedisTemplate stringRedisTemplate;

    public UploadAuthInterceptor(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (UserHolder.getUser() != null) {
            return true;
        }
        String token = request.getHeader("authorization");
        if (token != null && !token.isBlank()) {
            Map<Object, Object> merchant = stringRedisTemplate.opsForHash()
                    .entries(RedisConstants.LOGIN_MERCHANT_KEY + token);
            if (!merchant.isEmpty()) {
                return true;
            }
        }
        response.setStatus(401);
        return false;
    }
}
