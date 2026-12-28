package com.yugao.service.business.play.prophecy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.ProphecyMapper;
import com.yugao.mapper.play.ProphecyMapper.Count;
import com.yugao.mapper.play.ProphecyMapper.Prophecy;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.business.title.badge.AutoBadges;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class PropheciesTest {

    private static final long POST = 9, AUTHOR = 1, READER = 2;
    /** 上海 3 月 1 日零点 */
    private static final Instant CHECK = Instant.parse("2026-02-28T16:00:00Z"), SETTLE = CHECK.plus(Duration.ofDays(3));

    private final ProphecyMapper table = mock(ProphecyMapper.class);
    private final PlayGate gate = mock(PlayGate.class);
    private final PlayNotifier notices = mock(PlayNotifier.class);
    private final AutoBadges badges = mock(AutoBadges.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final Prophecies prophecies = new Prophecies(table, gate, notices, badges, mock(ContentGuard.class), transaction);
    private final DiscussPost post = new DiscussPost();

    @BeforeEach
    void setUp() {
        prophecies.zone = ZoneId.of("Asia/Shanghai");
        post.setId(POST);
        post.setUserId(AUTHOR);
        post.setTitle("明天会下雨");
        when(gate.see(POST, PlayKindEnum.PROPHECY)).thenReturn(post);
        when(transaction.execute(any())).thenAnswer(call -> call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        stored("OPEN", null);
    }

    private void at(Instant time) {
        prophecies.clock = Clock.fixed(time, ZoneOffset.UTC);
    }

    private void stored(String phase, String result) {
        Prophecy prophecy = new Prophecy(POST, AUTHOR, "明天会下雨", Date.from(CHECK), Date.from(SETTLE), phase, result);
        when(table.find(POST)).thenReturn(prophecy);
        when(table.lock(POST)).thenReturn(prophecy);
    }

    private static void refused(ResultCodeEnum code, Runnable action) {
        assertEquals(code, assertThrows(BusinessException.class, action::run).getResultCode());
    }

    @Test
    void threeVotesAndAMajorityDecide() {
        assertEquals("UNSURE", Prophecies.result(0, 0));
        assertEquals("UNSURE", Prophecies.result(2, 0));
        assertEquals("UNSURE", Prophecies.result(2, 2));
        assertEquals("RIGHT", Prophecies.result(3, 0));
        assertEquals("RIGHT", Prophecies.result(2, 1));
        assertEquals("WRONG", Prophecies.result(1, 2));
    }

    @Test
    void theDayStartsAtMidnightWhereTheForumIs() throws Exception {
        at(Instant.parse("2026-02-28T15:30:00Z")); // 上海 2 月 28 日 23:30
        prophecies.create(post, new ObjectMapper().readTree("{\"date\":\"2026-03-01\",\"statement\":\" \"}"));
        verify(table).add(POST, AUTHOR, "明天会下雨", Date.from(CHECK), Date.from(SETTLE));
        for (String date : List.of("2026-02-28", "2027-03-02", "tomorrow", ""))
            refused(ResultCodeEnum.PROPHECY_DATE, () -> prophecies.check(new ObjectMapper().createObjectNode().put("date", date), AUTHOR));
    }

    @Test
    void eachVoteHasItsOwnTime() {
        when(table.verdicts(POST)).thenReturn(new Count(POST, 1, 0));
        at(CHECK.minusSeconds(1));
        assertEquals("OPEN", prophecies.believe(POST, READER, true).phase());
        refused(ResultCodeEnum.PROPHECY_NOT_YET, () -> prophecies.judge(POST, READER, true));
        at(CHECK); // 定时任务还没跑，也已经能投了
        assertEquals("CHECKING", prophecies.judge(POST, READER, true).phase());
        refused(ResultCodeEnum.PROPHECY_NOT_YET, () -> prophecies.believe(POST, READER, false));
        at(SETTLE);
        refused(ResultCodeEnum.PROPHECY_NOT_YET, () -> prophecies.judge(POST, READER, false));
        assertEquals("COUNTING", prophecies.view(post, READER).phase());
    }

    @Test
    void theAuthorNeverVotes() {
        at(CHECK);
        refused(ResultCodeEnum.PROPHECY_OWN, () -> prophecies.judge(POST, AUTHOR, true));
        at(CHECK.minusSeconds(60));
        refused(ResultCodeEnum.PROPHECY_OWN, () -> prophecies.believe(POST, AUTHOR, true));
        verify(table, never()).judge(any(), any(), anyBoolean());
    }

    @Test
    void theCountIsHiddenUntilYouHaveVoted() {
        at(CHECK);
        when(table.verdicts(POST)).thenReturn(new Count(POST, 4, 1));
        when(table.verdict(any(), any())).thenReturn(null);
        assertNull(prophecies.view(post, READER).right());
        assertEquals(5, prophecies.view(post, READER).voters());
        assertNull(prophecies.view(post, null).wrong());
        assertEquals(4, prophecies.view(post, AUTHOR).right());
        when(table.verdict(POST, READER)).thenReturn(false);
        assertEquals(4, prophecies.view(post, READER).right());
    }

    @Test
    void onlyOneServerCallsThePeople() {
        at(CHECK);
        when(table.people(POST, AUTHOR, null)).thenReturn(List.of(READER, 3L));
        when(table.startChecking(eq(POST), any(), any())).thenReturn(1, 0);
        prophecies.startChecking(POST);
        prophecies.startChecking(POST);
        verify(notices, times(1)).send(AUTHOR, AUTHOR, "PROPHECY_DUE_MINE", java.util.Map.of("title", "明天会下雨"), POST, null);
        verify(notices, times(3)).send(any(), any(), any(), any(), any(), any());
    }

    @Test
    void aRightOneBringsABadgeAndTellsTheBelievers() {
        at(SETTLE);
        when(table.verdicts(POST)).thenReturn(new Count(POST, 3, 1));
        when(table.people(POST, AUTHOR, true)).thenReturn(List.of(READER));
        prophecies.settle(POST);
        verify(table).settle(POST, "RIGHT");
        verify(badges).check(AUTHOR, TitleConditionTypeEnum.PROPHECY);
        verify(notices).send(eq(AUTHOR), eq(READER), eq("PROPHECY_BELIEVED"), any(), eq(POST), isNull());
        // 第二台后端晚一步进来，已经有结果了，什么都不做
        stored("SETTLED", "RIGHT");
        prophecies.settle(POST);
        verify(table, times(1)).settle(any(), any());
        verify(badges, times(1)).check(any(), any());
    }

    @Test
    void aWrongOneBringsNothing() {
        at(SETTLE);
        when(table.verdicts(POST)).thenReturn(new Count(POST, 1, 3));
        prophecies.settle(POST);
        verify(table).settle(POST, "WRONG");
        verifyNoInteractions(badges);
        verify(notices).send(eq(AUTHOR), eq(AUTHOR), eq("PROPHECY_RESULT"), any(), eq(POST), isNull());
        verifyNoMoreInteractions(notices);
    }

    @Test
    void nothingIsSettledEarly() {
        at(SETTLE.minusSeconds(1));
        prophecies.settle(POST);
        verify(table, never()).settle(any(), any());
    }
}
