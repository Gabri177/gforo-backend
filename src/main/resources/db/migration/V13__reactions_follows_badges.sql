-- 表情回应。每人对一条内容只有一个，换一个就是改掉原来的
CREATE TABLE `reaction` (
  `post_id` bigint NOT NULL,
  `comment_id` bigint NOT NULL DEFAULT 0 COMMENT '0 是主楼',
  `user_id` bigint NOT NULL,
  `kind` varchar(12) NOT NULL COMMENT '见 ReactionKindEnum',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`post_id`, `comment_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 关注板块，首页的“关注”里会有它的新帖
CREATE TABLE `board_follow` (
  `user_id` bigint NOT NULL,
  `board_id` bigint NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`, `board_id`),
  KEY `idx_board` (`board_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 自带几个会自动得到的徽章，和别的称号一样能改、能删。已经有同名的就不加
INSERT INTO `title` (`name`, `description`, `condition_type`, `condition_value`, `icon_url`, `buildin`)
SELECT s.* FROM (
  SELECT '七日火种' AS name, '连续签到 7 天' AS description, 'check_in' AS condition_type, 7 AS condition_value, '/badges/flame.svg' AS icon_url, 0 AS buildin
  UNION ALL SELECT '满月工友', '连续签到 30 天', 'check_in', 30, '/badges/moon.svg', 0
  UNION ALL SELECT '百日工匠', '连续签到 100 天', 'check_in', 100, '/badges/sun.svg', 0
  UNION ALL SELECT '精华作者', '有 1 个帖子被设为精华', 'featured', 1, '/badges/star.svg', 0
  UNION ALL SELECT '精华名家', '有 10 个帖子被设为精华', 'featured', 10, '/badges/trophy.svg', 0
) s
WHERE NOT EXISTS (SELECT 1 FROM `title` t WHERE t.`name` = s.`name` COLLATE utf8mb4_0900_ai_ci);

-- 已经做到的人直接得到
INSERT IGNORE INTO `user_title` (`user_id`, `title_id`, `gain_time`)
SELECT a.`user_id`, t.`id`, NOW()
FROM `title` t JOIN `brick_account` a ON a.`check_in_streak` >= t.`condition_value` JOIN `user` u ON u.`id` = a.`user_id` AND u.`status` <> 0
WHERE t.`condition_type` = 'check_in';

INSERT IGNORE INTO `user_title` (`user_id`, `title_id`, `gain_time`)
SELECT p.`author`, t.`id`, NOW()
FROM `title` t
JOIN (SELECT CAST(d.`user_id` AS UNSIGNED) AS author, COUNT(*) AS total FROM `discuss_post` d WHERE d.`status` <> 0 AND d.`type` IN (2, 3) GROUP BY d.`user_id`) p ON p.total >= t.`condition_value`
JOIN `user` u ON u.`id` = p.author AND u.`status` <> 0
WHERE t.`condition_type` = 'featured';
