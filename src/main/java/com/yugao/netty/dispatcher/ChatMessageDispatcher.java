package com.yugao.netty.dispatcher;

import com.yugao.service.limiter.Limits;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.dto.chat.PrivateMessageDTO;
import com.yugao.exception.BusinessException;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.business.push.PushService;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.service.handler.NoticeStream;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;


@Component
@RequiredArgsConstructor
@Slf4j
public class ChatMessageDispatcher {

    private final WsUtil wsUtil;
    private final PrivateMessageService privateMessageService;
    private final NoticeStream noticeStream;
    private final PushService pushService;
    private final CommunityMapper communityMapper;
    private final Limits limits;
    private final PrivateChatSessionService privateChatSessionService;

    // 和前端输入框的上限一致
    private static final int MAX_LENGTH = 500;

    /**
     * 处理一条私信。发送人以登录身份为准，会话以数据库里两个人的会话为准，
     * 不用客户端传来的 senderId 和 sessionId，否则可以冒充别人，或者把消息塞进别人的聊天里。
     * <p>
     * 先存好，再告诉双方。没存上就只告诉发送人，对方什么也看不到。
     */
    public void dispatchChatMessage(String fromUserId, String content) {

        String ref = null;
        PrivateMessage saved;
        try {
            PrivateMessageDTO message = SerializeUtil.fromJson(content, PrivateMessageDTO.class);
            ref = message == null ? null : message.getRef();
            saved = accept(Long.valueOf(fromUserId), message);
        } catch (Refused refused) {
            wsUtil.sendMsg(fromUserId, refused.type, refused.detail);
            return;
        } catch (RuntimeException e) {
            log.error("Private message from user {} was not saved", fromUserId, e);
            wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_FAILED, ref);
            return;
        }
        wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_SENT, SerializeUtil.toJson(new Receipt(ref, saved.getId(), saved.getSessionId())));

        // 已经存好了，后面提醒对方时出什么错，都不能再说没发出去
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

    /** 存好了的回执。ref 是发送人自己编的号，用来认出是哪一条。 */
    record Receipt(String ref, Long messageId, Long sessionId) {}

    /** 不收这条私信，以及怎么告诉发送人。 */
    private static final class Refused extends RuntimeException {
        private final WsMessageTypeEnum type;
        private final String detail;

        private Refused(WsMessageTypeEnum type, String detail) {
            super(type.getDescription(), null, false, false);
            this.type = type;
            this.detail = detail;
        }
    }

    private PrivateMessage accept(Long senderId, PrivateMessageDTO message) {
        if (message == null || message.getReceiverId() == null
                || !StringUtils.hasText(message.getContent()) || message.getContent().length() > MAX_LENGTH) {
            log.warn("❌ 用户 {} 发来的私信内容无效", senderId);
            throw new Refused(WsMessageTypeEnum.CHAT_FAILED, message == null ? null : message.getRef());
        }
        Long receiverId = message.getReceiverId();
        PrivateChatSession session = privateChatSessionService.getSession(senderId, receiverId);
        if (session == null) {
            log.warn("❌ 用户 {} 和用户 {} 之间没有会话", senderId, receiverId);
            throw new Refused(WsMessageTypeEnum.CHAT_FAILED, message.getRef());
        }

        // 任何一方拉黑了对方，都发不出去
        if (communityMapper.hasBlocked(receiverId, senderId) || communityMapper.hasBlocked(senderId, receiverId))
            throw new Refused(WsMessageTypeEnum.CHAT_BLOCKED, null);
        try {
            limits.message(senderId);
        } catch (BusinessException e) {
            throw new Refused(WsMessageTypeEnum.CHAT_TOO_FAST, SerializeUtil.toJson(e.getData()));
        }
        if (!limits.mayMessage(senderId, receiverId))
            throw new Refused(WsMessageTypeEnum.CHAT_LIMIT, null);

        PrivateMessage row = new PrivateMessage();
        row.setSessionId(session.getId());
        row.setSenderId(senderId);
        row.setReceiverId(receiverId);
        row.setContent(message.getContent());
        try {
            privateMessageService.sendMessage(row);
        } catch (RuntimeException e) {
            // 对方没回话之前只能发几条，没存上的不算
            limits.messageLost(senderId, receiverId);
            throw e;
        }
        return row;
    }
}
