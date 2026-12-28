-- 连接：一台电脑上的命令行，或者一个 agent。换多少次令牌都是同一条，断了再连、到期再点一次，还是这一条
-- 能做什么、最近什么时候在哪里用过，记在它那一个 access_token 里（connection_id 指回来）。refresh_token 不存，连哈希也没有
CREATE TABLE `app_connection` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `client_id` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'gforo-cli，或者见 connect_client',
  `device_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT '命令行存在那台电脑上的编号，只存哈希。agent 没有',
  `name` varchar(60) NOT NULL COMMENT '电脑或 agent 的名字，常带着真名，只给本人看。别人看到的是 access_token.name',
  `place` varchar(255) DEFAULT NULL COMMENT 'agent 连好以后回到哪里，只有主机名',
  `epoch` int NOT NULL DEFAULT 0 COMMENT '断开以后再连就加一，以前发出去的全都不算了',
  `turn` int NOT NULL DEFAULT 0 COMMENT '刷新过几次。refresh_token 里写着自己是第几次的，见 ConnectionKeys',
  `turn_base` int NOT NULL DEFAULT 0 COMMENT '现在这一对是拿第几次的换来的。给出去还没人用过的话，再拿那一个来，说明上次的回答丢在路上了',
  `turn_void` varchar(255) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT '丢在路上、已经作废的是第几次的，用逗号隔开。再有人拿着来，就是有两个人在用',
  `turn_time` datetime DEFAULT NULL,
  `turn_ip` varchar(45) DEFAULT NULL COMMENT '最近一次是从哪里、哪个程序来刷新的，认同一台电脑上开着的几个窗口用',
  `turn_agent` varchar(60) DEFAULT NULL,
  `create_time` datetime NOT NULL COMMENT '第一次连上',
  `approve_time` datetime NOT NULL COMMENT '本人最近一次点“连上”或“续上”',
  `approve_ip` varchar(45) DEFAULT NULL,
  `warned_for` datetime DEFAULT NULL COMMENT '提醒过的是哪一个到期时间',
  `end_time` datetime DEFAULT NULL,
  `end_reason` varchar(10) DEFAULT NULL COMMENT '见 ConnectionEndEnum，空的是还连着',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_device` (`user_id`, `client_id`, `device_hash`),
  KEY `idx_client` (`client_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 每条连接只有一个令牌，刷新就是换掉里面的哈希。刚换掉的那个再认一小会儿，正在路上的请求才不会失败
ALTER TABLE `access_token`
  ADD COLUMN `connection_id` bigint DEFAULT NULL COMMENT '空的是自己动手建的令牌',
  ADD COLUMN `old_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  ADD COLUMN `old_until` datetime DEFAULT NULL,
  ADD COLUMN `unused` tinyint(1) NOT NULL DEFAULT 0 COMMENT '刷新以后给出去的，还没人用过',
  ADD COLUMN `window_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT '同一台电脑上另外开着的窗口用的，和上面那个分开',
  ADD COLUMN `window_time` datetime DEFAULT NULL COMMENT '最近一次给另外的窗口是什么时候，也给本人看',
  ADD COLUMN `window_until` datetime DEFAULT NULL,
  ADD UNIQUE KEY `uk_connection` (`connection_id`),
  ADD KEY `idx_old` (`old_hash`),
  ADD KEY `idx_window` (`window_hash`);

-- 来连接的程序。自己登记的，编号是我们发的；用网址当编号的，这里存着从那个网址读来的说明
CREATE TABLE `connect_client` (
  `id` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `name` varchar(60) NOT NULL COMMENT '它自己报的，谁都能冒充',
  `redirect_uris` json NOT NULL,
  `create_time` datetime NOT NULL,
  `used_time` datetime NOT NULL COMMENT '最近一次有人用它来授权',
  `fresh_until` datetime DEFAULT NULL COMMENT '过了这个时间要重新去那个网址读，自己登记的是空的',
  PRIMARY KEY (`id`),
  KEY `idx_used` (`used_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 正在等人点“连上”的请求，最多十分钟，过后清掉
CREATE TABLE `connect_request` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `ask_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT '授权页网址里那一串的哈希。命令行的就是给人核对的码',
  `user_code` char(8) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT '给人核对的码，agent 没有',
  `secret_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT 'device_code，或者点了“连上”以后给 agent 的 code',
  `client_id` varchar(255) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `name` varchar(60) NOT NULL,
  `device_hash` char(64) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL,
  `redirect_uri` varchar(500) DEFAULT NULL,
  `state` varchar(1000) DEFAULT NULL,
  `challenge` char(43) CHARACTER SET ascii COLLATE ascii_bin DEFAULT NULL COMMENT 'PKCE，只收 S256',
  `scopes` varchar(120) DEFAULT NULL COMMENT '等的时候是对方想要的，点过以后是本人答应的',
  `ip` varchar(45) DEFAULT NULL COMMENT '从哪里来问的',
  `status` varchar(10) NOT NULL DEFAULT 'WAITING' COMMENT '见 ConnectRequestEnum',
  `user_id` bigint DEFAULT NULL COMMENT '谁点的',
  `connection_id` bigint DEFAULT NULL COMMENT '接着用原来的哪一条；用掉以后是连成了哪一条',
  `poll_time` datetime(3) DEFAULT NULL,
  `poll_seconds` int NOT NULL DEFAULT 3 COMMENT '问得太快就加长',
  `create_time` datetime NOT NULL,
  `expire_time` datetime NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_ask` (`ask_hash`),
  UNIQUE KEY `uk_secret` (`secret_hash`),
  KEY `idx_user` (`user_id`),
  KEY `idx_expire` (`expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 多久要重新点一次，只有站长可以改
INSERT IGNORE INTO `permission` (`code`, `name`, `description`, `method`, `url_pattern`, `status`, `level`)
VALUES ('system:connect:any', '管理连接', '设置命令行和 agent 多久要重新确认一次', 'PUT', '/admin/settings/connect', 1, 0);

INSERT IGNORE INTO `role_permission` (`role_id`, `permission_id`)
SELECT r.`id`, p.`id`
FROM `role` r JOIN `permission` p ON p.`code` = 'system:connect:any'
WHERE r.`name` = 'ROLE_SUPER_ADMIN';
