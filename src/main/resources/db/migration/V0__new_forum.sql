-- 一个全新的论坛：表、角色、权限和自带的等级，再加三个板块。没有任何用户，第一个管理员由 FirstAdmin 创建。
-- 只有空的数据库才会跑这一份。已经有数据的，Flyway 会从 V1 接着升级。

CREATE TABLE `board` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) NOT NULL COMMENT '板块名称',
  `description` varchar(255) DEFAULT NULL COMMENT '板块介绍',
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `status` int DEFAULT '0' COMMENT '见 StatusEnum，1 是正常',
  `icon_url` varchar(255) DEFAULT NULL COMMENT '板块图标URL',
  PRIMARY KEY (`id`),
  UNIQUE KEY `name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `board_poster` (
  `user_id` bigint NOT NULL,
  `board_id` bigint NOT NULL,
  PRIMARY KEY (`user_id`,`board_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `carousel` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `image_url` varchar(255) COLLATE utf8mb4_unicode_ci NOT NULL,
  `title` varchar(100) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `description` varchar(500) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `target_url` varchar(255) COLLATE utf8mb4_unicode_ci DEFAULT NULL,
  `created_at` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` timestamp NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE `comment` (
  `id` int NOT NULL AUTO_INCREMENT,
  `user_id` int DEFAULT NULL,
  `entity_type` int DEFAULT NULL,
  `entity_id` int DEFAULT NULL,
  `target_id` int DEFAULT NULL,
  `content` mediumtext COLLATE utf8mb4_general_ci,
  `status` int DEFAULT NULL,
  `create_time` timestamp NULL DEFAULT NULL,
  `post_id` int DEFAULT '0' COMMENT '父评论ID，0表示一级评论',
  PRIMARY KEY (`id`),
  KEY `index_user_id` (`user_id`),
  KEY `index_entity_id` (`entity_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `discuss_post` (
  `id` int NOT NULL AUTO_INCREMENT,
  `user_id` varchar(45) DEFAULT NULL,
  `title` varchar(100) DEFAULT NULL,
  `content` text,
  `type` int DEFAULT NULL COMMENT '0-普通；1-置顶；',
  `status` int DEFAULT NULL,
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  `score` double DEFAULT NULL,
  `board_id` bigint NOT NULL DEFAULT '0' COMMENT '所属板块ID',
  PRIMARY KEY (`id`),
  KEY `index_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `notification` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `sender_id` bigint DEFAULT NULL,
  `type` int NOT NULL DEFAULT '0',
  `target_id` bigint DEFAULT NULL,
  `status` int NOT NULL DEFAULT '0',
  `content` text,
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `title` varchar(50) DEFAULT NULL,
  `entity_id` int DEFAULT NULL,
  `entity_type` int DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通知事件表';

CREATE TABLE `notification_read` (
  `notification_id` bigint NOT NULL,
  `user_id` bigint NOT NULL,
  `read_time` datetime DEFAULT NULL,
  PRIMARY KEY (`notification_id`,`user_id`),
  KEY `user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户通知读取状态表';

CREATE TABLE `permission` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `code` varchar(100) NOT NULL COMMENT '权限标识，如 post:delete_any',
  `name` varchar(50) NOT NULL COMMENT '展示名，如 删除任意帖子',
  `description` varchar(255) DEFAULT NULL,
  `method` varchar(10) DEFAULT NULL,
  `url_pattern` varchar(200) DEFAULT NULL,
  `status` tinyint DEFAULT '1',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `level` int DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `code` (`code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `private_chat_session` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user1_id` bigint NOT NULL,
  `user2_id` bigint NOT NULL,
  `user_small_id` bigint NOT NULL,
  `user_large_id` bigint NOT NULL,
  `last_active_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_user_pair` (`user_small_id`,`user_large_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `private_message` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `session_id` bigint NOT NULL,
  `sender_id` bigint NOT NULL,
  `receiver_id` bigint NOT NULL,
  `content` text NOT NULL,
  `is_read` tinyint(1) DEFAULT '0',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `session_id` (`session_id`),
  CONSTRAINT `private_message_ibfk_1` FOREIGN KEY (`session_id`) REFERENCES `private_chat_session` (`id`) ON DELETE CASCADE ON UPDATE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `report` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '举报记录主键',
  `reporter_id` bigint NOT NULL COMMENT '举报人用户ID',
  `target_type` tinyint NOT NULL COMMENT '举报对象类型（post/comment）',
  `target_id` bigint NOT NULL COMMENT '被举报对象的ID',
  `reason` text COMMENT '举报详细说明',
  `status` tinyint NOT NULL DEFAULT '0' COMMENT '举报状态（0待处理，1已处理，2驳回）',
  `handler_id` bigint DEFAULT NULL COMMENT '处理人ID',
  `handle_note` text COMMENT '处理备注',
  `create_time` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '举报时间',
  `update_time` datetime DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间/处理时间',
  PRIMARY KEY (`id`),
  KEY `idx_reporter` (`reporter_id`),
  KEY `idx_target` (`target_type`,`target_id`),
  KEY `idx_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户举报信息表';

CREATE TABLE `role` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(50) NOT NULL COMMENT '角色编码，如 ROLE_ADMIN',
  `description` varchar(100) DEFAULT NULL COMMENT '角色描述，如 超级管理员',
  `status` tinyint DEFAULT '1',
  `create_time` datetime DEFAULT CURRENT_TIMESTAMP,
  `level` int DEFAULT '0',
  `buildin` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `name` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `role_permission` (
  `role_id` bigint NOT NULL,
  `permission_id` bigint NOT NULL,
  PRIMARY KEY (`role_id`,`permission_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `title` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(100) NOT NULL,
  `description` text,
  `condition_type` varchar(50) DEFAULT NULL,
  `condition_value` int DEFAULT NULL,
  `icon_url` varchar(200) DEFAULT NULL,
  `buildin` tinyint NOT NULL DEFAULT '0',
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user` (
  `id` int NOT NULL AUTO_INCREMENT,
  `username` varchar(50) COLLATE utf8mb4_general_ci NOT NULL,
  `password` varchar(100) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `email` varchar(100) COLLATE utf8mb4_general_ci NOT NULL,
  `type` int DEFAULT NULL COMMENT '0-普通用户；1-超级管理员；2-版主；',
  `status` int DEFAULT NULL COMMENT '见 StatusEnum，1 是正常',
  `header_url` varchar(200) COLLATE utf8mb4_general_ci DEFAULT NULL,
  `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `bio` mediumtext COLLATE utf8mb4_general_ci,
  `nickname` varchar(255) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '用户昵称',
  `last_username_update_time` timestamp NULL DEFAULT NULL COMMENT '最后一次修改用户名时间',
  `last_email_update_time` timestamp NULL DEFAULT NULL COMMENT '最后一次修改邮箱时间',
  `update_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  `exp_points` int NOT NULL DEFAULT '0',
  `title_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_username` (`username`),
  UNIQUE KEY `uniq_email` (`email`),
  KEY `index_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `user_activity_stats` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `stat_date` date DEFAULT NULL,
  `stat_month` varchar(7) DEFAULT NULL,
  `active_user_count` int NOT NULL,
  `type` enum('DAY','MONTH') NOT NULL,
  `created_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_chat_session` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `session_id` bigint NOT NULL,
  `other_user_id` bigint NOT NULL,
  `last_active_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uniq_user_session` (`user_id`,`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_exp_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `change_value` int NOT NULL,
  `reason` varchar(100) NOT NULL,
  `related_type` int DEFAULT NULL,
  `related_id` bigint DEFAULT NULL,
  `create_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_permission_override` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `permission_id` bigint NOT NULL,
  `is_allowed` tinyint(1) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `user_id` (`user_id`,`permission_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_role` (
  `user_id` bigint NOT NULL,
  `role_id` bigint NOT NULL,
  PRIMARY KEY (`user_id`,`role_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_title` (
  `user_id` bigint NOT NULL,
  `title_id` bigint NOT NULL,
  `gain_time` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`user_id`,`title_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_tokens` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `access_token` varchar(512) NOT NULL,
  `refresh_token` varchar(512) NOT NULL,
  `expires_at` datetime NOT NULL,
  `created_at` timestamp NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO `role` (`id`, `name`, `description`, `status`, `level`, `buildin`) VALUES
  (1, 'ROLE_USER', 'Normal User', 1, 3, 1),
  (2, 'ROLE_BOARD', 'Board Poster', 1, 2, 1),
  (3, 'ROLE_ADMIN', 'Administrator', 1, 1, 1),
  (4, 'ROLE_SUPER_ADMIN', 'super admin', 1, 0, 1);

INSERT INTO `permission` (`id`, `code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`) VALUES
  (1, 'user:logout:any', '强制用户下线', '管理员强制指定用户退出登录', 'DELETE', '/admin/user/logout/{userId}', 1, 0),
  (2, 'comment:publish:topost', '回复帖子', '对帖子发表评论', 'POST', '/comment/topost', 1, 3),
  (3, 'comment:publish:tocomment', '回复评论', '对评论进行回复或@他人', 'POST', '/comment/tocomment', 1, 3),
  (4, 'comment:delete:own', '删除自己评论', '删除自己发布的评论', 'DELETE', '/comment/{id}', 1, 3),
  (5, 'comment:update:own', '修改自己评论', '修改自己发布的评论', 'PUT', '/comment/update', 1, 3),
  (6, 'comment:info:board', '查看板块评论', '贴主查看本板块下所有评论', 'GET', '/admin/comment/info/{boardId}', 1, 2),
  (7, 'comment:info:any', '查看所有评论', '管理员查看所有评论', 'GET', '/admin/comment/info/{boardId}', 1, 1),
  (8, 'comment:delete:board', '删除板块评论', '贴主删除本板块下的评论', 'DELETE', '/admin/comment/{id}', 1, 2),
  (9, 'comment:delete:any', '删除任意评论', '管理员删除任意评论', 'DELETE', '/admin/comment/{id}', 1, 1),
  (10, 'post:publish', '发布帖子', '创建新帖子', 'POST', '/post/publish', 1, 3),
  (11, 'post:delete:own', '删除自己帖子', '删除自己发布的帖子', 'DELETE', '/post/{id}', 1, 3),
  (12, 'post:update:own', '修改自己帖子', '修改自己发布的帖子', 'PUT', '/post/update', 1, 3),
  (15, 'post:delete:board', '删除板块帖子', '贴主删除本板块帖子', 'DELETE', '/admin/post/{id}', 1, 2),
  (16, 'post:delete:any', '删除任意帖子', '管理员删除任意帖子', 'DELETE', '/admin/post/{id}', 1, 1),
  (17, 'user:info:own', '查看用户信息', '用户查看自己信息或公开信息', 'GET', '/user/info', 1, 3),
  (18, 'user:password:change:own', '修改自己密码', '用户修改自己的登录密码', 'PUT', '/user/change-password', 1, 3),
  (19, 'user:password:change:any', '修改任意用户密码', '管理员修改任意用户密码', 'PUT', '/admin/user/change-password/{userId}', 1, 0),
  (20, 'user:info:any', '查看任意用户信息', '管理员产看任意用户信息, 前端根据这个确定是否显示管理员菜单', 'GET', '/admin/user/info/{id}', 1, 1),
  (21, 'user:activate:any', '启用任意用户', '管理员启用任意用户账户', 'PUT', '/admin/user/activate/{userId}', 1, 1),
  (22, 'user:disable:any', '禁用任意用户', '管理员禁用任意用户账户', 'PUT', '/admin/user/disable/{userId}', 1, 1),
  (23, 'user:delete:any', '删除任意用户', '管理员删除任意用户账户', 'DELETE', '/admin/user/delete/{userId}', 1, 0),
  (25, 'user:username-change:own', '修改用户名', '修改自己用户名', 'PUT', '/user/change-username', 1, 3),
  (26, 'user:update-info:own', '修改基础信息', '修改自己基础信息', 'PUT', '/user/info', 1, 3),
  (67, 'post:change-type:board', '版主加精或者置顶', '板主加精或者指定帖子', 'PUT', '/post/change-type', 1, 2),
  (68, 'post:change-type:any', '管理员加精或者置顶', '管理员加精或者指定帖子', 'PUT', '/post/change-type', 1, 1),
  (69, 'like:post', '点赞帖子', '点赞帖子的权利', 'POST', '/like/post/{postId}', 1, 3),
  (70, 'like:comment', '点赞评论', '点赞评论的权利', 'POST', '/like/comment/{commentId}', 1, 3),
  (71, 'notification:all:own', '获取自己所有通知', '用户可以读取自己所有通知', 'GET', '/notification', 1, 3),
  (72, 'notification:unread:own', '获取自己未读通知', '用户可以读取所有未读通知', 'GET', '/notification/unread', 1, 3),
  (73, 'notification:read:own', '获取自己已读通知', '用户可以读取所有已读通知', 'GET', '/notification/read', 1, 3),
  (74, 'notification:mark-read-all:own', '标记所有为已读', '可以标记除了系统通知外的所有通知为已读', 'PUT', '/notification', 1, 3),
  (75, 'notification:mark-read-system:own', '标记系统通知已读', '标记系统通知为已读', 'PUT', '/notification/{id}', 1, 3),
  (76, 'statistics:weekly-activity', '周活跃统计', '获取周活跃统计表格数据', 'GET', '/statistics/weekly-activity', 1, 3),
  (77, 'statistics:monthly-registration', '月注册统计', '获取月注册统计表格数据', 'GET', '/statistics/monthly-registration', 1, 3),
  (78, 'user:comments', '查看自己的评论', '查看自己的所有评论', 'GET', '/user/comments', 1, 3),
  (79, 'user:posts', '查看自己或其他用户的帖子', '查看自己或其他用户的所有帖子', 'GET', '/user/posts', 1, 3),
  (80, 'sys-notification:info:any', '获取系统通知', '获取系统通知的权利', 'GET', '/admin/notification', 1, 1),
  (81, 'sys-notification:publish:any', '发布系统通知', '发布系统通知的权利', 'POST', '/admin/notification', 1, 1),
  (82, 'sys-notification:modify:any', '修改系统通知', '修改系统通知的权利', 'PUT', '/admin/notification', 1, 1),
  (83, 'sys-notification:delete:any', '删除系统通知', '删除系统通知的权利', 'DELETE', '/admin/notification/{id}', 1, 1),
  (84, 'permission:role-detail:any', '获取角色与权限信息', '只会显示权限比自己低的角色信息', 'GET', '/permission/role-detail', 1, 1),
  (85, 'permission:update-user-role:any', '给用户分配角色', '可以给同个用户分配多个角色', 'PUT', '/permission/user-role', 1, 1),
  (86, 'permission:update-role-permission:any', '改变角色的权限', '改变角色和权限的对应关系', 'PUT', '/permission/role-permission', 1, 1),
  (87, 'permission:add-role-permission:any', '添加新角色', '添加新的角色以及其对应的权限关系', 'POST', '/permission/role-permission', 1, 1),
  (88, 'permission:delete-role:any', '删除角色', '删除角色', 'DELETE', '/permission/role/{id}', 1, 1),
  (89, 'carousel:add:any', '添加轮播图', '增加新的轮播图', 'POST', '/layout/carousel', 1, 0),
  (90, 'carousel:update:any', '修改轮播图', '修改轮播图', 'PUT', '/layout/carousel', 1, 0),
  (91, 'carousel:delete:any', '删除轮播图', '删除轮播图', 'DELETE', '/layout/carousel/{id}', 1, 0),
  (92, 'board:detail:any', '查看板块详情', '管理员获取人板块详细信息', 'GET', '/board/detail', 1, 1),
  (93, 'board:update:any', '更新板块', '管理员更改板块信息', 'PUT', '/board/update', 1, 1),
  (94, 'board:add:any', '添加板块', '管理员添加板块', 'POST', '/board/add', 1, 1),
  (95, 'chat:sessions:own', '获取聊天列表', '用户获取所有聊天会话列表', 'GET', '/chat/sessions', 1, 3),
  (96, 'chat:session-message:own', '获取聊天信息', '点击对应会话获取该会话的聊天记录', 'GET', '/chat/session/{sessionId}', 1, 3),
  (97, 'chat:session-init:own', '建立聊天', '建立新的聊天会话', 'POST', '/chat/init/{targetUserId}', 1, 3),
  (98, 'chat:session-delete:own', '删除聊天', '删除聊天会话', 'DELETE', '/chat/session/{sessionId}', 1, 3),
  (99, 'report:submit:own', '提交举报', '用户提交举报', 'POST', '/report/submit', 1, 3),
  (100, 'report:info:any', '获取所有举报信息', '管理员获取所有举报信息', 'GET', '/report/all', 1, 1),
  (101, 'report:handle:any', '处理任何举报', '管理员处理任何举报', 'PUT', '/report/handle', 1, 1),
  (102, 'title:list:own', '获取取得的称号列表', '用户获取取得的称号列表', 'GET', '/title/my', 1, 3),
  (103, 'title:update:own', '更改展示的称号', '用户更改自己的称号', 'PUT', '/title/my/{titleId}', 1, 3),
  (104, 'title:user-info:any', '获取任意用户的称号列表', '管理员查看任意用户的称号列表', 'GET', '/title/user/{userId}', 1, 1),
  (105, 'title:list:any', '获取所有称号列表', '获取当前所有非内置称号列表', 'GET', '/title/list', 1, 1),
  (106, 'title:update:any', '更新称号内容', '更新称号内容', 'PUT', '/title/update', 1, 1),
  (107, 'title:delete:any', '删除称号', '删除非内置的称号', 'DELETE', '/title/{titleId}', 1, 1),
  (108, 'title:grant:any', '授予称号', '授予任意用户称号', 'PUT', '/title/grant/{userId}/{titleId}', 1, 1),
  (109, 'title:add:any', '添加称号', '添加任意的称号', 'POST', '/title/add', 1, 1),
  (110, 'chat:user-search:own', '搜索可聊天用户', '用户搜索可发起私聊的用户', 'GET', '/chat/users', 1, 3),
  (111, 'chat:session-search:own', '搜索聊天记录', '按消息内容搜索当前用户参与的聊天会话', 'GET', '/chat/search', 1, 3);

INSERT INTO `title` (`id`, `name`, `description`, `condition_type`, `condition_value`, `icon_url`, `buildin`) VALUES
  (1, 'Greenhorn', 'A newcomer who just started the journey.', 'exp', 0, NULL, 1),
  (2, 'Explorer', 'Reached 100 EXP. Starting to explore the world.', 'exp', 100, NULL, 1),
  (3, 'Trailblazer', 'Reached 300 EXP. Gaining momentum.', 'exp', 300, NULL, 1),
  (4, 'Veteran', 'Reached 700 EXP. Experienced and steady.', 'exp', 700, NULL, 1),
  (5, 'Expert', 'Reached 1500 EXP. Highly skilled.', 'exp', 1500, NULL, 1),
  (6, 'Master', 'Reached 3000 EXP. Master of the field.', 'exp', 3000, NULL, 1),
  (7, 'Legend', 'Reached 5000 EXP. A legendary existence.', 'exp', 5000, NULL, 1);

-- 哪个角色有哪些权限
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 1, `id` FROM `permission` WHERE `id` IN (2, 3, 4, 5, 10, 11, 12, 17, 18, 25, 26, 69, 70, 71, 72, 73, 74, 75, 78, 79, 80, 95, 96, 97, 98, 99, 102, 103, 110, 111);
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 2, `id` FROM `permission` WHERE `id` IN (2, 3, 4, 5, 6, 8, 10, 11, 12, 15, 17, 18, 25, 26, 67, 69, 70, 71, 72, 73, 74, 75, 78, 79, 80, 95, 96, 97, 98, 99, 102, 103, 110, 111);
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 3, `id` FROM `permission` WHERE `id` IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 16, 17, 18, 19, 20, 21, 22, 23, 25, 26, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79, 80, 81, 82, 83, 84, 85, 86, 87, 88, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111);
INSERT INTO `role_permission` (`role_id`, `permission_id`)
SELECT 4, `id` FROM `permission` WHERE `id` IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 16, 17, 18, 19, 20, 21, 22, 23, 25, 26, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79, 80, 81, 82, 83, 84, 85, 86, 87, 88, 89, 90, 91, 92, 93, 94, 95, 96, 97, 98, 99, 100, 101, 102, 103, 104, 105, 106, 107, 108, 109, 110, 111);

INSERT INTO `board` (`name`, `description`, `status`) VALUES
  ('日常闲聊', '随便聊聊今天的事', 1),
  ('技术交流', '写代码、折腾设备、问问题', 1),
  ('生活分享', '吃的、去的、养的、做的', 1);
