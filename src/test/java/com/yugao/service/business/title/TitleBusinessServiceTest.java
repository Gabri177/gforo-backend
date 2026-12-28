package com.yugao.service.business.title;

import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.domain.title.Title;
import com.yugao.domain.user.User;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.title.UserTitleMapper;
import com.yugao.service.business.title.impl.TitleBusinessServiceImpl;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.title.TitleService;
import com.yugao.service.data.title.UserExpLogService;
import com.yugao.service.data.title.UserTitleService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.validator.UserValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TitleBusinessServiceTest {

    private static final Long USER = 7L;

    @Mock UserService userService;
    @Mock UserExpLogService userExpLogService;
    @Mock UserTitleService userTitleService;
    @Mock UserTitleMapper userTitleMapper;
    @Mock TitleService titleService;
    @Mock EventHandler eventHandler;
    @Mock UserValidator userValidator;
    @Mock NotificationService notificationService;
    @Mock AutoBadges autoBadges;
    @InjectMocks TitleBusinessServiceImpl service;

    @BeforeEach
    void levels() {
        lenient().when(titleService.getAllExpTitles()).thenReturn(List.of(level(1, 0), level(2, 100), level(3, 300)));
    }

    private static Title level(long id, int exp) {
        Title title = new Title();
        title.setId(id);
        title.setConditionType(TitleConditionTypeEnum.EXP);
        title.setConditionValue(exp);
        return title;
    }

    private void userHas(int exp, Long... titles) {
        User user = new User();
        user.setId(USER);
        user.setExpPoints(exp);
        when(userService.getUserById(USER)).thenReturn(user);
        when(userTitleService.getTitleIdsByUserId(USER)).thenReturn(List.of(titles));
    }

    @Test
    void jumpingSeveralLevelsGivesAllButNotifiesOnce() {
        userHas(350, 1L);
        when(userTitleMapper.grant(eq(USER), anyLong(), any())).thenReturn(1);
        service.refreshUserExpTitle(USER);
        verify(userTitleMapper).grant(eq(USER), eq(2L), any());
        verify(userTitleMapper).grant(eq(USER), eq(3L), any());
        verify(userTitleMapper).wearIfFollowing(USER, 1L, 3L);
        verify(eventHandler, times(1)).notifyNewTitle(USER, 3L);
    }

    @Test
    void fillingAGapIsSilent() {
        userHas(350, 1L, 3L);
        when(userTitleMapper.grant(eq(USER), anyLong(), any())).thenReturn(1);
        service.refreshUserExpTitle(USER);
        verify(userTitleMapper).grant(eq(USER), eq(2L), any());
        verify(userTitleMapper, never()).wearIfFollowing(any(), any(), any());
        verifyNoInteractions(eventHandler);
    }

    /** 两件事同时发生时，只有真正写进去的那一次才通知 */
    @Test
    void losingTheRaceIsSilent() {
        userHas(120, 1L);
        when(userTitleMapper.grant(eq(USER), eq(2L), any())).thenReturn(0);
        service.refreshUserExpTitle(USER);
        verifyNoInteractions(eventHandler);
    }

    @Test
    void negativeExperienceAndMissingUserAreFine() {
        userHas(-3, 1L);
        service.refreshUserExpTitle(USER);
        service.refreshUserExpTitle(8L);
        verifyNoInteractions(eventHandler, userTitleMapper);
    }

    @Test
    void takingATitleBackAlsoWithdrawsItsNotice() {
        Title award = new Title();
        award.setId(18L);
        award.setConditionType(TitleConditionTypeEnum.SYSTEM);
        when(titleService.getTitleById(18L)).thenReturn(award);
        service.revokeTitle(USER, 18L);
        verify(notificationService).withdraw(USER, 18L, EntityTypeEnum.TITLE);
    }
}
