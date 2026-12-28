package com.yugao.mapper.post;

import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.post.DiscussPost;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface DiscussPostMapper extends BaseMapper<DiscussPost> {

    @Select("SELECT COUNT(*) FROM discuss_post " +
            "WHERE create_time >= #{start} AND create_time < #{end}")
    Integer selectCountByCreateTime(@Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end);

    /** 管理员删掉的，刚删的在前。boards 是 null 时不分板块。 */
    @Select("""
        <script>
        SELECT p.* FROM discuss_post p WHERE p.delete_time IS NOT NULL
        <if test="boards != null">AND p.board_id IN <foreach collection="boards" item="id" open="(" separator="," close=")">#{id}</foreach></if>
        ORDER BY p.delete_time DESC, p.id DESC LIMIT #{from}, #{size}
        </script>
    """)
    List<DiscussPost> deleted(@Param("boards") List<Long> boards, @Param("from") long from, @Param("size") int size);

    @Select("""
        <script>
        SELECT COUNT(*) FROM discuss_post p WHERE p.delete_time IS NOT NULL
        <if test="boards != null">AND p.board_id IN <foreach collection="boards" item="id" open="(" separator="," close=")">#{id}</foreach></if>
        </script>
    """)
    long countDeleted(@Param("boards") List<Long> boards);
}
