-- 用谷歌账号登录。一个论坛账号最多连一个谷歌账号，反过来也是
CREATE TABLE `user_google` (
  `user_id` int NOT NULL,
  `google_id` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '谷歌给这个人的编号，换邮箱也不会变',
  `email` varchar(255) NOT NULL COMMENT '谷歌账号的邮箱，只用来显示',
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`),
  UNIQUE KEY `uniq_google_id` (`google_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 只有站长可以改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:login:any', '管理登录方式', '设置谷歌登录', 'PUT', '/admin/settings/google', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:login:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
