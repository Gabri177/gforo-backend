package com.yugao.service.limiter;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.community.CommunitySettings;
import com.yugao.service.business.system.SiteSettings;
import com.yugao.service.limiter.ActionLimiter.Limit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class LimitsTest {

    private final ActionLimiter limiter = mock(ActionLimiter.class);
    private final UnansweredChats unanswered = mock(UnansweredChats.class);
    private final CommunitySettings settings = mock(CommunitySettings.class);
    private final SiteSettings site = mock(SiteSettings.class);
    private final Limits limits = new Limits(limiter, unanswered, settings, site);

    @BeforeEach
    void setUp() {
        when(site.mailMinutes()).thenReturn(3);
        when(limiter.first(anyString(), any(), any())).thenReturn(true);
    }

    @Test
    void postsUseWhatTheOwnerSet() {
        when(settings.posts()).thenReturn(2);
        when(settings.dayPosts()).thenReturn(9);
        limits.post(7L, "你好");
        verify(limiter).check(new Limit("post", 7L, 2, Duration.ofMinutes(10)), new Limit("post-day", 7L, 9, Duration.ofDays(1)));
    }

    @Test
    void theSameReplyIsOnlyRefusedInTheSamePlace() {
        limits.reply(7L, "帖子 1", "顶");
        limits.reply(7L, "帖子 2", "顶");
        var marks = mockingDetails(limiter).getInvocations().stream().filter(call -> call.getMethod().getName().equals("first")).map(call -> call.getArgument(1)).distinct().count();
        assertEquals(2, marks);
        when(limiter.first(eq("same-reply"), any(), any())).thenReturn(false);
        assertEquals(ResultCodeEnum.SAME_CONTENT, assertThrows(BusinessException.class, () -> limits.reply(7L, "帖子 1", "顶")).getResultCode());
    }

    @Test
    void anAddressIsTheSameHoweverItIsWritten() {
        limits.mail(" Me@Example.test");
        verify(limiter).first("mail", "me@example.test", Duration.ofMinutes(3));
    }

    @Test
    void noNewChatOnceTheDayIsUsedUp() {
        doThrow(new BusinessException(ResultCodeEnum.TOO_MANY_ACTIONS)).when(limiter).check(new Limit("new-chat-day", 7L, 30, Duration.ofDays(1)));
        assertThrows(BusinessException.class, () -> limits.startChat(7L, 8L));
        verifyNoInteractions(unanswered);
    }
}
