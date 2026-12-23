package com.yugao.netty.dispatcher;

import com.yugao.service.business.community.ContentGuard;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.dto.chat.PrivateMessageDTO;
import com.yugao.exception.BusinessException;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.base.RedisService;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.handler.EventHandler;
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
    private final EventHandler eventHandler;
    private final CommunityMapper communityMapper;
    private final ContentGuard contentGuard;
    private final RedisService redisService;
    private final PrivateChatSessionService privateChatSessionService;

    // 和前端输入框的上限一致
    private static final int MAX_LENGTH = 500;

    /**
     * 处理一条私信。发送人以登录身份为准，会话以数据库里两个人的会话为准，
     * 不用客户端传来的 senderId 和 sessionId，否则可以冒充别人，或者把消息塞进别人的聊天里。
     */
    public void dispatchChatMessage(String fromUserId, String content) {

        PrivateMessageDTO message = SerializeUtil.fromJson(content, PrivateMessageDTO.class);
        if (message == null || message.getReceiverId() == null
                || !StringUtils.hasText(message.getContent()) || message.getContent().length() > MAX_LENGTH) {
            log.warn("❌ 用户 {} 发来的私信内容无效", fromUserId);
            return;
        }
        Long senderId = Long.valueOf(fromUserId);
        Long receiverId = message.getReceiverId();
        PrivateChatSession session = privateChatSessionService.getSession(senderId, receiverId);
        if (session == null) {
            log.warn("❌ 用户 {} 和用户 {} 之间没有会话", senderId, receiverId);
            return;
        }

        // 任何一方拉黑了对方，都发不出去
        if (communityMapper.hasBlocked(receiverId, senderId) || communityMapper.hasBlocked(senderId, receiverId)) {
            wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_BLOCKED, null);
            return;
        }
        try {
            contentGuard.message(senderId);
        } catch (BusinessException e) {
            wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_TOO_FAST, SerializeUtil.toJson(e.getData()));
            return;
        }

        String key1 = RedisKeyConstants.buildChatLimitedKey(senderId, receiverId);
        String key2 = RedisKeyConstants.buildChatLimitedKey(receiverId, senderId);
        if (redisService.hasKey(key1)) {
            redisService.increment(key1, 1);
            int val = Integer.parseInt(redisService.get(key1));
            if (val > 3) {
                wsUtil.sendMsg(fromUserId, WsMessageTypeEnum.CHAT_LIMIT, null);
                return ; // 超过限制，发送限制消息
            }
        }
        // 我回了话，对方就不用再等了
        redisService.delete(key2);

        message.setSenderId(senderId);
        message.setSessionId(session.getId());
        PrivateMessage privateMessage = new PrivateMessage();
        BeanUtils.copyProperties(message, privateMessage);
        // 构造传输消息，content为业务对象的JSON
        wsUtil.sendMsg(receiverId.toString(), WsMessageTypeEnum.CHAT, SerializeUtil.toJson(message));

        eventHandler.handleSaveChatMessage(privateMessage);
    }
}
