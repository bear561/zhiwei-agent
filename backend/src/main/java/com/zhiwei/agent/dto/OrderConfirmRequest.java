package com.zhiwei.agent.dto;

import lombok.Data;

/**
 * 秒杀确认请求体（Phase 3）
 *
 * @author xiongjie
 * @since 2026-12-08
 */
@Data
public class OrderConfirmRequest {

    private Long voucherId;
}