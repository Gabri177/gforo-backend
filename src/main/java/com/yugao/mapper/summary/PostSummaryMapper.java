package com.yugao.mapper.summary;

import org.apache.ibatis.annotations.*;

import java.util.Date;
import java.util.List;

@Mapper
public interface PostSummaryMapper {

    record Row(Long postId, String gist, String points, Integer seen, Integer total, Long lastComment, String source, String model, Long userId, Date createTime) {}

    /** 一个帖子现在有多少条回复，楼中楼也算。 */
    record Size(Long total, Long lastComment) {}

    /** 一层。weight 是多热：有几条楼中楼，加上收到的表情。 */
    record Floor(Long id, Long number, Long userId, String content, Long weight) {}

    /** 一条楼中楼，floor 是在哪一层下面。 */
    record Answer(Long floor, Long userId, String content) {}

    @Select("SELECT post_id, gist, points, seen, total, last_comment, source, model, user_id, create_time FROM post_summary WHERE post_id = #{post}")
    Row find(Long post);

    @Insert("""
    REPLACE INTO post_summary (post_id, gist, points, seen, total, last_comment, source, model, user_id)
    VALUES (#{postId}, #{gist}, #{points}, #{seen}, #{total}, #{lastComment}, #{source}, #{model}, #{userId})
    """)
    int save(Row row);

    @Select("SELECT COUNT(*) AS total, IFNULL(MAX(id), 0) AS last_comment FROM comment WHERE post_id = #{post} AND status != 0")
    Size size(Long post);

    @Select("SELECT COUNT(*) FROM comment WHERE post_id = #{post} AND status != 0 AND id <= #{last}")
    long countUpTo(@Param("post") Long post, @Param("last") Long last);

    /** 最热的那些层，一样热的先要新的。层数的排法和帖子页一样，才对得上。 */
    @Select("""
    SELECT f.id, f.number, f.user_id, LEFT(f.content, #{length}) AS content,
           (SELECT COUNT(*) FROM comment n WHERE n.entity_id = f.id AND n.entity_type = 2 AND n.status != 0)
           + 2 * (SELECT COUNT(*) FROM reaction r WHERE r.post_id = #{post} AND r.comment_id = f.id) AS weight
    FROM (
        SELECT id, user_id, content, ROW_NUMBER() OVER (ORDER BY create_time, id) AS number
        FROM comment WHERE entity_type = 0 AND entity_id = #{post} AND status != 0
    ) f ORDER BY weight DESC, f.number DESC LIMIT #{limit}
    """)
    List<Floor> hottest(@Param("post") Long post, @Param("length") int length, @Param("limit") int limit);

    @Select("""
    <script>
    SELECT entity_id AS floor, user_id, LEFT(content, #{length}) AS content FROM comment
    WHERE entity_type = 2 AND status != 0 AND entity_id IN <foreach collection="floors" item="id" open="(" separator="," close=")">#{id}</foreach>
    ORDER BY id LIMIT #{limit}
    </script>
    """)
    List<Answer> answers(@Param("floors") List<Long> floors, @Param("length") int length, @Param("limit") int limit);
}
