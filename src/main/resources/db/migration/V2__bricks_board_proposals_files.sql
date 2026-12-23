-- 砖：论坛里的积分。余额和明细总是在同一个事务里一起改
CREATE TABLE IF NOT EXISTS `brick_account` (
  `user_id` bigint NOT NULL,
  `balance` bigint NOT NULL DEFAULT 0,
  `check_in_date` date DEFAULT NULL COMMENT '最近一次签到是哪天',
  `check_in_streak` int NOT NULL DEFAULT 0 COMMENT '连续签到天数',
  PRIMARY KEY (`user_id`),
  CONSTRAINT `chk_brick_balance` CHECK (`balance` >= 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `brick_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `amount` int NOT NULL COMMENT '正数是得到，负数是用掉',
  `balance_after` bigint NOT NULL,
  `reason` varchar(16) NOT NULL COMMENT '见 BrickReasonEnum',
  `ref_id` bigint DEFAULT NULL COMMENT '相关的帖子或建板块提议',
  `note` varchar(100) DEFAULT NULL,
  `operator_id` bigint DEFAULT NULL COMMENT '发砖的管理员，或送砖、收砖的对方',
  `batch` varchar(40) DEFAULT NULL COMMENT '同一次发放共用一个',
  `unique_key` varchar(100) DEFAULT NULL COMMENT '同一件事只记一次',
  `day` date NOT NULL COMMENT '论坛时区的日期，用来算每天的上限',
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_brick_key` (`unique_key`),
  KEY `idx_user` (`user_id`, `id`),
  KEY `idx_user_reason_day` (`user_id`, `reason`, `day`),
  KEY `idx_reason_batch` (`reason`, `batch`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 送砖：给帖子或回复的作者
CREATE TABLE IF NOT EXISTS `brick_tip` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `from_user_id` bigint NOT NULL,
  `to_user_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  `comment_id` bigint NOT NULL DEFAULT 0 COMMENT '0 表示送给主楼',
  `amount` int NOT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_post` (`post_id`, `comment_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 提议建板块，大家用砖投票，凑够就自动建好
CREATE TABLE IF NOT EXISTS `board_proposal` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `name` varchar(50) NOT NULL,
  `description` varchar(255) NOT NULL,
  `goal` int NOT NULL,
  `per_person` int NOT NULL COMMENT '每人最多添多少，保证不是一两个人说了算',
  `raised` int NOT NULL DEFAULT 0,
  `backers` int NOT NULL DEFAULT 0,
  `status` tinyint NOT NULL COMMENT '见 ProposalStatusEnum',
  `board_id` bigint DEFAULT NULL,
  `close_note` varchar(200) DEFAULT NULL,
  `create_time` datetime NOT NULL,
  `deadline` datetime NOT NULL,
  `finish_time` datetime DEFAULT NULL,
  -- 正在凑砖的提议不能重名，每人同时只能有一个；结束后不受限制
  `open_name` varchar(50) GENERATED ALWAYS AS (IF(`status` = 1, `name`, NULL)) STORED,
  `open_user` bigint GENERATED ALWAYS AS (IF(`status` = 1, `user_id`, NULL)) STORED,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_open_name` (`open_name`),
  UNIQUE KEY `uniq_open_user` (`open_user`),
  KEY `idx_status_deadline` (`status`, `deadline`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS `board_proposal_backing` (
  `proposal_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `amount` int NOT NULL,
  PRIMARY KEY (`proposal_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 上传的图片和文件，内容存在磁盘上
CREATE TABLE IF NOT EXISTS `upload_file` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `file_key` varchar(32) NOT NULL COMMENT '网址里用的随机串',
  `user_id` bigint NOT NULL,
  `name` varchar(120) NOT NULL,
  `mime` varchar(100) NOT NULL,
  `size` bigint NOT NULL,
  `image` tinyint NOT NULL DEFAULT 0,
  `width` int DEFAULT NULL,
  `height` int DEFAULT NULL,
  `downloads` int NOT NULL DEFAULT 0,
  `status` tinyint NOT NULL DEFAULT 1,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_file_key` (`file_key`),
  KEY `idx_user_status` (`user_id`, `status`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('brick:grant:any', '发砖', '给用户发砖或扣砖', 'POST', '/admin/brick/grant', 1, 1),
       ('board:proposal:any', '管理建板块的提议', '驳回提议、设置建板块要多少砖', 'PUT', '/admin/board-proposal/*', 1, 1),
       ('file:delete:any', '删除任意文件', '删除别人上传的文件', 'DELETE', '/file/*', 1, 1);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` IN ('brick:grant:any', 'board:proposal:any', 'file:delete:any')
WHERE r.`name` IN ('ROLE_ADMIN', 'ROLE_SUPER_ADMIN');
