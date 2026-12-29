package com.zhiwei.utils;

import com.zhiwei.dto.UserDTO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

/**
 * 登录拦截器（order 1）：校验 {@link RefreshTokenInterceptor} 写入的用户上下文，
 * 白名单外的请求未登录一律 401。
 * <p>
 * 用户上下文基于 ThreadLocal：异步请求（如 SSE）开始时本线程不会执行 afterCompletion，
 * 必须在 {@link #afterConcurrentHandlingStarted} 释放，否则身份会随线程回到线程池。
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public class LoginInterceptor implements AsyncHandlerInterceptor {

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (UserHolder.getUser() == null) {
            // 未授权
            response.setStatus(401);
            return false;
        }
        return true;
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UserHolder.removeUser();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        UserHolder.removeUser();
    }
}
