-- Phase 5 商家管理端：商家表 + 种子商家（绑定 shop 1）
-- 存量库执行：docker exec -i zhiwei-mysql mysql -uroot -p"$DB_PASSWORD" zhiwei < backend/src/main/resources/db/phase5-admin.sql
-- 密码方案同课程 PasswordEncoder：salt@md5(password+salt)；种子密码 zhiwei123
CREATE TABLE IF NOT EXISTS `tb_merchant` (
  `id` bigint(20) UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  `phone` varchar(11) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT '手机号',
  `password` varchar(128) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NOT NULL COMMENT 'salt@md5(password+salt)',
  `shop_id` bigint(20) UNSIGNED NOT NULL COMMENT '绑定店铺id',
  `name` varchar(32) CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci NULL DEFAULT NULL COMMENT '商家名称',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_phone` (`phone`)
) ENGINE = InnoDB CHARACTER SET = utf8mb4 COLLATE = utf8mb4_general_ci COMMENT = '商家（Phase 5 管理端）';

INSERT INTO `tb_merchant` (`phone`, `password`, `shop_id`, `name`)
VALUES ('13900000001', 'zhiweiAdminSalt00001@a110ea7a0f6a1acfc1b357c80f475e5c', 1, '103茶餐厅老板')
ON DUPLICATE KEY UPDATE `phone` = `phone`;