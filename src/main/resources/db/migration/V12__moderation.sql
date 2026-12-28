-- 管理员删掉的内容可以恢复：记下是谁、什么时候删的。作者自己删的不记，别人也就恢复不了
ALTER TABLE `discuss_post`
  ADD COLUMN `delete_time` datetime DEFAULT NULL COMMENT '管理员删的才有',
  ADD COLUMN `delete_by` bigint DEFAULT NULL,
  ADD COLUMN `locked` tinyint(1) NOT NULL DEFAULT 0 COMMENT '锁上以后不能再回复',
  ADD KEY `idx_delete_time` (`delete_time`);

ALTER TABLE `comment`
  ADD COLUMN `delete_time` datetime DEFAULT NULL COMMENT '管理员删的才有',
  ADD COLUMN `delete_by` bigint DEFAULT NULL,
  ADD KEY `idx_delete_time` (`delete_time`);

-- 限时禁言。到时间就自动不算了，不用谁来解除
CREATE TABLE `user_mute` (
  `user_id` bigint NOT NULL,
  `until_time` datetime NOT NULL,
  `reason` varchar(200) NOT NULL DEFAULT '',
  `operator_id` bigint NOT NULL,
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 管理员做过什么。只往里加，没有修改和删除的入口
CREATE TABLE `admin_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `actor_id` bigint NOT NULL,
  `action` varchar(32) NOT NULL COMMENT '见 AdminActionEnum',
  `kind` varchar(16) NOT NULL COMMENT '内容、用户、设置，筛选用',
  `target_type` varchar(16) DEFAULT NULL,
  `target_id` bigint DEFAULT NULL,
  `target_name` varchar(200) DEFAULT NULL COMMENT '当时叫什么，以后改名、删掉了也看得懂',
  `detail` varchar(2000) DEFAULT NULL COMMENT 'JSON，由前端按界面语言显示',
  `create_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_actor` (`actor_id`, `id`),
  KEY `idx_kind` (`kind`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('log:info:any', '看管理员操作记录', '看谁在什么时候做了什么', 'GET', '/admin/log', 1, 1),
       ('user:mute:any', '禁言用户', '在一段时间里不让对方发言', 'PUT', '/admin/user/mute/*', 1, 1),
       ('post:lock:any', '锁任意帖子', '锁上以后不能再回复', 'PUT', '/admin/post/lock/*', 1, 1),
       ('post:lock:board', '锁自己板块的帖子', '锁上以后不能再回复', 'PUT', '/admin/post/lock/*', 1, 2);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` IN ('log:info:any', 'user:mute:any', 'post:lock:any')
WHERE r.`name` IN ('ROLE_ADMIN', 'ROLE_SUPER_ADMIN');

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'post:lock:board'
WHERE r.`name` = 'ROLE_BOARD';
