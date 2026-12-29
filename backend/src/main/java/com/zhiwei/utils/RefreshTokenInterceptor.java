package com.zhiwei.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.zhiwei.dto.UserDTO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Token 刷新拦截器（order 0，拦 /**）：
 * 读请求头 {@code authorization}（无 Bearer 前缀）对应的 {@code login:token:<token>} Hash，
 * 命中则写入 {@link UserHolder} 并滑动续期；未带或无效 token 的请求直接放行，交给后续拦截器判定。
 * <p>
 * ThreadLocal 生命周期：preHandle 先清掉线程上可能残留的身份；异步请求开始时在
 * {@link #afterConcurrentHandlingStarted} 释放（本线程不会再执行 afterCompletion）。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public class RefreshTokenInterceptor implements AsyncHandlerInterceptor {

    private final StringRedisTemplate stringRedisTemplate;

    public RefreshTokenInterceptor(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 先清掉本线程可能残留的身份：异步请求（如 SSE）的初始线程不会执行 afterCompletion，
        // 不清理的话下一个落到该线程的匿名请求会被当成上一位用户放行（鉴权绕过）
        UserHolder.removeUser();
        // 1.获取redis-token
        String token = request.getHeader("authorization");
        if (StrUtil.isBlank(token)) {
            return true;
        }
        // 2.获取用户
        Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(RedisConstants.LOGIN_USER_KEY + token);
        // 3.判断是否存在
        if (userMap.isEmpty()) {
            return true;
        }

        UserDTO userDTO = BeanUtil.fillBeanWithMap(userMap, new UserDTO(), false);
        // 存入 ThreadLocal
        UserHolder.saveUser(userDTO);
        // 刷新redis过期
        stringRedisTemplate.expire(RedisConstants.LOGIN_USER_KEY + token, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return true;
    }

    /**
     * 异步处理开始（Controller 返回 Flux/SseEmitter 等异步类型时）：此线程不再执行 afterCompletion，
     * 必须在这里释放 ThreadLocal，否则用户身份会随线程回到线程池。
     */
    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserHolder.removeUser();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserHolder.removeUser();
    }
}
