package com.yugao.mapper.open;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;

@Mapper
public interface BookmarkMapper {

    record Row(long noticeTime, long noticeId, long messageId, long postId, long replyId) {}

    @Select("SELECT notice_time, notice_id, message_id, post_id, reply_id FROM open_bookmark WHERE owner = #{owner}")
    Row of(@Param("owner") String owner);

    /** 已经有了就不动 */
    @Insert("INSERT IGNORE INTO open_bookmark (owner, notice_time, notice_id, message_id, post_id, reply_id, update_time) " +
            "VALUES (#{owner}, #{row.noticeTime}, #{row.noticeId}, #{row.messageId}, #{row.postId}, #{row.replyId}, #{now})")
    int start(@Param("owner") String owner, @Param("row") Row row, @Param("now") Date now);

    /** 每一样各自只往前。两个会话同时来，也不会把对方的往回拨。MySQL 从左往右改，所以 notice_id 要排在 notice_time 前面 */
    @Insert("INSERT INTO open_bookmark (owner, notice_time, notice_id, message_id, post_id, reply_id, update_time) " +
            "VALUES (#{owner}, #{row.noticeTime}, #{row.noticeId}, #{row.messageId}, #{row.postId}, #{row.replyId}, #{now}) ON DUPLICATE KEY UPDATE " +
            "notice_id = CASE WHEN #{row.noticeTime} > notice_time THEN #{row.noticeId} WHEN #{row.noticeTime} = notice_time THEN GREATEST(notice_id, #{row.noticeId}) ELSE notice_id END, " +
            "notice_time = GREATEST(notice_time, #{row.noticeTime}), message_id = GREATEST(message_id, #{row.messageId}), " +
            "post_id = GREATEST(post_id, #{row.postId}), reply_id = GREATEST(reply_id, #{row.replyId}), update_time = #{now}")
    int forward(@Param("owner") String owner, @Param("row") Row row, @Param("now") Date now);

    @Delete("DELETE FROM open_bookmark WHERE owner = #{owner}")
    int forget(@Param("owner") String owner);
}
