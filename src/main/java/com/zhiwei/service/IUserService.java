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
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IUserService extends IService<User> {

    //短信
    Result sendCode(String phone, HttpSession session);

    //登录
    Result login(LoginFormDTO loginForm, HttpSession session);

    Result sign();

    Result getSignCount();
}
