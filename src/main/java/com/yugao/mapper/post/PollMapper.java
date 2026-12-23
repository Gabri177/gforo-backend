package com.yugao.mapper.post;

import com.yugao.vo.post.PollVO;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Set;

@Mapper
public interface PollMapper {

    @Insert("INSERT INTO poll (post_id, multiple, deadline) VALUES (#{post}, #{multiple}, #{deadline})")
    void add(@Param("post") Long post, @Param("multiple") boolean multiple, @Param("deadline") Date deadline);

    @Insert("INSERT INTO poll_option (post_id, text, sort) VALUES (#{post}, #{text}, #{sort})")
    void addOption(@Param("post") Long post, @Param("text") String text, @Param("sort") int sort);

    @Select("SELECT multiple, deadline FROM poll WHERE post_id = #{post}")
    PollVO find(@Param("post") Long post);

    /** 投票时锁住这一行，同一个人连点也不会多算 */
    @Select("SELECT multiple, deadline FROM poll WHERE post_id = #{post} FOR UPDATE")
    PollVO lock(@Param("post") Long post);

    @Select("SELECT o.id, o.text, COUNT(v.user_id) AS votes, COALESCE(MAX(v.user_id = #{me}), 0) AS mine FROM poll_option o " +
            "LEFT JOIN poll_vote v ON v.option_id = o.id WHERE o.post_id = #{post} GROUP BY o.id, o.text, o.sort ORDER BY o.sort")
    List<PollVO.Option> options(@Param("post") Long post, @Param("me") Long me);

    @Select("SELECT COUNT(DISTINCT user_id) FROM poll_vote WHERE post_id = #{post}")
    long voters(@Param("post") Long post);

    @Delete("DELETE FROM poll_vote WHERE post_id = #{post} AND user_id = #{me}")
    void clear(@Param("post") Long post, @Param("me") Long me);

    @Insert("INSERT INTO poll_vote (option_id, user_id, post_id) VALUES (#{option}, #{me}, #{post})")
    void vote(@Param("option") Long option, @Param("me") Long me, @Param("post") Long post);

    @Select("<script>SELECT post_id FROM poll WHERE post_id IN " +
            "<foreach collection='posts' item='p' open='(' separator=',' close=')'>#{p}</foreach></script>")
    Set<Long> having(@Param("posts") Collection<Long> posts);
}
