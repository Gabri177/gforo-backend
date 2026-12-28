-- 匿名板块：别人只看得到代号。限时板块：到了 close_time 就只能看，不能再发
ALTER TABLE `board`
  ADD COLUMN `anonymous` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 不显示是谁写的',
  ADD COLUMN `close_time` datetime DEFAULT NULL COMMENT '到这时候自动封存，空就是一直开着';

-- 在匿名板块的一个帖子里，每个人固定用一个代号，分得清谁是谁，又不知道是谁
CREATE TABLE `anonymous_alias` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `alias` int NOT NULL COMMENT '随机的，前端按它配名字和头像',
  PRIMARY KEY (`post_id`, `user_id`),
  UNIQUE KEY `uniq_alias` (`post_id`, `alias`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE `discuss_post`
  ADD COLUMN `play` varchar(12) DEFAULT NULL COMMENT '见 PlayKindEnum，空就是普通帖子',
  ADD COLUMN `written_time` datetime DEFAULT NULL COMMENT '时间胶囊才有：当初是什么时候写的';

-- 段评：这条回复是在说原文里的哪一句
ALTER TABLE `comment` ADD COLUMN `quote` varchar(300) DEFAULT NULL;

-- 只在楼主更新时提醒
ALTER TABLE `post_favorite` ADD COLUMN `only_author` tinyint(1) NOT NULL DEFAULT 0;

-- 时间胶囊。到时候才变成真正的帖子，在那之前只有自己看得到
CREATE TABLE `post_capsule` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `board_id` bigint NOT NULL,
  `title` varchar(100) NOT NULL,
  `post` mediumtext NOT NULL COMMENT '整个帖子，JSON，和发帖时提交的一样',
  `open_time` datetime NOT NULL,
  `create_time` datetime NOT NULL,
  `status` varchar(10) NOT NULL DEFAULT 'BURIED' COMMENT 'BURIED OPENED STUCK',
  `post_id` bigint DEFAULT NULL COMMENT '打开后变成了哪个帖子',
  PRIMARY KEY (`id`),
  KEY `idx_user` (`user_id`, `open_time`),
  KEY `idx_due` (`status`, `open_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('post:reveal:any', '看匿名内容是谁写的', '处理违规时用，每看一次都会记下来', 'POST', '/admin/reveal/**', 1, 1);
INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id` FROM `role` r JOIN `permission` p ON p.`code` = 'post:reveal:any' WHERE r.`name` IN ('ROLE_ADMIN', 'ROLE_SUPER_ADMIN');
