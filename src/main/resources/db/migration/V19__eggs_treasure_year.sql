-- 抢楼彩蛋：每个帖子盖到第 100、666 层和每一千层时，是谁盖的。盖成的那一刻记下来，以后前面的楼删了也不变
CREATE TABLE `floor_egg` (
  `post_id` bigint NOT NULL,
  `milestone` int NOT NULL COMMENT '100 666 1000 2000 ……',
  `comment_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `hidden` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 是在匿名板块里盖的，楼上有丝带，但不给徽章',
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`post_id`, `milestone`),
  KEY `idx_user` (`user_id`, `milestone`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 以前盖到过的，按现在的层数补上
INSERT IGNORE INTO `floor_egg` (`post_id`, `milestone`, `comment_id`, `user_id`, `hidden`, `create_time`)
SELECT f.`post_id`, f.`floor`, f.`id`, f.`user_id`, IFNULL(b.`anonymous`, 0), IFNULL(f.`create_time`, NOW())
FROM (
  SELECT `entity_id` AS post_id, `id`, `user_id`, `create_time`, ROW_NUMBER() OVER (PARTITION BY `entity_id` ORDER BY `create_time`, `id`) AS floor
  FROM `comment` WHERE `entity_type` = 0 AND `status` <> 0
) f
JOIN `discuss_post` p ON p.`id` = f.`post_id`
LEFT JOIN `board` b ON b.`id` = p.`board_id`
WHERE f.`user_id` IS NOT NULL AND (f.`floor` IN (100, 666) OR f.`floor` % 1000 = 0);

-- 三个纪念徽章，和别的称号一样能改、能删。已经有同名的就不加
INSERT INTO `title` (`name`, `description`, `condition_type`, `condition_value`, `icon_url`, `effect`, `buildin`)
SELECT s.* FROM (
  SELECT '百层封顶' AS name, '盖到了一个帖子的第 100 层' AS description, 'floor_100' AS condition_type, 1 AS condition_value, '/badges/roof.svg' AS icon_url, 'rise' AS effect, 0 AS buildin
  UNION ALL SELECT '六六大顺', '盖到了一个帖子的第 666 层', 'floor_666', 1, '/badges/sixes.svg', 'shine', 0
  UNION ALL SELECT '千层云上', '盖到了一个帖子的整千层', 'floor_1000', 1, '/badges/clouds.svg', 'twinkle', 0
) s
WHERE NOT EXISTS (SELECT 1 FROM `title` t WHERE t.`name` = s.`name` COLLATE utf8mb4_0900_ai_ci);

INSERT IGNORE INTO `user_title` (`user_id`, `title_id`, `gain_time`)
SELECT DISTINCT e.`user_id`, t.`id`, NOW()
FROM `floor_egg` e
JOIN `title` t ON t.`condition_value` = 1 AND t.`condition_type` = CASE WHEN e.`milestone` = 100 THEN 'floor_100' WHEN e.`milestone` = 666 THEN 'floor_666' ELSE 'floor_1000' END
JOIN `user` u ON u.`id` = e.`user_id` AND u.`status` <> 0
WHERE e.`hidden` = 0;

-- 寻宝砖：每天藏几块。谁先点到算谁的，每人每天最多一块，都靠唯一键保证
CREATE TABLE `treasure` (
  `day` date NOT NULL COMMENT '论坛时区的日期',
  `slot` int NOT NULL COMMENT '当天的第几块，从 0 开始',
  `post_id` bigint NOT NULL,
  `amount` int NOT NULL COMMENT '值多少砖',
  `finder_id` bigint DEFAULT NULL,
  `found_time` datetime DEFAULT NULL,
  PRIMARY KEY (`day`, `slot`),
  UNIQUE KEY `uniq_post` (`day`, `post_id`),
  UNIQUE KEY `uniq_finder` (`day`, `finder_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 年度报告要按人、按时间算收到多少赞
ALTER TABLE `user_exp_log` ADD KEY `idx_user_time` (`user_id`, `create_time`);
