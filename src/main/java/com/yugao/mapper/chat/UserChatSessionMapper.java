package com.yugao.mapper.chat;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.yugao.domain.chat.UserChatSession;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Date;
import java.util.List;

@Mapper
public interface UserChatSessionMapper extends BaseMapper<UserChatSession> {

    /** 一个聊天和它的最后一条消息。没说过话的，content 是 null，createTime 是打开的时候 */
    record Row(Long sessionId, Long otherUserId, String content, Date createTime, boolean unread) {}

    @Select("SELECT s.session_id, s.other_user_id, m.content, COALESCE(m.create_time, s.last_active_time) AS create_time, " +
            "EXISTS(SELECT 1 FROM private_message n WHERE n.receiver_id = #{me} AND n.is_read = 0 AND n.session_id = s.session_id) AS unread " +
            "FROM user_chat_session s LEFT JOIN private_message m ON m.id = (SELECT MAX(x.id) FROM private_message x WHERE x.session_id = s.session_id) " +
            "WHERE s.user_id = #{me}")
    List<Row> chats(@Param("me") Long me);
}
