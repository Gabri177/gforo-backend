-- 后台办过的事。同一件不会办两次，比如不会加两次经验、发两条一样的通知，见 Once。留 7 天
CREATE TABLE event_done
(
    event_id  varchar(40) NOT NULL PRIMARY KEY,
    done_time timestamp   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_done_time (done_time)
);
