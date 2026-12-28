package com.yugao.mapper.comment;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/** 弹幕：一个帖子里最近的短回复。 */
@Mapper
public interface ShortReplyMapper {

    record ShortReply(Long id, Long userId, String content) {}

    /** 原文里可能有排版符号、表情图和剧透，所以多取一点，去掉以后还长的由网站再筛 */
    @Select("""
    SELECT id, user_id, content FROM comment
    WHERE post_id = #{post} AND status <> 0 AND id > #{after} AND CHAR_LENGTH(content) <= 160
    ORDER BY id DESC LIMIT #{limit}
    """)
    List<ShortReply> recent(@Param("post") Long post, @Param("after") long after, @Param("limit") int limit);
}
