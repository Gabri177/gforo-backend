-- 公告可以带上指定的帖子，也可以排先后
ALTER TABLE `carousel`
  ADD COLUMN `open_post` tinyint(1) NOT NULL DEFAULT 0 COMMENT '点公告直接打开第一个帖子',
  ADD COLUMN `sort_order` int NOT NULL DEFAULT 0 COMMENT '小的排前面';

-- 已有的公告保持原来的先后，新加的排到最前面
UPDATE `carousel` SET `sort_order` = `id`;

CREATE TABLE `carousel_post` (
  `carousel_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  `sort_order` int NOT NULL,
  PRIMARY KEY (`carousel_id`, `post_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
