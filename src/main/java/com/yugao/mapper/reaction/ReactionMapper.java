package com.yugao.mapper.reaction;

import com.yugao.enums.ReactionKindEnum;
import org.apache.ibatis.annotations.*;

import java.util.List;

@Mapper
public interface ReactionMapper {

    /** 一条内容收到的一种表情。commentId 是 0 就是主楼 */
    record Total(Long commentId, ReactionKindEnum kind, Long count, Boolean mine) {}

    /** 返回 1 是新加的，2 是换了一个，0 是和原来一样 */
    @Insert("""
    INSERT INTO reaction (post_id, comment_id, user_id, kind) VALUES (#{post}, #{comment}, #{user}, #{kind})
    ON DUPLICATE KEY UPDATE kind = VALUES(kind)
    """)
    int put(@Param("post") Long post, @Param("comment") Long comment, @Param("user") Long user, @Param("kind") ReactionKindEnum kind);

    @Delete("DELETE FROM reaction WHERE post_id = #{post} AND comment_id = #{comment} AND user_id = #{user}")
    int remove(@Param("post") Long post, @Param("comment") Long comment, @Param("user") Long user);

    /** 整个帖子里各层收到的，一次查完。先收到的种类在前，数目变了位置也不会跳 */
    @Select("""
    SELECT comment_id, kind, COUNT(*) AS count, IFNULL(MAX(user_id = #{me}), 0) AS mine
    FROM reaction WHERE post_id = #{post} GROUP BY comment_id, kind ORDER BY comment_id, MIN(create_time), kind
    """)
    List<Total> totals(@Param("post") Long post, @Param("me") Long me);
}
