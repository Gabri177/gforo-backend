-- 最近一次回复：列表可以按“新回复”排
ALTER TABLE `comment` ADD INDEX `idx_post_time` (`post_id`, `create_time`);

ALTER TABLE `discuss_post`
  ADD COLUMN `last_reply_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '没人回复时等于发帖时间',
  ADD COLUMN `last_reply_user_id` bigint DEFAULT NULL;

UPDATE `discuss_post` p
LEFT JOIN (
  SELECT c.`post_id`, MAX(c.`create_time`) AS t FROM `comment` c WHERE c.`status` <> 0 GROUP BY c.`post_id`
) r ON r.`post_id` = p.`id`
SET p.`last_reply_time` = GREATEST(COALESCE(r.t, p.`create_time`), p.`create_time`);

UPDATE `discuss_post` p
SET p.`last_reply_user_id` = (
  SELECT c.`user_id` FROM `comment` c
  WHERE c.`post_id` = p.`id` AND c.`status` <> 0
  ORDER BY c.`create_time` DESC, c.`id` DESC LIMIT 1
);

ALTER TABLE `discuss_post`
  ADD INDEX `idx_last_reply` (`last_reply_time`, `id`),
  ADD INDEX `idx_board_last_reply` (`board_id`, `last_reply_time`, `id`);

-- 收藏。notice_id 是还没读的那条“有新回复”，再有人回复就合并进去，不会一条条刷屏
CREATE TABLE IF NOT EXISTS `post_favorite` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_post` (`user_id`, `post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE `post_favorite`
  ADD COLUMN `notice_id` bigint DEFAULT NULL,
  ADD INDEX `idx_post` (`post_id`);

-- 通知按人和时间查
ALTER TABLE `notification` ADD INDEX `idx_target_time` (`target_id`, `create_time`);

CREATE TABLE `user_block` (
  `user_id` bigint NOT NULL COMMENT '谁拉黑的',
  `blocked_id` bigint NOT NULL COMMENT '拉黑了谁',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`, `blocked_id`),
  KEY `idx_blocked` (`blocked_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_follow` (
  `user_id` bigint NOT NULL COMMENT '谁关注的',
  `followed_id` bigint NOT NULL COMMENT '关注了谁',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`, `followed_id`),
  KEY `idx_followed` (`followed_id`, `create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 帖子里的投票，一个帖子最多一个
CREATE TABLE `poll` (
  `post_id` bigint NOT NULL,
  `multiple` tinyint NOT NULL DEFAULT 0 COMMENT '1 可以多选',
  `deadline` datetime DEFAULT NULL COMMENT '空表示一直能投',
  PRIMARY KEY (`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `poll_option` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `text` varchar(40) NOT NULL,
  `sort` int NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_post` (`post_id`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `poll_vote` (
  `option_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  PRIMARY KEY (`option_id`, `user_id`),
  KEY `idx_post_user` (`post_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 板块的大分类
CREATE TABLE `board_category` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(20) NOT NULL,
  `sort` int NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE `board` ADD COLUMN `category_id` bigint DEFAULT NULL COMMENT '属于哪个大分类，空表示没分';

-- 举报私信：私信可能被删掉，所以举报时留一份原文
ALTER TABLE `report`
  ADD COLUMN `target_user_id` bigint DEFAULT NULL COMMENT '被举报的人，只有举报私信时填',
  ADD COLUMN `snapshot` text COMMENT '被举报的私信原文';

-- 手机和浏览器的推送
CREATE TABLE `push_subscription` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `endpoint_hash` char(64) NOT NULL,
  `endpoint` varchar(1000) NOT NULL,
  `p256dh` varchar(100) NOT NULL,
  `auth` varchar(40) NOT NULL,
  `lang` varchar(5) NOT NULL DEFAULT 'zh',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_endpoint` (`endpoint_hash`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 社区规则、过滤词和发言次数，站长和管理员能改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('community:manage:any', '管理社区设置', '社区规则、隐私说明、过滤词和发言次数', 'PUT', '/admin/community', 1, 1);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'community:manage:any'
WHERE r.`name` IN ('ROLE_SUPER_ADMIN', 'ROLE_ADMIN');

INSERT IGNORE INTO `system_setting` (`setting_key`, `setting_value`) VALUES
  ('community.words', '代开发票\n刷单兼职\n网络赌博\n裸聊\n办假证');
