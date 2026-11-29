package com.zhiwei.config;

import com.zhiwei.utils.LoginIntercepor;
import com.zhiwei.utils.RefreshTokenIntercepor;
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
                        "/shop/**",
                        "/shop-type/**",
                        "/upload/**",
                        "/voucher/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**"
                ).order(1);
        //token刷新拦截器
        registry.addInterceptor(new RefreshTokenIntercepor(stringRedisTemplate)).addPathPatterns("/**").order(0);
    }
}
