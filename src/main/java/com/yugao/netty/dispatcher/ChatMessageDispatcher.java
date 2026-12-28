package com.yugao.netty.dispatcher;

import com.yugao.domain.chat.PrivateMessage;
import com.yugao.dto.chat.PrivateMessageDTO;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.business.chat.PrivateMessages;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/** 网页上发来的私信。规矩都在 {@link PrivateMessages}，这里只管把结果说给发送人听。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ChatMessageDispatcher {

    private final WsUtil wsUtil;
    private final PrivateMessages privateMessages;

    /** 存好了的回执。ref 是发送人自己编的号，用来认出是哪一条。 */
    record Receipt(String ref, Long messageId, Long sessionId) {}

    /**
     * 处理一条私信。发送人以登录身份为准，不用客户端传来的 senderId 和 sessionId，否则可以冒充别人。
     * <p>
     * 先存好，再告诉双方。没存上就只告诉发送人，对方什么也看不到。
     */
    public void dispatchChatMessage(String fromUserId, String content) {
        String ref = null;
        PrivateMessage saved;
        try {
            PrivateMessageDTO message = SerializeUtil.fromJson(content, PrivateMessageDTO.class);
            ref = message == null ? null : message.getRef();
            saved = privateMessages.send(Long.valueOf(fromUserId), message == null ? null : message.getReceiverId(),
                    message == null ? null : message.getContent(), null);
        } catch (BusinessException refused) {
            refuse(fromUserId, refused, ref);
            return;
        } catch (RuntimeException e) {
            log.error("Private message from user {} was not saved", fromUserId, e);
            wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_FAILED, ref);
            return;
        }
        wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_SENT, SerializeUtil.toJson(new Receipt(ref, saved.getId(), saved.getSessionId())));
        privateMessages.deliver(saved);
    }

    private void refuse(String to, BusinessException refused, String ref) {
        switch (refused.getResultCode()) {
            case BLOCKED, BLOCKED_BY_ME -> wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_BLOCKED, null);
            case FRIENDS_ONLY -> wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_FRIENDS_ONLY, null);
            case USER_MUTED -> wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_MUTED, SerializeUtil.toJson(refused.getData()));
            case TOO_MANY_ACTIONS -> wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_TOO_FAST, SerializeUtil.toJson(refused.getData()));
            case CHAT_UNANSWERED -> wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_LIMIT, null);
            default -> {
                log.warn("用户 {} 发来的私信不能发：{}", to, refused.getMessage());
                wsUtil.sendMsg(to, WsMessageTypeEnum.CHAT_FAILED, ref);
            }
        }
    }
}
