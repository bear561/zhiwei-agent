-- 一人一单的数据库兜底（2026-12-29）：同一用户对同一张券只能有一条"有效"订单（未取消）。
-- 已取消订单（status = 4）的 active_flag 为 NULL，唯一索引允许多个 NULL，因此取消后可以重新抢购。
-- 之前只靠 Redis Set + 消费线程复查，Redis 丢数据或多实例时数据库没有任何约束。

-- 1. 清理历史上重复的有效订单：同一用户同一券只保留 id 最小的一条（已取消的历史订单保留）
DELETE o FROM tb_voucher_order o
JOIN (
    SELECT user_id, voucher_id, MIN(id) AS keep_id
    FROM tb_voucher_order
    WHERE status <> 4
    GROUP BY user_id, voucher_id
    HAVING COUNT(*) > 1
) d ON o.user_id = d.user_id AND o.voucher_id = d.voucher_id
WHERE o.status <> 4 AND o.id <> d.keep_id;

-- 2. 虚拟生成列 + 唯一索引：已取消时为 NULL 不参与唯一性判断
ALTER TABLE tb_voucher_order
    ADD COLUMN active_flag TINYINT GENERATED ALWAYS AS (CASE WHEN status = 4 THEN NULL ELSE 1 END) VIRTUAL,
    ADD UNIQUE KEY uk_user_voucher_active (user_id, voucher_id, active_flag);
