package com.zhiwei.config;

import com.zhiwei.utils.AdminAuthInterceptor;
import com.zhiwei.utils.LoginIntercepor;
import com.zhiwei.utils.RefreshTokenIntercepor;
import com.zhiwei.utils.UploadAuthInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.annotation.Resource;

@Configuration
public class MvcConfig implements WebMvcConfigurer {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        //登录拦截器
        registry.addInterceptor(new LoginIntercepor())
                .excludePathPatterns(
                        "/user/code",
                        "/user/login",
                        "/blog/hot",
                        // 游客可浏览笔记详情与点赞榜（单段 /blog/{id}；不影响 POST /blog、/blog/like/{id}、/blog/of/**）
                        "/blog/*",
                        "/blog/likes/*",
                        // Phase 5：C 端只读放行；写入端点（/shop、/voucher、/voucher/seckill）移交给 AdminAuthInterceptor
                        "/shop/*",
                        "/shop/of/**",
                        "/shop-type/**",
                        "/upload/**",
                        "/voucher/list/**",
                        "/v3/api-docs/**",
                        "/swagger-ui.html",
                        "/swagger-ui/**",
                        "/admin/**"
                ).order(1);
        //token刷新拦截器
        registry.addInterceptor(new RefreshTokenIntercepor(stringRedisTemplate)).addPathPatterns("/**").order(0);
        //管理端鉴权（Phase 5）：/admin/** 除 login + 移出的写入端点
        registry.addInterceptor(new AdminAuthInterceptor(stringRedisTemplate))
                .addPathPatterns("/admin/**", "/shop", "/voucher", "/voucher/seckill")
                .excludePathPatterns("/admin/login")
                .order(2);
        // 上传鉴权（2026-12-23）：须 C 端已登录或持有效商家 token（兼容管理端上传）
        registry.addInterceptor(new UploadAuthInterceptor(stringRedisTemplate))
                .addPathPatterns("/upload/**")
                .order(2);
    }
}
