package com.zhiwei.utils;

import cn.hutool.core.bean.BeanUtil;
import com.zhiwei.entity.Merchant;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 管理端鉴权拦截器（Phase 5）：拦 /admin/**（除 login）与移出白名单的写入端点。
 * 读 login:merchant:<token> Hash，刷新 TTL，写 MerchantHolder。
 *
 * @author xiongjie
 * @since 2026-12-10
 */
public class AdminAuthInterceptor implements AsyncHandlerInterceptor {

    private final StringRedisTemplate stringRedisTemplate;

    public AdminAuthInterceptor(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String token = request.getHeader("authorization");
        if (token == null || token.isBlank()) {
            response.setStatus(401);
            return false;
        }
        String key = RedisConstants.LOGIN_MERCHANT_KEY + token;
        Map<Object, Object> map = stringRedisTemplate.opsForHash().entries(key);
        if (map.isEmpty()) {
            response.setStatus(401);
            return false;
        }
        MerchantHolder.saveMerchant(BeanUtil.fillBeanWithMap(map, new Merchant(), true));
        stringRedisTemplate.expire(key, RedisConstants.LOGIN_MERCHANT_TTL, TimeUnit.MINUTES);
        return true;
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        MerchantHolder.removeMerchant();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        MerchantHolder.removeMerchant();
    }
}
