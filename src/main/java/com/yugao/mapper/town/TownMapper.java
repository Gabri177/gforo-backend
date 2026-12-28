package com.yugao.mapper.town;

import com.yugao.enums.ReactionKindEnum;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.Date;
import java.util.List;

/** 小镇要的数字。每一样都是一次查完，不按板块一个一个查。 */
@Mapper
public interface TownMapper {

    /** 一个板块从 week 到现在多了多少，其中从 today 起多了多少 */
    record Lately(Long boardId, long week, long today) {}
    record Bricks(Long boardId, long total, long week) {}
    /** 从某个时间起的第几天，那天说了多少句话 */
    record Day(int day, long said) {}
    record Feeling(ReactionKindEnum kind, long count) {}
    record Busiest(Long postId, String title, long replies, long people) {}

    @Select("""
    SELECT board_id, COUNT(*) AS week, CAST(SUM(create_time >= #{today}) AS SIGNED) AS today
    FROM discuss_post WHERE status <> 0 AND create_time >= #{week} GROUP BY board_id
    """)
    List<Lately> posts(@Param("week") Date week, @Param("today") Date today);

    @Select("""
    SELECT p.board_id, COUNT(*) AS week, CAST(SUM(c.create_time >= #{today}) AS SIGNED) AS today
    FROM comment c JOIN discuss_post p ON p.id = c.post_id
    WHERE c.status <> 0 AND p.status <> 0 AND c.create_time >= #{week} GROUP BY p.board_id
    """)
    List<Lately> replies(@Param("week") Date week, @Param("today") Date today);

    /** 在这个板块里送出去的砖，加上当初大家凑出来盖它的 */
    @Select("""
    SELECT board_id, CAST(SUM(total) AS SIGNED) AS total, CAST(SUM(week) AS SIGNED) AS week FROM (
        SELECT p.board_id, SUM(t.amount) AS total, SUM(IF(t.create_time >= #{week}, t.amount, 0)) AS week
        FROM brick_tip t JOIN discuss_post p ON p.id = t.post_id GROUP BY p.board_id
        UNION ALL
        SELECT board_id, raised, 0 FROM board_proposal WHERE board_id IS NOT NULL
    ) spent GROUP BY board_id
    """)
    List<Bricks> bricks(@Param("week") Date week);

    /** 按 from 往后数每 24 小时一天，不靠数据库的时区 */
    @Select("""
    SELECT day, COUNT(*) AS said FROM (
        SELECT CAST(FLOOR(TIMESTAMPDIFF(SECOND, #{from}, create_time) / 86400) AS SIGNED) AS day FROM discuss_post WHERE status <> 0 AND create_time >= #{from}
        UNION ALL
        SELECT CAST(FLOOR(TIMESTAMPDIFF(SECOND, #{from}, create_time) / 86400) AS SIGNED) FROM comment WHERE status <> 0 AND create_time >= #{from}
    ) said GROUP BY day
    """)
    List<Day> days(@Param("from") Date from);

    @Select("""
    SELECT (SELECT COUNT(*) FROM discuss_post WHERE status <> 0 AND create_time >= #{from})
         + (SELECT COUNT(*) FROM comment WHERE status <> 0 AND create_time >= #{from})
    """)
    long said(@Param("from") Date from);

    @Select("SELECT kind, COUNT(*) AS count FROM reaction WHERE create_time >= #{from} GROUP BY kind")
    List<Feeling> feelings(@Param("from") Date from);

    /** 这段时间里回复最多的帖子，隐藏了的板块不算 */
    @Select("""
    SELECT p.id AS post_id, p.title, COUNT(*) AS replies, COUNT(DISTINCT c.user_id) AS people
    FROM comment c JOIN discuss_post p ON p.id = c.post_id JOIN board b ON b.id = p.board_id
    WHERE c.status <> 0 AND p.status <> 0 AND b.status = 1 AND c.create_time >= #{from}
    GROUP BY p.id, p.title ORDER BY replies DESC, p.id DESC LIMIT 1
    """)
    Busiest busiest(@Param("from") Date from);

    @Select("SELECT MIN(create_time) FROM discuss_post WHERE status <> 0")
    Date firstPost();

    /** 从某时到某时，不含最后那一刻 */
    record Span(Date from, Date to) {}

    /** 这几天里，每天回复最多的几个帖子 */
    @Select("""
    <script>
    <foreach collection="spans" item="span" separator=" UNION ALL ">
        (SELECT p.id FROM discuss_post p JOIN board b ON b.id = p.board_id
         WHERE p.status != 0 AND b.status = 1 AND p.create_time &gt;= #{span.from} AND p.create_time &lt; #{span.to}
         ORDER BY (SELECT COUNT(*) FROM comment c WHERE c.post_id = p.id AND c.status != 0) DESC, p.id DESC LIMIT #{each})
    </foreach>
    </script>
    """)
    List<Long> best(@Param("spans") Collection<Span> spans, @Param("each") int each);
}
