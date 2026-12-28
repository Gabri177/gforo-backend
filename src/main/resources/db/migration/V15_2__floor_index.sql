-- 翻一个帖子的楼层：以前每翻一页都要把整个帖子的回复读一遍再排序，现在按顺序直接取那一页。
-- 数每个板块有多少回复时，也不用再看每条回复的正文
ALTER TABLE comment
    DROP INDEX index_entity_id,
    ADD INDEX idx_entity_floor (entity_id, entity_type, create_time, id, status, user_id),
    DROP INDEX idx_post_time,
    ADD INDEX idx_post_time (post_id, create_time, status);
