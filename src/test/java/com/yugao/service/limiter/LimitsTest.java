package com.yugao.service.limiter;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.community.CommunitySettings;
import com.yugao.service.business.system.SiteSettings;
import com.yugao.service.limiter.ActionLimiter.Limit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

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

    /** 换着地址来猜同一个账号，都记在账号头上 */
    @Test
    void guessingOnePasswordRunsOutForTheAccount() {
        when(site.loginTries()).thenReturn(5);
        limits.loginTry(7L, "陌生的设备");
        verify(limiter).hit(List.of(new Limit("login-password", 7L, 5, Duration.ofMinutes(15))));
        when(limiter.hit(any())).thenReturn(new Limits.Wait(600, false));
        BusinessException refused = assertThrows(BusinessException.class, () -> limits.loginTry(7L, null));
        assertEquals(ResultCodeEnum.TOO_MANY_WRONG_PASSWORDS, refused.getResultCode());
        assertEquals(new Limits.Wait(600, false), refused.getData());
    }

    /** 别人把次数用完了，本人在自己用过的设备上照样能登录 */
    @Test
    void aKnownDeviceIsCountedOnItsOwn() {
        when(site.loginTries()).thenReturn(5);
        limits.loggedIn(7L, "自己的手机");
        var known = mockingDetails(limiter).getInvocations().stream().filter(call -> call.getMethod().getName().equals("remember")).findFirst().orElseThrow().getArgument(1);
        when(limiter.remembers("login-device", known)).thenReturn(true);
        limits.loginTry(7L, "自己的手机");
        verify(limiter).hit(List.of(new Limit("login-password", known, 5, Duration.ofMinutes(15))));
        // 在别的账号上不算认识
        limits.loginTry(8L, "自己的手机");
        verify(limiter).hit(List.of(new Limit("login-password", 8L, 5, Duration.ofMinutes(15))));
    }

    @Test
    void resettingByMailStartsOver() {
        limits.passwordReset(7L, "新设备");
        verify(limiter, atLeastOnce()).reset("login-password", 7L);
        verify(limiter).remember(eq("login-device"), any(), eq(Duration.ofDays(90)));
    }
}
