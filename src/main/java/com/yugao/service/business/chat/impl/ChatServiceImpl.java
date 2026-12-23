package com.yugao.service.business.chat.impl;

import com.yugao.mapper.system.CommunityMapper;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.domain.chat.UserChatSession;
import com.yugao.domain.user.User;
import com.yugao.dto.chat.ChatSessionDTO;
import com.yugao.converter.UserConverter;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.chat.ChatService;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.service.data.chat.UserChatSessionService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.validator.UserValidator;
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
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    private final PrivateChatSessionService privateChatSessionService;
    private final UserChatSessionService userChatSessionService;
    private final PrivateMessageService privateMessageService;
    private final RedisService redisService;
    private final UserService userService;
    private final UserValidator userValidator;
    private final EventHandler eventHandler;
    private final CommunityMapper communityMapper;
    private final ContentGuard contentGuard;

    @Override
    public List<ChatSessionDTO> getUserSessions() {
        Long userId = SecurityUtils.mustGetLoginUserId();
        List<UserChatSession> sessions = userChatSessionService.getUserSessions(userId);
        return sessions.stream()
                .map(session -> buildSessionDTO(session, userId))
                .collect(Collectors.toList());
    }

    @Override
    public List<MessageVO> getMessagesForSession(Long sessionId) {
        Long userId = SecurityUtils.mustGetLoginUserId();
        // 只有聊天的两个人能看，不检查的话换个编号就能读到别人的私信
        if (!isParticipant(sessionId, userId)) {
            throw new BusinessException(ResultCodeEnum.NO_PERMISSION);
        }
        List<PrivateMessage> messages = privateMessageService.getMessagesBySession(sessionId);

        List<MessageVO> vos = messages.stream().map(m -> {
            MessageVO vo = new MessageVO();
            vo.setMessageId(m.getId());
            vo.setSenderId(m.getSenderId());
            vo.setContent(m.getContent());
            vo.setCreateTime(m.getCreateTime());
            vo.setIsMe(m.getSenderId().equals(userId));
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
        List<UserChatSession> ownedSessions = userChatSessionService.getUserSessions(userId);
        if (ownedSessions.isEmpty()) {
            return List.of();
        }

        Map<Long, UserChatSession> sessionMap = ownedSessions.stream()
                .collect(Collectors.toMap(UserChatSession::getSessionId, session -> session));

        List<PrivateMessage> matchedMessages = privateMessageService.searchMessagesBySessionIds(
                ownedSessions.stream().map(UserChatSession::getSessionId).toList(),
                keyword,
                safeLimit
        );

        Map<Long, PrivateMessage> latestMatchedBySession = new LinkedHashMap<>();
        for (PrivateMessage matchedMessage : matchedMessages) {
            latestMatchedBySession.putIfAbsent(matchedMessage.getSessionId(), matchedMessage);
        }

        return latestMatchedBySession.values().stream()
                .map(message -> {
                    UserChatSession session = sessionMap.get(message.getSessionId());
                    if (session == null) {
                        return null;
                    }
                    ChatSessionDTO dto = buildSessionDTO(session, userId);
                    dto.setMatchedMessage(message.getContent());
                    dto.setMatchedMessageTime(message.getCreateTime());
                    return dto;
                })
                .filter(Objects::nonNull)
                .limit(safeLimit)
                .toList();
    }

    @Override
    @Transactional
    public void initSession(Long targetUserId) {
        Long fromUserId = SecurityUtils.mustGetLoginUserId();
        userValidator.validateUserIdExists(targetUserId);
        if (communityMapper.hasBlocked(targetUserId, fromUserId))
            throw new BusinessException(ResultCodeEnum.BLOCKED);
        if (communityMapper.hasBlocked(fromUserId, targetUserId))
            throw new BusinessException(ResultCodeEnum.BLOCKED_BY_ME);

        // 获取或创建会话
        PrivateChatSession session = privateChatSessionService.getSession(fromUserId, targetUserId);

        if (session == null) {
            contentGuard.newChat(fromUserId);
            session = privateChatSessionService.createSession(fromUserId, targetUserId);
            userChatSessionService.createUserChatSessionPair(session.getId(), fromUserId, targetUserId);
            // 上次发过几条接着算，不然把聊天删掉再打开，又能多发 3 条
            String key = RedisKeyConstants.buildChatLimitedKey(fromUserId, targetUserId);
            String sent = redisService.get(key);
            redisService.set(key, sent == null ? "0" : sent);
        }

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

        // 对方没回过话时已经发了几条，删掉聊天也还记着，过一周才忘掉
        if (otherUserId != null) {
            redisService.expire(RedisKeyConstants.buildChatLimitedKey(currentUserId, otherUserId), 7, TimeUnit.DAYS);
            redisService.expire(RedisKeyConstants.buildChatLimitedKey(otherUserId, currentUserId), 7, TimeUnit.DAYS);
        }

        eventHandler.notifyDeleteSession(otherUserId, sessionId);
    }

    private boolean isParticipant(Long sessionId, Long userId) {
        return userChatSessionService.lambdaQuery()
                .eq(UserChatSession::getSessionId, sessionId)
                .eq(UserChatSession::getUserId, userId)
                .exists();
    }

    private ChatSessionDTO buildSessionDTO(UserChatSession session, Long userId) {
        ChatSessionDTO dto = new ChatSessionDTO();
        dto.setSessionId(session.getSessionId());
        dto.setOtherUserId(session.getOtherUserId());
        dto.setLastActiveTime(session.getLastActiveTime());

        User otherUser = userService.getUserById(session.getOtherUserId());
        if (otherUser != null) {
            dto.setOtherUsername(otherUser.getUsername());
            dto.setOtherNickname(otherUser.getNickname());
            dto.setOtherAvatar(otherUser.getHeaderUrl());
        }

        dto.setHasUnread(privateMessageService.hasUnreadMessage(session.getSessionId(), userId));

        PrivateMessage lastMessage = privateMessageService.getLastMessage(session.getSessionId());
        if (lastMessage != null) {
            dto.setLastMessage(lastMessage.getContent());
            // 会话表里的时间只在创建时写过一次，最近聊过的要按最后一条消息算
            dto.setLastActiveTime(lastMessage.getCreateTime());
        }
        return dto;
    }
}
