-- 悬赏：楼主押上的砖，到最后一定去了一个地方：回答的人那里，或者退回来
CREATE TABLE `post_bounty` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL COMMENT '出砖的楼主',
  `amount` int NOT NULL,
  `status` varchar(10) NOT NULL DEFAULT 'OPEN' COMMENT '见 BountyStatusEnum',
  `deadline` datetime NOT NULL,
  `round` int NOT NULL DEFAULT 0 COMMENT '帖子删了又恢复，砖会再押一次，这是第几次',
  `comment_id` bigint DEFAULT NULL COMMENT '砖给了哪条回复',
  `winner_id` bigint DEFAULT NULL,
  `picked` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 是楼主自己挑的，0 是到期按赞数给的',
  `finish_time` datetime DEFAULT NULL,
  PRIMARY KEY (`post_id`),
  KEY `idx_due` (`status`, `deadline`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 辩论擂台
CREATE TABLE `post_debate` (
  `post_id` bigint NOT NULL,
  `side_a` varchar(40) NOT NULL,
  `side_b` varchar(40) NOT NULL,
  `deadline` datetime DEFAULT NULL COMMENT '空就是一直开着',
  `finish_time` datetime DEFAULT NULL COMMENT '什么时候通知过大家结果',
  PRIMARY KEY (`post_id`),
  KEY `idx_due` (`finish_time`, `deadline`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 谁站在哪一边。每人一个帖子只有一行，换边就是改这一行，只能改一次
CREATE TABLE `debate_side` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `side` char(1) NOT NULL COMMENT 'A 或 B',
  `switched` tinyint(1) NOT NULL DEFAULT 0,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`post_id`, `user_id`),
  KEY `idx_side` (`post_id`, `side`, `switched`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
