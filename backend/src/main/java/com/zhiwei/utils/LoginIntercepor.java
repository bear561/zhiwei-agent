package com.zhiwei.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.zhiwei.dto.UserDTO;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.AllArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.AsyncHandlerInterceptor;
import org.springframework.web.servlet.HandlerInterceptor;

public class LoginIntercepor implements AsyncHandlerInterceptor {


    //在controller前面拦截
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
//        // 1.获取redis-token
//        String token = request.getHeader("authorization");
//        if (StrUtil.isBlank(token)) {
//            //不存在
//            response.setStatus(401);
//            return false;
//        }
//        // 2.获取用户
//        Map<Object, Object> userMap = stringRedisTemplate.opsForHash().entries(RedisConstants.LOGIN_USER_KEY + token);
//        // 3.判断是否存在
//        if (userMap.isEmpty()) {
//            response.setStatus(401);
//            return false;
//        }
//
//        UserDTO userDTO = BeanUtil.fillBeanWithMap(userMap, new UserDTO(), false);
//        //存在localThread
//        UserHolder.saveUser(userDTO);
//         //刷新redis过期
//        stringRedisTemplate.expire(RedisConstants.LOGIN_USER_KEY + token, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
//
//        // 6.放行
        if(UserHolder.getUser() == null) {
            //未授权
            response.setStatus(401);
            return false;
        }
        return true;
    }

    /**
     * 异步处理开始时释放本线程的用户上下文（同 RefreshTokenIntercepor，防身份随线程残留）
     */
    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        UserHolder.removeUser();
    }

    //在controller后拦截
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        //移除用户
        UserHolder.removeUser();
    }
}
