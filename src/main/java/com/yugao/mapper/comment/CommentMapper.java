package com.yugao.mapper.comment;

import java.util.List;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.comment.Comment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;

@Mapper
public interface CommentMapper extends BaseMapper<Comment> {

    @Select("SELECT COUNT(*) FROM comment " +
            "WHERE create_time >= #{start} AND create_time < #{end}")
    Integer selectCountByCreateTime(@Param("start") LocalDateTime start,
                                    @Param("end") LocalDateTime end);

    /** 最新的回复，帖子已经删掉的不算。boards 是 null 时不分板块。 */
    @Select("""
        <script>
        SELECT c.* FROM comment c JOIN discuss_post p ON p.id = c.post_id
        WHERE c.status != 0 AND p.status != 0
        <if test="boards != null">AND p.board_id IN <foreach collection="boards" item="id" open="(" separator="," close=")">#{id}</foreach></if>
        ORDER BY c.id DESC LIMIT #{from}, #{size}
        </script>
    """)
    List<Comment> latest(@Param("boards") List<Long> boards, @Param("from") long from, @Param("size") int size);

    @Select("""
        <script>
        SELECT COUNT(*) FROM comment c JOIN discuss_post p ON p.id = c.post_id
        WHERE c.status != 0 AND p.status != 0
        <if test="boards != null">AND p.board_id IN <foreach collection="boards" item="id" open="(" separator="," close=")">#{id}</foreach></if>
        </script>
    """)
    long countLatest(@Param("boards") List<Long> boards);
}
