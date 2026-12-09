package com.zhiwei.dto;

import lombok.Data;

/**
 * 管理端登录请求（Phase 5）
 *
 * @author xiongjie
 * @since 2026-12-10
 */
@Data
public class AdminLoginRequest {

    private String phone;

    private String password;
}