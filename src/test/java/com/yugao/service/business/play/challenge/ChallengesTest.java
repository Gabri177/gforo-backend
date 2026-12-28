package com.yugao.service.business.play.challenge;

import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.ChallengeMapper;
import com.yugao.mapper.play.ChallengeMapper.*;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.moderation.MuteService;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.title.badge.AutoBadges;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class ChallengesTest {

    private static final long POST = 9, TEAM = 70, ANA = 2, BEN = 3;
    private static final LocalDate START = LocalDate.of(2026, 3, 1);

    private final ChallengeMapper table = mock(ChallengeMapper.class);
    private final PlayGate gate = mock(PlayGate.class);
    private final PlayNotifier notices = mock(PlayNotifier.class);
    private final AutoBadges badges = mock(AutoBadges.class);
    private final CommunityMapper community = mock(CommunityMapper.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final Challenges challenges = new Challenges(table, gate, notices, badges, mock(ContentGuard.class), mock(MuteService.class), community, posts, mock(UserService.class), transaction);
    private final DiscussPost post = new DiscussPost();

    @BeforeEach
    void setUp() {
        challenges.zone = ZoneId.of("Asia/Shanghai");
        post.setId(POST);
        post.setTitle("一起早睡");
        when(gate.see(POST, PlayKindEnum.CHALLENGE)).thenReturn(post);
        when(gate.enter(POST, PlayKindEnum.CHALLENGE)).thenReturn(post);
        when(posts.getDiscussPostById(POST)).thenReturn(post);
        when(transaction.execute(any())).thenAnswer(call -> call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        when(table.lockTeam(TEAM)).thenReturn(TEAM);
        when(table.myTeam(POST, ANA)).thenReturn(TEAM);
        when(table.lock(POST)).thenReturn(new Challenge(POST, "早睡", 7, 3, 4));
        on(START);
        team(2, 0);
    }

    private void on(LocalDate day) {
        challenges.clock = Clock.fixed(day.atTime(0, 5).atZone(challenges.zone).toInstant(), ZoneOffset.UTC);
    }

    private void team(int members, int today) {
        when(table.team(eq(TEAM), any())).thenReturn(new Team(TEAM, POST, 1, 3, members, START, START.plusDays(1), START.plusDays(6), false, 0, today));
    }

    private static void refused(ResultCodeEnum code, Runnable action) {
        assertEquals(code, assertThrows(BusinessException.class, action::run).getResultCode());
    }

    @Test
    void fourOfFiveDaysAreEnoughAndLatecomersCanStillMakeIt() {
        assertEquals(List.of(6, 12, 17, 24), List.of(7, 14, 21, 30).stream().map(Challenges::needed).toList());
        assertEquals(List.of(2, 3, 5, 7), List.of(7, 14, 21, 30).stream().map(Challenges::joinDays).toList());
        for (int days : List.of(7, 14, 21, 30))
            assertEquals(Challenges.needed(days), days - (Challenges.joinDays(days) - 1), "最晚加入的人一天不落刚好够");
    }

    @Test
    void theGridShowsEveryGapUpToToday() {
        Set<LocalDate> done = Set.of(START, START.plusDays(1), START.plusDays(3));
        assertEquals("1", Challenges.marks(done, START, 1));
        assertEquals("11010", Challenges.marks(done, START, 5));
        assertEquals("0000", Challenges.marks(Set.of(), START, 4));
        assertEquals(1, Challenges.dayOf(START, START, 7));
        assertEquals(7, Challenges.dayOf(START, START.plusDays(6), 7));
        assertEquals(7, Challenges.dayOf(START, START.plusDays(40), 7));
    }

    @Test
    void aDayBeginsAtMidnightWhereTheForumIs() {
        // UTC 还是前一天
        assertEquals(START.minusDays(1), LocalDate.now(challenges.clock));
        challenges.checkIn(POST, ANA, " ");
        verify(table).checkIn(TEAM, ANA, START, null);
    }

    @Test
    void whoeverLosesTheLastSeatIsToldSo() {
        when(table.sit(TEAM, POST, ANA, START)).thenReturn(1);
        when(table.sit(TEAM, POST, BEN, START)).thenReturn(0);
        when(table.join(eq(TEAM), any(), eq(POST), any())).thenReturn(1);
        challenges.join(POST, ANA, TEAM, false);
        refused(ResultCodeEnum.TEAM_FULL, () -> challenges.join(POST, BEN, TEAM, false));
        verify(table, never()).join(eq(TEAM), eq(BEN), any(), any());
    }

    @Test
    void noSeatAnywhereOpensANewTeam() {
        when(table.anyOpen(POST, BEN, START)).thenReturn(null);
        when(table.teamId(POST, 5)).thenReturn(71L);
        when(table.sit(71L, POST, BEN, START)).thenReturn(1);
        when(table.join(eq(71L), eq(BEN), eq(POST), any())).thenReturn(1);
        challenges.join(POST, BEN, null, false);
        verify(table).numbered(POST, 5);
        verify(table).addTeam(POST, 5, 3, START, START.plusDays(1), START.plusDays(6));
    }

    @Test
    void theLastDayEndsOnceEveryoneIsIn() {
        on(START.plusDays(6));
        team(2, 1);
        challenges.checkIn(POST, ANA, null);
        verify(table, never()).end(any());
        team(2, 2);
        when(table.end(TEAM)).thenReturn(1);
        challenges.checkIn(POST, ANA, null);
        verify(table).settle(TEAM, 6);
    }

    @Test
    void onlyOneServerFinishesATeamAndOnlyFinishersHearOfIt() {
        when(table.end(TEAM)).thenReturn(1, 0);
        when(table.members(List.of(TEAM))).thenReturn(List.of(new Member(TEAM, ANA, true), new Member(TEAM, BEN, false)));
        when(table.checkIns(TEAM)).thenReturn(List.of(new CheckIn(ANA, START, null), new CheckIn(ANA, START.plusDays(1), null)));
        challenges.finish(TEAM);
        challenges.finish(TEAM);
        verify(table, times(1)).settle(TEAM, 6);
        verify(badges, times(1)).check(ANA, TitleConditionTypeEnum.CHALLENGE);
        verify(notices).send(ANA, ANA, "CHALLENGE_DONE", Map.of("title", "一起早睡", "done", 2L, "days", 7), POST, null);
        verifyNoMoreInteractions(badges, notices);
    }

    @Test
    void aNudgeArrivesOnceADay() {
        when(table.myTeam(POST, BEN)).thenReturn(TEAM);
        when(table.nudge(TEAM, BEN, START, ANA)).thenReturn(1, 0);
        challenges.nudge(POST, ANA, BEN);
        challenges.nudge(POST, ANA, BEN);
        verify(notices, times(1)).send(ANA, BEN, "CHALLENGE_NUDGE", Map.of("title", "一起早睡"), POST, null);
        when(table.checkedIn(TEAM, BEN, START)).thenReturn(1);
        refused(ResultCodeEnum.NUDGE_NOT_NEEDED, () -> challenges.nudge(POST, ANA, BEN));
        refused(ResultCodeEnum.TEAM_NOT_IN, () -> challenges.nudge(POST, ANA, 99L));
    }
}
