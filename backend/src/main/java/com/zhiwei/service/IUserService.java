package com.zhiwei.service;

import com.baomidou.mybatisplus.extension.service.IService;
import com.zhiwei.dto.LoginFormDTO;
import com.zhiwei.dto.Result;
import com.zhiwei.entity.User;
import jakarta.servlet.http.HttpSession;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author xiongjie
 * @since 2026-11-30
 */
public interface IUserService extends IService<User> {

    //短信
    Result sendCode(String phone, HttpSession session);

    //登录
    Result login(LoginFormDTO loginForm, HttpSession session);

    //登出：删除 Redis 中的 token
    Result logout(String token);

    Result sign();

    Result getSignCount();

    //显式 userId 重载：供 Agent 工具在 Reactor 线程调用（ThreadLocal 不传播，铁律 1）
    Result sign(Long userId);

    Result getSignCount(Long userId);
}
