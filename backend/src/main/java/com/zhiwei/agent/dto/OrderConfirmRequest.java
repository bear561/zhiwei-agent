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

    /** 会话 id（可选）：确认成功后把结果写回该会话记忆，前端从确认卡跳转前传入 */
    private String conversationId;
}
