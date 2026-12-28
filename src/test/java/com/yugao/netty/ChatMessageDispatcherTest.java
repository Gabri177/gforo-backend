package com.yugao.netty;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.chat.PrivateMessages;
import com.yugao.service.business.friend.FriendService;
import com.yugao.service.data.chat.UserChatSessionService;
import com.yugao.service.validator.UserValidator;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.vo.moderation.MuteVO;
import com.yugao.domain.chat.PrivateChatSession;
import com.yugao.domain.chat.PrivateMessage;
import com.yugao.enums.WsMessageTypeEnum;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.netty.dispatcher.ChatMessageDispatcher;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.business.push.PushService;
import com.yugao.service.data.chat.PrivateChatSessionService;
import com.yugao.service.data.chat.PrivateMessageService;
import com.yugao.service.handler.NoticeStream;
import com.yugao.service.limiter.Limits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** 不依赖数据库和 Redis，可以单独运行 */
class ChatMessageDispatcherTest {

    private static final String HELLO = "{\"receiverId\":8,\"content\":\"你好\",\"ref\":\"r1\",\"senderId\":99,\"sessionId\":77}";

    private final WsUtil ws = mock(WsUtil.class);
    private final PrivateMessageService messages = mock(PrivateMessageService.class);
    private final NoticeStream notices = mock(NoticeStream.class);
    private final PushService push = mock(PushService.class);
    private final CommunityMapper community = mock(CommunityMapper.class);
    private final Limits limits = mock(Limits.class);
    private final PrivateChatSessionService sessions = mock(PrivateChatSessionService.class);
    private final MuteService mutes = mock(MuteService.class);
    private final FriendService friends = mock(FriendService.class);
    private final PrivateMessages privateMessages = new PrivateMessages(messages, sessions, mock(UserChatSessionService.class), community, friends, mutes, limits,
            mock(UserValidator.class), ws, notices, push);
    private final ChatMessageDispatcher dispatcher = new ChatMessageDispatcher(ws, privateMessages);

    @BeforeEach
    void setUp() {
        PrivateChatSession session = new PrivateChatSession();
        session.setId(5L);
        when(sessions.getSession(7L, 8L)).thenReturn(session);
        when(limits.mayMessage(7L, 8L)).thenReturn(true);
        doAnswer(call -> {
            call.<PrivateMessage>getArgument(0).setId(42L);
            return null;
        }).when(messages).sendMessage(any());
    }

    @Test
    void itIsSavedBeforeAnyoneIsTold() {
        dispatcher.dispatchChatMessage("7", HELLO);
        InOrder order = inOrder(messages, ws, notices, push);
        order.verify(messages).sendMessage(argThat(row -> row.getSenderId() == 7 && row.getReceiverId() == 8 && row.getSessionId() == 5 && row.getContent().equals("你好")
                && row.getVia() == null));
        order.verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_SENT, "{\"ref\":\"r1\",\"messageId\":42,\"sessionId\":5}");
        order.verify(ws).sendMsg(eq("8"), eq(WsMessageTypeEnum.CHAT), argThat(text -> !text.toString().contains("r1")));
        order.verify(notices).changed(8L);
        order.verify(push).messaged(7L, 8L);
    }

    @Test
    void ifItCannotBeSavedOnlyTheSenderHears() {
        doThrow(new IllegalStateException("database is down")).when(messages).sendMessage(any());
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_FAILED, "r1");
        verifyNoMoreInteractions(ws);
        verifyNoInteractions(notices, push);
        verify(limits).messageLost(7L, 8L);
    }

    @Test
    void trouble_after_saving_does_not_look_like_a_failure() {
        doThrow(new IllegalStateException("redis is down")).when(notices).changed(any());
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg(eq("7"), eq(WsMessageTypeEnum.CHAT_SENT), anyString());
        verify(ws, never()).sendMsg(any(), eq(WsMessageTypeEnum.CHAT_FAILED), any());
        verify(limits, never()).messageLost(any(), any());
    }

    @Test
    void whatIsNotAcceptedIsAnswered() {
        dispatcher.dispatchChatMessage("7", "{\"receiverId\":8,\"content\":\"  \",\"ref\":\"r2\"}");
        dispatcher.dispatchChatMessage("7", "{\"receiverId\":9,\"content\":\"没有会话\",\"ref\":\"r3\"}");
        dispatcher.dispatchChatMessage("7", "not json");
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_FAILED, "r2");
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_FAILED, "r3");
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_FAILED, null);

        when(community.hasBlocked(8L, 7L)).thenReturn(true);
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_BLOCKED, null);
        verifyNoInteractions(messages);
        assertTrue(mockingDetails(ws).getInvocations().stream().allMatch(call -> call.getArgument(0).equals("7")));
    }

    @Test
    void someoneWhoIsMutedIsToldUntilWhen() {
        when(mutes.current(7L)).thenReturn(new MuteVO("2030-01-02T03:04:05Z", "刷屏"));
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_MUTED, "{\"until\":\"2030-01-02T03:04:05Z\",\"reason\":\"刷屏\"}");
        verifyNoMoreInteractions(ws);
        verifyNoInteractions(messages, limits);
    }

    @Test
    void someoneWhoOnlyHearsFromFriendsIsNotReached() {
        when(friends.refuses(8L, 7L)).thenReturn(true);
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_FRIENDS_ONLY, null);
        verifyNoMoreInteractions(ws);
        verifyNoInteractions(messages, limits);
        // 新开一个聊天也不行，更不能占掉今天找新朋友的次数
        when(sessions.getSession(7L, 8L)).thenReturn(null);
        assertEquals(ResultCodeEnum.FRIENDS_ONLY, assertThrows(BusinessException.class, () -> privateMessages.open(7L, 8L)).getResultCode());
        verifyNoInteractions(limits);
    }

    /** 从网页的连接发来的，不能自称是哪个令牌代发的 */
    @Test
    void theTagCannotBeForged() {
        dispatcher.dispatchChatMessage("7", "{\"receiverId\":8,\"content\":\"你好\",\"via\":\"客服\"}");
        verify(messages).sendMessage(argThat(row -> row.getVia() == null));
    }

    @Test
    void friendsNeedNotWaitForAnAnswer() {
        when(friends.areFriends(7L, 8L)).thenReturn(true);
        when(limits.mayMessage(7L, 8L)).thenReturn(false);
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(messages).sendMessage(any());
        verify(ws, never()).sendMsg("7", WsMessageTypeEnum.CHAT_LIMIT, null);
    }

    @Test
    void waitingForAnAnswerIsNotAFailure() {
        when(limits.mayMessage(7L, 8L)).thenReturn(false);
        dispatcher.dispatchChatMessage("7", HELLO);
        verify(ws).sendMsg("7", WsMessageTypeEnum.CHAT_LIMIT, null);
        verifyNoMoreInteractions(ws);
        verifyNoInteractions(messages);
    }
}
