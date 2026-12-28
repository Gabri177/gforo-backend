package com.yugao.mapper.play;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.play.PostDebate;
import com.yugao.enums.DebateSideEnum;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.Collection;
import java.util.Date;
import java.util.List;

@Mapper
public interface DebateMapper extends BaseMapper<PostDebate> {

    record Tally(Long postId, DebateSideEnum side, Long votes, Long switched) {}
    record Stand(DebateSideEnum side, Boolean switched) {}
    record Speaker(Long userId, DebateSideEnum side) {}
    record Line(Long id, DebateSideEnum side) {}

    /** @return 0 表示已经选过了 */
    @Insert("INSERT IGNORE INTO debate_side (post_id, user_id, side) VALUES (#{post}, #{user}, #{side})")
    int choose(@Param("post") Long post, @Param("user") Long user, @Param("side") DebateSideEnum side);

    /** 条件写在这一句里，连点几下也只换一次。@return 0 表示换过了，或者本来就在这一边 */
    @Update("UPDATE debate_side SET side = #{side}, switched = 1 WHERE post_id = #{post} AND user_id = #{user} AND side != #{side} AND switched = 0")
    int change(@Param("post") Long post, @Param("user") Long user, @Param("side") DebateSideEnum side);

    @Select("SELECT side, switched FROM debate_side WHERE post_id = #{post} AND user_id = #{user}")
    Stand stand(@Param("post") Long post, @Param("user") Long user);

    @Select("<script>SELECT post_id, side, COUNT(*) AS votes, SUM(switched) AS switched FROM debate_side WHERE post_id IN " +
            "<foreach collection='posts' item='p' open='(' separator=',' close=')'>#{p}</foreach> GROUP BY post_id, side</script>")
    List<Tally> tally(@Param("posts") Collection<Long> posts);

    /** 选了边、又说过话的人。只选边没说话的不在里面，不能让人知道 */
    @Select("SELECT DISTINCT s.user_id, s.side FROM debate_side s JOIN comment c ON c.post_id = s.post_id AND c.user_id = s.user_id AND c.status != 0 WHERE s.post_id = #{post}")
    List<Speaker> speakers(@Param("post") Long post);

    /** 两边的人写的回复，先发的在前 */
    @Select("""
        SELECT c.id, s.side FROM comment c JOIN debate_side s ON s.post_id = c.post_id AND s.user_id = c.user_id
        WHERE c.post_id = #{post} AND c.status != 0
        AND (c.entity_type != 2 OR EXISTS (SELECT 1 FROM comment f WHERE f.id = c.entity_id AND f.status != 0))
        ORDER BY c.create_time, c.id
    """)
    List<Line> lines(@Param("post") Long post);

    @Select("""
        SELECT d.post_id FROM post_debate d JOIN discuss_post p ON p.id = d.post_id AND p.status != 0
        WHERE d.finish_time IS NULL AND d.deadline <= #{now} LIMIT 200
    """)
    List<Long> due(@Param("now") Date now);

    /** 几台后端同时来，只有一台得到 1，结果只通知一遍 */
    @Update("UPDATE post_debate SET finish_time = #{now} WHERE post_id = #{post} AND finish_time IS NULL")
    int finish(@Param("post") Long post, @Param("now") Date now);
}
