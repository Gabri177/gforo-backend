package com.yugao.service.business.chat;


import com.yugao.dto.chat.ChatSessionDTO;
import com.yugao.vo.chat.MessageVO;
import com.yugao.vo.user.SimpleUserVO;

import java.util.List;

public interface ChatService {

    // 获取当前用户的所有会话列表
    List<ChatSessionDTO> getUserSessions();

    // 获取指定会话的所有消息
    /** 一段聊天里的一页，早的在前。after：这条之后的；before：这条之前最近的；都不给就是最近的。 */
    List<MessageVO> getMessagesForSession(Long sessionId, Long after, Long before, int limit);

    // 搜索可发起私聊的用户
    List<SimpleUserVO> searchUsers(String keyword, Integer limit);

    // 按消息内容搜索当前用户的会话
    List<ChatSessionDTO> searchSessions(String keyword, Integer limit);

    // 初始化与目标用户的私信会话（若无则创建）
    void initSession(Long targetUserId);

    // 删除指定会话（真删除）
    void deleteSession(Long sessionId);

}
