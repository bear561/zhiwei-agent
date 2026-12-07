package com.zhiwei.agent.dto;

/**
 * 秒杀提议（Phase 3 确认门）：needConfirm=true 时前端渲染确认卡片，
 * 用户点确认后 POST /agent/order/confirm 才真实下单；LLM 全程不执行下单。
 *
 * @author xiongjie
 * @since 2026-12-08
 */
public record OrderProposal(boolean needConfirm, Long voucherId, String voucherName,
                            Double price, Integer stock, String message) {
}