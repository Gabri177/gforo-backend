package com.yugao.mapper.egg;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 抢楼彩蛋。每个帖子的每个整数层只记一次，靠主键保证。 */
@Mapper
public interface FloorEggMapper {

    record Egg(Long commentId, Integer milestone) {}

    /** 现在一共几层，删掉的不算 */
    @Select("SELECT COUNT(*) FROM comment WHERE entity_type = 0 AND entity_id = #{post} AND status <> 0")
    int floors(@Param("post") Long post);

    /**
     * 把现在的第 milestone 层记下来。已经记过了返回 0。
     * 顺序要和帖子页里一样，见 CommentServiceImpl.findCommentsToPost。
     */
    @Insert("""
    INSERT IGNORE INTO floor_egg (post_id, milestone, comment_id, user_id, hidden, create_time)
    SELECT entity_id, #{milestone}, id, user_id, #{hidden}, NOW() FROM comment
    WHERE entity_type = 0 AND entity_id = #{post} AND status <> 0
    ORDER BY create_time, id LIMIT 1 OFFSET #{before}
    """)
    int keep(@Param("post") Long post, @Param("milestone") int milestone, @Param("before") int before, @Param("hidden") boolean hidden);

    @Select("SELECT user_id FROM floor_egg WHERE post_id = #{post} AND milestone = #{milestone}")
    Long builder(@Param("post") Long post, @Param("milestone") int milestone);

    @Select("SELECT comment_id, milestone FROM floor_egg WHERE post_id = #{post}")
    List<Egg> in(@Param("post") Long post);

    /** 盖到过几次。every 是 0 时只算正好这一层，不然算它的整数倍 */
    @Select("SELECT COUNT(*) FROM floor_egg WHERE user_id = #{user} AND hidden = 0 AND (milestone = #{milestone} OR (#{every} AND milestone % #{milestone} = 0))")
    int built(@Param("user") Long user, @Param("milestone") int milestone, @Param("every") boolean every);

    @Select("""
    SELECT user_id FROM floor_egg WHERE hidden = 0 AND (milestone = #{milestone} OR (#{every} AND milestone % #{milestone} = 0))
    GROUP BY user_id HAVING COUNT(*) >= #{value}
    """)
    List<Long> builders(@Param("milestone") int milestone, @Param("every") boolean every, @Param("value") int value);
}
