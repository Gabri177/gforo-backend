-- 聊天列表和未读红点：哪些聊天里有我没看的，不用翻遍整段聊天
ALTER TABLE `private_message` ADD INDEX `idx_unread` (`receiver_id`, `is_read`, `session_id`), DROP INDEX `idx_receiver`;
