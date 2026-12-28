-- 预言帖。写下预测和揭晓的日子；到那天大家投票说中没说中，三天后有结果
CREATE TABLE `prophecy` (
  `post_id` bigint NOT NULL,
  `author_id` bigint NOT NULL,
  `statement` varchar(200) NOT NULL COMMENT '发出去以后不能改',
  `check_time` datetime NOT NULL COMMENT '从这时起投票说中没说中',
  `settle_time` datetime NOT NULL COMMENT '到这时按票数定结果',
  `phase` varchar(10) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN CHECKING SETTLED',
  `result` varchar(10) DEFAULT NULL COMMENT 'RIGHT WRONG UNSURE',
  PRIMARY KEY (`post_id`),
  KEY `idx_open` (`phase`, `check_time`),
  KEY `idx_checking` (`phase`, `settle_time`),
  KEY `idx_author` (`author_id`, `result`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `prophecy_stance` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `believe` tinyint(1) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`post_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `prophecy_verdict` (
  `post_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `came_true` tinyint(1) NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`post_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 故事接龙。一轮一轮地接，每轮得票最多的一段成为下一段
CREATE TABLE `relay` (
  `post_id` bigint NOT NULL,
  `hours` smallint NOT NULL COMMENT '一轮多长',
  `chapters` tinyint NOT NULL COMMENT '一共接几段，不算开头',
  `round` tinyint NOT NULL DEFAULT 1 COMMENT '正在接第几段',
  `round_end` datetime DEFAULT NULL COMMENT '空是上一轮没人写，等有人写了再开始算时间',
  `done_time` datetime DEFAULT NULL COMMENT '空是还没写完',
  PRIMARY KEY (`post_id`),
  KEY `idx_due` (`done_time`, `round_end`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `relay_passage` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `round` tinyint NOT NULL,
  `user_id` bigint NOT NULL,
  `content` varchar(300) NOT NULL,
  `chosen` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 是接进故事里的那一段',
  `removed` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 是楼主或版主删的，这一轮不能再写',
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_once` (`post_id`, `round`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `relay_vote` (
  `post_id` bigint NOT NULL,
  `round` tinyint NOT NULL,
  `user_id` bigint NOT NULL,
  `passage_id` bigint NOT NULL,
  PRIMARY KEY (`post_id`, `round`, `user_id`),
  KEY `idx_passage` (`passage_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 组队打卡。每一队从成立那天开始自己数日子，所以什么时候来都能参加
CREATE TABLE `challenge` (
  `post_id` bigint NOT NULL,
  `goal` varchar(100) NOT NULL,
  `days` tinyint NOT NULL,
  `size` tinyint NOT NULL COMMENT '一队最多几个人',
  `teams` int NOT NULL DEFAULT 0 COMMENT '一共成立过几队，用来编号',
  PRIMARY KEY (`post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `challenge_team` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `post_id` bigint NOT NULL,
  `number` int NOT NULL COMMENT '几号队',
  `size` tinyint NOT NULL,
  `members` tinyint NOT NULL DEFAULT 0,
  `start_date` date NOT NULL,
  `last_join` date NOT NULL COMMENT '再晚加入就凑不够天数了',
  `end_date` date NOT NULL,
  `done` tinyint(1) NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_number` (`post_id`, `number`),
  KEY `idx_due` (`done`, `end_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `challenge_member` (
  `team_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  `active` tinyint DEFAULT 1 COMMENT '1 是正在参加，结束后是空，这样一个人在一个帖子里只会同时在一队',
  `finished` tinyint(1) NOT NULL DEFAULT 0 COMMENT '1 是坚持下来了',
  `join_time` datetime NOT NULL,
  PRIMARY KEY (`team_id`, `user_id`),
  UNIQUE KEY `uniq_active` (`post_id`, `user_id`, `active`),
  KEY `idx_user` (`user_id`, `finished`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `challenge_check_in` (
  `team_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `day` date NOT NULL,
  `note` varchar(60) DEFAULT NULL,
  PRIMARY KEY (`team_id`, `user_id`, `day`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 提醒队友打卡。一个人一天最多被提醒一次，不管是谁提醒的
CREATE TABLE `challenge_nudge` (
  `team_id` bigint NOT NULL,
  `user_id` bigint NOT NULL COMMENT '被提醒的人',
  `day` date NOT NULL,
  `from_user` bigint NOT NULL,
  PRIMARY KEY (`team_id`, `user_id`, `day`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `title` (`name`, `description`, `condition_type`, `condition_value`, `icon_url`, `buildin`)
SELECT s.* FROM (
  SELECT '预言家' AS name, '说中过 1 个预言' AS description, 'prophecy' AS condition_type, 1 AS condition_value, '/badges/orb.svg' AS icon_url, 0 AS buildin
  UNION ALL SELECT '先知', '说中过 5 个预言', 'prophecy', 5, '/badges/comet.svg', 0
  UNION ALL SELECT '说到做到', '坚持完 1 次组队打卡', 'challenge', 1, '/badges/flag.svg', 0
  UNION ALL SELECT '铁打的队友', '坚持完 5 次组队打卡', 'challenge', 5, '/badges/summit.svg', 0
) s
WHERE NOT EXISTS (SELECT 1 FROM `title` t WHERE t.`name` = s.`name` COLLATE utf8mb4_0900_ai_ci);
