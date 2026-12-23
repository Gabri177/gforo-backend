package com.yugao.config.migration;

import com.yugao.service.business.community.TopicService;
import com.yugao.service.business.community.Topics;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

/** 把以前的帖子和回复里写过的话题也记下来，只在升级时跑一次。 */
@Component
public class V9__Index_topics extends BaseJavaMigration {

    private static final int BATCH = 500;

    @Override
    public void migrate(Context context) throws SQLException {
        Connection db = context.getConnection();
        index(db, 1, "SELECT id, user_id, create_time, title, content FROM discuss_post WHERE id > ? AND status <> 0 ORDER BY id LIMIT " + BATCH);
        index(db, 2, "SELECT id, user_id, create_time, NULL, content FROM comment WHERE id > ? AND status <> 0 ORDER BY id LIMIT " + BATCH);
    }

    private static void index(Connection db, int type, String page) throws SQLException {
        try (PreparedStatement read = db.prepareStatement(page);
             PreparedStatement topic = db.prepareStatement("INSERT IGNORE INTO topic (name, name_key) VALUES (?, ?)");
             PreparedStatement use = db.prepareStatement("INSERT IGNORE INTO topic_use (topic_id, entity_type, entity_id, user_id, create_time) SELECT id, ?, ?, ?, ? FROM topic WHERE name_key = ?")) {
            long last = 0;
            for (int rows = BATCH; rows == BATCH; ) {
                rows = 0;
                read.setLong(1, last);
                try (ResultSet row = read.executeQuery()) {
                    while (row.next()) {
                        rows++;
                        last = row.getLong(1);
                        Timestamp time = row.getTimestamp(3);
                        for (Map.Entry<String, String> found : (type == 1 ? TopicService.of(row.getString(4), row.getString(5)) : Topics.in(row.getString(5))).entrySet()) {
                            topic.setString(1, found.getValue());
                            topic.setString(2, found.getKey());
                            topic.executeUpdate();
                            use.setInt(1, type);
                            use.setLong(2, last);
                            use.setLong(3, row.getLong(2));
                            use.setTimestamp(4, time == null ? Timestamp.from(Instant.EPOCH.plusSeconds(86400)) : time);
                            use.setString(5, found.getKey());
                            use.executeUpdate();
                        }
                    }
                }
            }
        }
    }
}
