-- 搜帖子改用 MySQL 自带的全文索引，不再单独开一个 Elasticsearch。
-- ngram 按每两个字切开，中文不用分词，见 PostSearch。
-- user_id 原来是文字，按作者查帖子时用不上索引，顺便改成和别的表一样的数字。
-- 这一句会把整张表重写一遍：6 万篇要十几秒到一分半钟（看机器忙不忙），再多就按这个往上算。这期间不能发帖，请挑人少的时候升级。

-- 默认会把含有 a、i、to、the 这些的都跳过，那样英文就搜不到了
SET SESSION innodb_ft_enable_stopword = OFF;

ALTER TABLE discuss_post
    MODIFY user_id bigint DEFAULT NULL,
    DROP INDEX index_user_id,
    ADD INDEX idx_user_time (user_id, create_time, id),
    -- 多带上 status，数一个板块有多少帖子时不用再看正文
    DROP INDEX idx_board_last_reply,
    ADD INDEX idx_board_last_reply (board_id, last_reply_time, id, status),
    ADD FULLTEXT INDEX ft_title_content (title, content) WITH PARSER ngram;

SET SESSION innodb_ft_enable_stopword = ON;
