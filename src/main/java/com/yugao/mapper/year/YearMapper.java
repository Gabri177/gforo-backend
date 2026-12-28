package com.yugao.mapper.year;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;
import java.util.Date;
import java.util.List;

/**
 * 年度报告要的几个数。from 和 to 是这一年开始和结束的那一刻（秒），时区在外面算好，和数据库设成哪个时区无关。
 * discuss_post.user_id 是文字列，所以按文字来比。
 */
@Mapper
public interface YearMapper {

    /** 半小时一格。kind 是 POST 或 REPLY，chars 是写了多少字 */
    record Slot(String kind, Long slot, Integer times, Long chars) {}

    record Count(Integer year, Integer times) {}

    record BoardCount(Long id, String name, Integer times) {}

    record Post(Long id, String title, Date createTime, Integer replies) {}

    record Talk(Long userId, Integer times) {}

    record Badge(Long id, String name, String iconUrl, String effect, String conditionType) {}

    String MY_POSTS = " FROM discuss_post p JOIN board b ON b.id = p.board_id WHERE p.user_id = CAST(#{user} AS CHAR) AND p.status <> 0 " +
            "AND p.create_time >= FROM_UNIXTIME(#{from}) AND p.create_time < FROM_UNIXTIME(#{to}) ";
    String MY_REPLIES = " FROM comment c JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id WHERE c.user_id = #{user} AND c.status <> 0 " +
            "AND c.create_time >= FROM_UNIXTIME(#{from}) AND c.create_time < FROM_UNIXTIME(#{to}) ";
    /** 匿名板块里做的事只算个数，不说是哪个帖子、在哪个板块、和谁 */
    String IN_THE_OPEN = " AND b.anonymous = 0 AND b.status = 1 AND p.status <> 0 ";

    /** 每年发帖和回复了多少。offset 像 +08:00 */
    @Select("""
    SELECT year, COUNT(*) AS times FROM (
      SELECT YEAR(CONVERT_TZ(create_time, @@session.time_zone, #{offset})) AS year FROM discuss_post WHERE user_id = CAST(#{user} AS CHAR) AND status <> 0
      UNION ALL SELECT YEAR(CONVERT_TZ(create_time, @@session.time_zone, #{offset})) FROM comment WHERE user_id = #{user} AND status <> 0
    ) mine WHERE year IS NOT NULL GROUP BY year ORDER BY year DESC
    """)
    List<Count> years(@Param("user") Long user, @Param("offset") String offset);

    /** junk 是不算字的：图片、网址和排版符号 */
    @Select("SELECT kind, slot, COUNT(*) AS times, IFNULL(SUM(chars), 0) AS chars FROM (" +
            "SELECT 'POST' AS kind, FLOOR(UNIX_TIMESTAMP(p.create_time) / 1800) AS slot, CHAR_LENGTH(IFNULL(p.title, '')) + CHAR_LENGTH(REGEXP_REPLACE(IFNULL(p.content, ''), #{junk}, '')) AS chars" +
            " FROM discuss_post p WHERE p.user_id = CAST(#{user} AS CHAR) AND p.status <> 0 AND p.create_time >= FROM_UNIXTIME(#{from}) AND p.create_time < FROM_UNIXTIME(#{to})" +
            " UNION ALL SELECT 'REPLY', FLOOR(UNIX_TIMESTAMP(c.create_time) / 1800), CHAR_LENGTH(REGEXP_REPLACE(IFNULL(c.content, ''), #{junk}, ''))" +
            " FROM comment c WHERE c.user_id = #{user} AND c.status <> 0 AND c.create_time >= FROM_UNIXTIME(#{from}) AND c.create_time < FROM_UNIXTIME(#{to})" +
            ") mine GROUP BY kind, slot")
    List<Slot> slots(@Param("user") Long user, @Param("from") long from, @Param("to") long to, @Param("junk") String junk);

    /** 赞存在 Redis 里，不知道是什么时候点的；每次被赞、被取消都会加减经验，那里有时间 */
    @Select("SELECT IFNULL(SUM(change_value), 0) FROM user_exp_log WHERE user_id = #{user} AND create_time >= FROM_UNIXTIME(#{from}) AND create_time < FROM_UNIXTIME(#{to}) " +
            "AND reason IN ('被点赞帖子', '被取消点赞帖子', '被点赞评论', '被取消点赞评论')")
    int likes(@Param("user") Long user, @Param("from") long from, @Param("to") long to);

    @Select("SELECT id, name, COUNT(*) AS times FROM (" +
            "SELECT b.id, b.name" + MY_POSTS + IN_THE_OPEN + "UNION ALL SELECT b.id, b.name" + MY_REPLIES + IN_THE_OPEN +
            ") mine GROUP BY id, name ORDER BY times DESC, id LIMIT 1")
    BoardCount board(@Param("user") Long user, @Param("from") long from, @Param("to") long to);

    /** 这一年公开发的帖子，早的在前。replies 不算自己回的 */
    @Select("SELECT p.id, p.title, p.create_time, (SELECT COUNT(*) FROM comment r WHERE r.post_id = p.id AND r.status <> 0 AND r.user_id <> #{user}) AS replies" +
            MY_POSTS + IN_THE_OPEN + "ORDER BY p.create_time, p.id LIMIT 2000")
    List<Post> posts(@Param("user") Long user, @Param("from") long from, @Param("to") long to);

    @Select("SELECT day FROM brick_log WHERE user_id = #{user} AND reason = 'CHECK_IN' AND day BETWEEN #{from} AND #{to} ORDER BY day")
    List<LocalDate> checkIns(@Param("user") Long user, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** 我回别人的、别人回我的，加起来最多的那个人。注销了的、有一方拉黑了的不算 */
    @Select("SELECT other AS user_id, COUNT(*) AS times FROM (" +
            "SELECT CASE WHEN c.target_id > 0 THEN c.target_id WHEN c.entity_type = 2 THEN f.user_id ELSE CAST(p.user_id AS UNSIGNED) END AS other" +
            " FROM comment c JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id LEFT JOIN comment f ON c.entity_type = 2 AND f.id = c.entity_id" +
            " WHERE c.user_id = #{user} AND c.status <> 0 AND c.create_time >= FROM_UNIXTIME(#{from}) AND c.create_time < FROM_UNIXTIME(#{to})" + IN_THE_OPEN +
            " UNION ALL SELECT c.user_id FROM comment c JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id" +
            " WHERE c.entity_type IN (0, 1) AND IFNULL(c.target_id, 0) = 0 AND p.user_id = CAST(#{user} AS CHAR) AND c.status <> 0" +
            " AND c.create_time >= FROM_UNIXTIME(#{from}) AND c.create_time < FROM_UNIXTIME(#{to})" + IN_THE_OPEN +
            " UNION ALL SELECT c.user_id FROM comment f JOIN comment c ON c.entity_type = 2 AND c.entity_id = f.id JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id" +
            " WHERE f.user_id = #{user} AND IFNULL(c.target_id, 0) IN (0, #{user}) AND c.status <> 0" +
            " AND c.create_time >= FROM_UNIXTIME(#{from}) AND c.create_time < FROM_UNIXTIME(#{to})" + IN_THE_OPEN +
            ") talks JOIN user u ON u.id = other AND u.status <> 0 WHERE other <> #{user}" +
            " AND NOT EXISTS (SELECT 1 FROM user_block k WHERE (k.user_id = #{user} AND k.blocked_id = other) OR (k.user_id = other AND k.blocked_id = #{user}))" +
            " GROUP BY other ORDER BY times DESC, other LIMIT 1")
    Talk talk(@Param("user") Long user, @Param("from") long from, @Param("to") long to);

    @Select("""
    SELECT t.id, t.name, t.icon_url, t.effect, t.condition_type FROM user_title ut JOIN title t ON t.id = ut.title_id
    WHERE ut.user_id = #{user} AND ut.gain_time >= FROM_UNIXTIME(#{from}) AND ut.gain_time < FROM_UNIXTIME(#{to})
    ORDER BY t.condition_type = 'exp', IF(t.condition_type = 'exp', -t.condition_value, 0), ut.gain_time DESC
    """)
    List<Badge> badges(@Param("user") Long user, @Param("from") long from, @Param("to") long to);
}
