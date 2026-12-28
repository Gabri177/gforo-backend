-- 命令行和 agent 看到哪儿了。断开以后再来，从这里接着给，换了会话、换了后端都一样
-- 五个数就是实时连接里每个事件带着的那个位置，见 OpenEvents.Place
CREATE TABLE `open_bookmark` (
  `owner` varchar(24) CHARACTER SET ascii COLLATE ascii_bin NOT NULL COMMENT 'c:连接编号；自己动手建的令牌是 t:令牌编号',
  `notice_time` bigint NOT NULL COMMENT '毫秒',
  `notice_id` bigint NOT NULL,
  `message_id` bigint NOT NULL,
  `post_id` bigint NOT NULL,
  `reply_id` bigint NOT NULL,
  `update_time` datetime NOT NULL,
  PRIMARY KEY (`owner`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
