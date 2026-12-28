-- 好友就是互相关注的人，不另外存。这里存每个人自己的两个选择，没有记录就是都没打开
CREATE TABLE `user_privacy` (
  `user_id` bigint NOT NULL,
  `friends_only` tinyint(1) NOT NULL DEFAULT 0 COMMENT '只收好友的私信',
  `show_online` tinyint(1) NOT NULL DEFAULT 0 COMMENT '让好友看到我在不在线',
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 关注话题
CREATE TABLE `topic_follow` (
  `user_id` bigint NOT NULL,
  `topic_id` bigint NOT NULL,
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`, `topic_id`),
  KEY `idx_topic` (`topic_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 自己申请的令牌，给命令行工具和 agent 用。只存哈希，原文只在创建时出现一次
CREATE TABLE `access_token` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `name` varchar(30) NOT NULL COMMENT '也会写在它代发的内容旁边',
  `token_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'SHA-256',
  `hint` char(4) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '最后四位，方便认出是哪一个',
  `scopes` varchar(120) NOT NULL COMMENT '见 TokenScopeEnum，逗号隔开',
  `create_time` datetime NOT NULL,
  `expire_time` datetime DEFAULT NULL COMMENT '空的是不过期',
  `last_used_time` datetime DEFAULT NULL,
  `last_used_ip` varchar(45) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_token` (`token_hash`),
  KEY `idx_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 令牌最近替人做了什么，每个只留最近的一些
CREATE TABLE `access_token_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `token_id` bigint NOT NULL,
  `action` varchar(16) NOT NULL COMMENT '见 TokenActionEnum',
  `target_id` bigint DEFAULT NULL,
  `detail` varchar(80) DEFAULT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_token` (`token_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 是哪个令牌代发的，空的是本人发的。令牌删掉以后名字还在
-- 帖子这张表很老，默认是 latin1，新加的列存不了中文，顺便把默认的改过来（已有的列不受影响）
ALTER TABLE `discuss_post` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci,
  ADD COLUMN `via` varchar(30) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL COMMENT '代发的令牌叫什么';
ALTER TABLE `comment` ADD COLUMN `via` varchar(30) DEFAULT NULL COMMENT '代发的令牌叫什么';
ALTER TABLE `private_message` ADD COLUMN `via` varchar(30) DEFAULT NULL COMMENT '代发的令牌叫什么',
  ADD KEY `idx_receiver` (`receiver_id`),
  ADD KEY `idx_pair` (`sender_id`, `receiver_id`);
