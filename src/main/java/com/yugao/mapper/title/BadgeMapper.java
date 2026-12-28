package com.yugao.mapper.title;

import org.apache.ibatis.annotations.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/** 自动徽章要数的几样，匿名板块里的不算：徽章是公开的。discuss_post.user_id 是文字列，所以按文字来比。 */
@Mapper
public interface BadgeMapper {

    String OPEN_POST = " AND board_id NOT IN (SELECT id FROM board WHERE anonymous = 1)";
    String OPEN_REPLY = " AND NOT EXISTS (SELECT 1 FROM discuss_post p JOIN board b ON b.id = p.board_id AND b.anonymous = 1 WHERE p.id = comment.post_id)";

    /** 昨天或今天签过的才算还连着 */
    @Select("SELECT IFNULL(MAX(check_in_streak), 0) FROM brick_account WHERE user_id = #{user} AND check_in_date >= #{since}")
    int streak(@Param("user") Long user, @Param("since") LocalDate since);

    @Select("SELECT user_id FROM brick_account WHERE check_in_streak >= #{value}")
    List<Long> streakOf(@Param("value") int value);

    @Select("SELECT COUNT(*) FROM discuss_post WHERE user_id = CAST(#{user} AS CHAR) AND status <> 0 AND type IN (2, 3)" + OPEN_POST)
    int featured(@Param("user") Long user);

    @Select("SELECT CAST(user_id AS UNSIGNED) FROM discuss_post WHERE status <> 0 AND type IN (2, 3)" + OPEN_POST + " GROUP BY user_id HAVING COUNT(*) >= #{value}")
    List<Long> featuredOf(@Param("value") int value);

    @Select("SELECT COUNT(*) FROM discuss_post WHERE user_id = CAST(#{user} AS CHAR) AND status <> 0" + OPEN_POST)
    int posts(@Param("user") Long user);

    @Select("SELECT CAST(user_id AS UNSIGNED) FROM discuss_post WHERE status <> 0" + OPEN_POST + " GROUP BY user_id HAVING COUNT(*) >= #{value}")
    List<Long> postsOf(@Param("value") int value);

    @Select("SELECT COUNT(*) FROM comment WHERE user_id = #{user} AND status <> 0" + OPEN_REPLY)
    int comments(@Param("user") Long user);

    @Select("SELECT user_id FROM comment WHERE status <> 0" + OPEN_REPLY + " GROUP BY user_id HAVING COUNT(*) >= #{value}")
    List<Long> commentsOf(@Param("value") int value);

    @Insert("""
    <script>
    INSERT IGNORE INTO user_title (user_id, title_id, gain_time)
    SELECT id, #{title}, #{now} FROM user WHERE status &lt;&gt; 0 AND id IN
    <foreach collection="users" item="id" open="(" separator="," close=")">#{id}</foreach>
    </script>
    """)
    int grantAll(@Param("title") Long title, @Param("users") Collection<Long> users, @Param("now") LocalDateTime now);
}
