-- 话题：正文里的 #关键字
CREATE TABLE `topic` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(40) NOT NULL COMMENT '第一次出现时的写法',
  `name_key` varchar(40) CHARACTER SET utf8mb4 COLLATE utf8mb4_bin NOT NULL COMMENT '统一大小写和全半角以后的写法',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_topic_key` (`name_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 哪个帖子、哪条回复用了哪个话题。删没删看帖子和回复自己的状态，这里不用跟着删
CREATE TABLE `topic_use` (
  `topic_id` bigint NOT NULL,
  `entity_type` tinyint NOT NULL COMMENT '1 帖子 2 回复',
  `entity_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`topic_id`, `entity_type`, `entity_id`),
  KEY `idx_topic_use_entity` (`entity_type`, `entity_id`),
  KEY `idx_topic_use_time` (`create_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
