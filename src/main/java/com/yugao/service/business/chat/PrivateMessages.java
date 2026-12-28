package com.yugao.service.business.chat;

import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.dto.chat.PrivateMessageDTO;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.business.friend.FriendService;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.business.push.PushService;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.service.data.chat.UserChatSessionService;
import com.yugao.service.handler.NoticeStream;
import com.yugao.service.limiter.Limits;
import com.yugao.service.validator.UserValidator;
import com.yugao.util.serialize.SerializeUtil;
import com.yugao.vo.moderation.MuteVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/** 发私信的规矩只有这一份，网页、命令行工具和 agent 都从这里走。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PrivateMessages {

    // 和前端输入框的上限一致
    public static final int MAX_LENGTH = 500;

    private final PrivateMessageService messages;
    private final PrivateChatSessionService sessions;
    private final UserChatSessionService userSessions;
    private final CommunityMapper communityMapper;
    private final FriendService friends;
    private final MuteService muteService;
    private final Limits limits;
    private final UserValidator userValidator;
    private final WsUtil wsUtil;
    private final NoticeStream noticeStream;
    private final PushService pushService;

    /** 第一次找这个人时，先开一个聊天。已经有了就什么都不做。 */
    public void open(Long from, Long to) {
        if (from.equals(to))
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        userValidator.validateUserIdExists(to);
        checkAllowed(from, to);
        if (sessions.getSession(from, to) != null)
            return;
        limits.startChat(from, to);
        PrivateChatSession session = sessions.createSession(from, to);
        userSessions.createUserChatSessionPair(session.getId(), from, to);
    }

    /** 任何一方拉黑了对方，或者对方只收好友的，都写不了。 */
    private void checkAllowed(Long from, Long to) {
        if (communityMapper.hasBlocked(to, from))
            throw new BusinessException(ResultCodeEnum.BLOCKED);
        if (communityMapper.hasBlocked(from, to))
            throw new BusinessException(ResultCodeEnum.BLOCKED_BY_ME);
        if (friends.refuses(to, from))
            throw new BusinessException(ResultCodeEnum.FRIENDS_ONLY);
    }

    /**
     * 存一条私信。会话以数据库里两个人的会话为准，不听对方传来的编号，否则可以把消息塞进别人的聊天里。
     *
     * @param via 是哪个令牌代发的，自己发的是 null
     */
    public PrivateMessage send(Long from, Long to, String content, String via) {
        if (to == null || !StringUtils.hasText(content) || content.length() > MAX_LENGTH)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        PrivateChatSession session = sessions.getSession(from, to);
        if (session == null)
            throw new BusinessException(ResultCodeEnum.PARAMETER_ERROR);
        checkAllowed(from, to);
        MuteVO mute = muteService.current(from);
        if (mute != null)
            throw new BusinessException(ResultCodeEnum.USER_MUTED, mute);
        limits.message(from);
        // 互相关注的两个人是愿意聊的，不用等对方先回话
        boolean counted = !friends.areFriends(from, to);
        if (counted && !limits.mayMessage(from, to))
            throw new BusinessException(ResultCodeEnum.CHAT_UNANSWERED);
        PrivateMessage row = new PrivateMessage();
        row.setSessionId(session.getId());
        row.setSenderId(from);
        row.setReceiverId(to);
        row.setContent(content);
        row.setVia(via);
        try {
            messages.sendMessage(row);
        } catch (RuntimeException e) {
            // 对方没回话之前只能发几条，没存上的不算
            if (counted)
                limits.messageLost(from, to);
            throw e;
        }
        return row;
    }

    /** 已经存好了，告诉对方。这里出什么错，都不能再说没发出去。 */
    public void deliver(PrivateMessage saved) {
        try {
            PrivateMessageDTO delivered = new PrivateMessageDTO();
            BeanUtils.copyProperties(saved, delivered);
            wsUtil.sendMsg(saved.getReceiverId().toString(), WsMessageTypeEnum.CHAT, SerializeUtil.toJson(delivered));
            noticeStream.changed(saved.getReceiverId());
            pushService.messaged(saved.getSenderId(), saved.getReceiverId());
        } catch (RuntimeException e) {
            log.warn("Private message {} was saved, but the receiver was not notified", saved.getId(), e);
        }
    }
}
