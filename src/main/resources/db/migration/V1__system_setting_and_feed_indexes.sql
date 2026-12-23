-- 系统设置（管理页面里可修改的配置）
CREATE TABLE IF NOT EXISTS `system_setting` (
  `setting_key` varchar(100) NOT NULL COMMENT '设置项，如 mail.host',
  `setting_value` text COMMENT '值，敏感项为加密后的内容',
  `updated_by` bigint DEFAULT NULL COMMENT '最后修改人',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 板块列表和帖子流按板块、时间查询
ALTER TABLE `discuss_post`
  ADD INDEX `idx_board_create_time` (`board_id`, `create_time`),
  ADD INDEX `idx_create_time` (`create_time`);

-- 只有超级管理员可以修改邮箱设置
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:mail:any', '管理邮箱设置', '查看、修改和测试系统发件邮箱', 'PUT', '/admin/settings/mail', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:mail:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
