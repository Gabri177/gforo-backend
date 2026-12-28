-- 省流总结：长帖子由 AI 读一遍，写成几句话。每个帖子只留最新的一份
CREATE TABLE `post_summary` (
  `post_id` bigint NOT NULL,
  `gist` varchar(1000) NOT NULL COMMENT '一句话说完',
  `points` json NOT NULL COMMENT '几个要点，每个都写着出自哪几楼',
  `seen` int NOT NULL COMMENT '读了多少条回复。太长的帖子只读最热的那些',
  `total` int NOT NULL COMMENT '当时一共多少条',
  `last_comment` bigint NOT NULL COMMENT '当时最后一条回复',
  `source` char(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '主楼当时的内容，改过以后可以重新总结',
  `model` varchar(60) NOT NULL,
  `user_id` bigint NOT NULL COMMENT '谁点的',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 只有站长可以改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:ai:any', '管理 AI', '设置省流总结用的 AI', 'PUT', '/admin/settings/ai', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:ai:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
