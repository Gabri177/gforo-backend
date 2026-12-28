-- 小镇：像素画布。每个月一张，月份换了就自然开新的一张，旧的那一行就是画完的画
CREATE TABLE `pixel_canvas` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `season` char(7) NOT NULL COMMENT '哪个月，2026-12',
  `pixels` varbinary(16384) NOT NULL COMMENT '128×128，一个字节一个点，值是第几种颜色，0 是没画过',
  `version` bigint NOT NULL DEFAULT 0 COMMENT '每动一次加一，网站靠它知道有没有漏掉',
  `painted` bigint NOT NULL DEFAULT 0 COMMENT '一共落了多少笔',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_season` (`season`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 每个点最后是谁画的
CREATE TABLE `pixel` (
  `canvas_id` bigint NOT NULL,
  `spot` smallint NOT NULL COMMENT 'y * 128 + x',
  `user_id` bigint NOT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`canvas_id`, `spot`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 每个人上一次落笔的时间，隔够了才能再画
CREATE TABLE `pixel_painter` (
  `user_id` bigint NOT NULL,
  `last_time` datetime(3) NOT NULL,
  `painted` bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 小镇按时间数回复和表情，没有这两个索引要把整张表翻一遍
ALTER TABLE `comment` ADD KEY `idx_time` (`create_time`, `status`, `post_id`);
ALTER TABLE `reaction` ADD KEY `idx_time` (`create_time`, `kind`);

INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('town:canvas:wipe:any', '擦掉像素画布的一块', '画了不该画的东西时用，会记下来', 'DELETE', '/admin/town/canvas', 1, 1);
INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id` FROM `role` r JOIN `permission` p ON p.`code` = 'town:canvas:wipe:any' WHERE r.`name` IN ('ROLE_ADMIN', 'ROLE_SUPER_ADMIN');
