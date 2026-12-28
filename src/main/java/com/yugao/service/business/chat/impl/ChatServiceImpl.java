package com.yugao.service.business.chat.impl;

import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.domain.chat.UserChatSession;
import com.yugao.domain.user.User;
import com.yugao.dto.chat.ChatSessionDTO;
import com.yugao.converter.UserConverter;
import com.yugao.mapper.chat.UserChatSessionMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.chat.ChatService;
import com.yugao.service.limiter.Limits;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.service.data.chat.UserChatSessionService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.business.chat.PrivateMessages;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.chat.MessageVO;
import com.yugao.vo.user.SimpleUserVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    private final PrivateChatSessionService privateChatSessionService;
    private final UserChatSessionService userChatSessionService;
    private final UserChatSessionMapper userChatSessionMapper;
    private final PrivateMessageService privateMessageService;
    private final UserService userService;
    private final PrivateMessages privateMessages;
    private final EventHandler eventHandler;
    private final Limits limits;

    @Override
    public List<ChatSessionDTO> getUserSessions() {
        return shown(userChatSessionMapper.chats(SecurityUtils.mustGetLoginUserId()));
    }

    @Override
    public List<MessageVO> getMessagesForSession(Long sessionId, Long after, Long before, int limit) {
        Long userId = SecurityUtils.mustGetLoginUserId();
        // 只有聊天的两个人能看，不检查的话换个编号就能读到别人的私信
        if (!isParticipant(sessionId, userId)) {
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        }
        List<PrivateMessage> messages = privateMessageService.getMessagesBySession(sessionId, after, before, limit);

        List<MessageVO> vos = messages.stream().map(m -> {
            MessageVO vo = new MessageVO();
            vo.setMessageId(m.getId());
            vo.setSenderId(m.getSenderId());
            vo.setContent(m.getContent());
            vo.setCreateTime(m.getCreateTime());
            vo.setIsMe(m.getSenderId().equals(userId));
            vo.setVia(m.getVia());
            return vo;
        }).toList();

        // 标记所有发给当前用户的消息为已读
        privateMessageService.lambdaUpdate()
                .eq(PrivateMessage::getSessionId, sessionId)
                .eq(PrivateMessage::getReceiverId, userId)
                .eq(PrivateMessage::getIsRead, false)
                .set(PrivateMessage::getIsRead, true)
                .update();

        return vos;
    }

    @Override
    public List<SimpleUserVO> searchUsers(String keyword, Integer limit) {
        Long currentUserId = SecurityUtils.mustGetLoginUserId();
        return userService.searchUsersForChat(currentUserId, keyword, limit)
                .stream()
                .map(UserConverter::toSimpleVO)
                .toList();
    }

    @Override
    public List<ChatSessionDTO> searchSessions(String keyword, Integer limit) {
        Long userId = SecurityUtils.mustGetLoginUserId();
        if (!StringUtils.hasText(keyword)) {
            return List.of();
        }

        int safeLimit = Math.max(1, Math.min(limit == null ? 8 : limit, 20));
        Map<Long, UserChatSessionMapper.Row> mine = userChatSessionMapper.chats(userId).stream()
                .collect(Collectors.toMap(UserChatSessionMapper.Row::sessionId, row -> row));
        if (mine.isEmpty())
            return List.of();

        // 每个聊天只要最近说到的那一条
        Map<Long, PrivateMessage> latest = new LinkedHashMap<>();
        for (PrivateMessage message : privateMessageService.searchMessagesBySessionIds(List.copyOf(mine.keySet()), keyword, safeLimit))
            if (latest.size() < safeLimit)
                latest.putIfAbsent(message.getSessionId(), message);
        List<ChatSessionDTO> found = shown(latest.keySet().stream().map(mine::get).toList());
        found.forEach(chat -> {
            chat.setMatchedMessage(latest.get(chat.getSessionId()).getContent());
            chat.setMatchedMessageTime(latest.get(chat.getSessionId()).getCreateTime());
        });
        return found;
    }

    @Override
    @Transactional
    public void initSession(Long targetUserId) {
        privateMessages.open(SecurityUtils.mustGetLoginUserId(), targetUserId);
    }

    @Override
    @Transactional
    public void deleteSession(Long sessionId) {
        Long currentUserId = SecurityUtils.mustGetLoginUserId();

        // 校验当前用户是否有权限删除该会话（是否参与者）
        boolean isParticipant = isParticipant(sessionId, currentUserId);

        Long otherUserId = userChatSessionService.lambdaQuery()
                .eq(UserChatSession::getSessionId, sessionId)
                .eq(UserChatSession::getUserId, currentUserId)
                .select(UserChatSession::getOtherUserId)
                .oneOpt()
                .map(UserChatSession::getOtherUserId)
                .orElse(null);
        if (!isParticipant) {
            throw new IllegalArgumentException("你没有权限删除该会话");
        }

        // 删除消息记录
        privateMessageService.lambdaUpdate()
                .eq(PrivateMessage::getSessionId, sessionId)
                .remove();

        // 删除会话映射（user_chat_session）
        userChatSessionService.lambdaUpdate()
                .eq(UserChatSession::getSessionId, sessionId)
                .remove();

        // 删除主会话（private_chat_session）
        privateChatSessionService.removeById(sessionId);

        if (otherUserId != null)
            limits.endChat(currentUserId, otherUserId);

        eventHandler.notifyDeleteSession(otherUserId, sessionId);
    }

    private boolean isParticipant(Long sessionId, Long userId) {
        return userChatSessionService.lambdaQuery()
                .eq(UserChatSession::getSessionId, sessionId)
                .eq(UserChatSession::getUserId, userId)
                .exists();
    }

    /** 对方的名字和头像一次查好，聊过几百个人的也只查一次。 */
    private List<ChatSessionDTO> shown(List<UserChatSessionMapper.Row> rows) {
        if (rows.isEmpty())
            return List.of();
        Map<Long, User> people = userService.getUsersByIds(rows.stream().map(UserChatSessionMapper.Row::otherUserId).distinct().toList())
                .stream().collect(Collectors.toMap(User::getId, user -> user));
        return rows.stream().map(row -> {
            ChatSessionDTO dto = new ChatSessionDTO();
            dto.setSessionId(row.sessionId());
            dto.setOtherUserId(row.otherUserId());
            dto.setLastMessage(row.content());
            dto.setLastActiveTime(row.createTime());
            dto.setHasUnread(row.unread());
            User other = people.get(row.otherUserId());
            if (other != null) {
                dto.setOtherUsername(other.getUsername());
                dto.setOtherNickname(other.getNickname());
                dto.setOtherAvatar(other.getHeaderUrl());
            }
            return dto;
        }).toList();
    }
}
