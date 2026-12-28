package com.yugao.service.business.play.relay;

import com.yugao.domain.board.Board;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.PlayKindEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.RelayMapper;
import com.yugao.mapper.play.RelayMapper.Passage;
import com.yugao.mapper.play.RelayMapper.Relay;
import com.yugao.mapper.play.RelayMapper.Share;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.moderation.BoardRights;
import com.yugao.service.business.play.PlayGate;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.*;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class RelaysTest {

    private static final long POST = 9, HOST = 1, ANA = 2, BEN = 3;
    private static final Instant END = Instant.parse("2026-03-01T12:00:00Z");

    private final RelayMapper table = mock(RelayMapper.class);
    private final PlayGate gate = mock(PlayGate.class);
    private final PlayNotifier notices = mock(PlayNotifier.class);
    private final BoardRights rights = mock(BoardRights.class);
    private final BoardService boards = mock(BoardService.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final TransactionTemplate transaction = mock(TransactionTemplate.class);
    private final Relays relays = new Relays(table, gate, notices, new Anonymity(mock(AnonymousMapper.class)), mock(ContentGuard.class), rights, boards, posts, mock(UserService.class), transaction);
    private final DiscussPost post = new DiscussPost();
    private final Board board = new Board();

    @BeforeEach
    void setUp() {
        post.setId(POST);
        post.setUserId(HOST);
        post.setBoardId(4L);
        post.setTitle("电梯");
        when(gate.see(POST, PlayKindEnum.RELAY)).thenReturn(post);
        when(gate.speak(eq(POST), eq(PlayKindEnum.RELAY), any())).thenReturn(post);
        when(posts.getDiscussPostById(POST)).thenReturn(post);
        when(boards.getBoardById(4L)).thenReturn(board);
        when(table.write(any(), anyInt(), any(), any(), any())).thenReturn(1);
        when(transaction.execute(any())).thenAnswer(call -> call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
        at(END);
        round(2, END);
    }

    private void at(Instant time) {
        relays.clock = Clock.fixed(time, ZoneOffset.UTC);
    }

    private void round(int round, Instant end) {
        Relay relay = new Relay(POST, 24, 3, round, end == null ? null : Date.from(end), null);
        when(table.lock(POST)).thenReturn(relay);
        when(table.find(POST)).thenReturn(relay);
    }

    private static Passage passage(long id, int round, long writer, boolean chosen) {
        return new Passage(id, POST, round, writer, "门开了", chosen, false, new Date(), 2);
    }

    private static Date later(int hours) {
        return Date.from(END.plus(Duration.ofHours(hours)));
    }

    private static void refused(ResultCodeEnum code, Runnable action) {
        assertEquals(code, assertThrows(BusinessException.class, action::run).getResultCode());
    }

    @Test
    void theBestPassageBecomesTheNextChapter() {
        when(table.best(POST, 2)).thenReturn(passage(20, 2, ANA, false));
        relays.endRound(POST);
        verify(table).choose(20L);
        verify(table).move(POST, 3, later(24), null);
        verify(notices).send(ANA, ANA, "RELAY_CHOSEN", Map.of("title", "电梯", "chapter", 2), POST, null);
    }

    @Test
    void anotherServerFindsTheRoundAlreadyTurned() {
        round(3, END.plus(Duration.ofHours(24)));
        relays.endRound(POST);
        verify(table, never()).move(any(), anyInt(), any(), any());
        verifyNoInteractions(notices);
    }

    @Test
    void anEmptyRoundWaitsForSomeoneInsteadOfEnding() {
        relays.endRound(POST);
        verify(table).move(POST, 2, null, null);
        verifyNoInteractions(notices);
        // 有人写了，才重新开始算时间
        round(2, null);
        relays.write(POST, ANA, 2, "门开了");
        verify(table).move(POST, 2, later(24), null);
    }

    @Test
    void theLastChapterEndsTheStoryAndTellsEveryone() {
        round(3, END);
        when(table.best(POST, 3)).thenReturn(passage(30, 3, BEN, false));
        when(table.contributors(POST)).thenReturn(List.of(new Share(ANA, 2), new Share(BEN, 1)));
        relays.endRound(POST);
        verify(table).move(POST, 4, null, Date.from(END));
        verify(notices).send(ANA, ANA, "RELAY_DONE", Map.of("title", "电梯", "passages", 2), POST, null);
        verify(notices).send(BEN, BEN, "RELAY_DONE", Map.of("title", "电梯", "passages", 1), POST, null);
        verify(notices).send(HOST, HOST, "RELAY_DONE_HOST", Map.of("title", "电梯", "people", 2), POST, null);
        verifyNoMoreInteractions(notices);
    }

    @Test
    void aClosedBoardEndsAStoryNobodyCanContinue() {
        board.setCloseTime(Date.from(Instant.parse("2020-01-01T00:00:00Z")));
        round(2, null);
        relays.endRound(POST);
        verify(table).move(POST, 2, null, Date.from(END));
    }

    @Test
    void aStoryWithoutAnyPassageCannotBeFinished() {
        round(1, END.plusSeconds(60));
        refused(ResultCodeEnum.STORY_EMPTY, () -> relays.finish(POST, HOST));
        refused(ResultCodeEnum.USER_NOT_AUTHORIZED, () -> relays.finish(POST, ANA));
    }

    @Test
    void whatComesAfterTheBellIsNotCounted() {
        refused(ResultCodeEnum.ROUND_OVER, () -> relays.write(POST, ANA, 2, "晚了一步"));
        refused(ResultCodeEnum.ROUND_OVER, () -> relays.vote(POST, ANA, 2, 20L));
        round(3, END.plusSeconds(60));
        refused(ResultCodeEnum.ROUND_OVER, () -> relays.write(POST, ANA, 2, "写的是上一轮"));
        verify(table, never()).write(any(), anyInt(), any(), any(), any());
        verify(table, never()).vote(any(), anyInt(), any(), any());
    }

    @Test
    void onePassageAndNoVoteForYourself() {
        round(2, END.plusSeconds(60));
        when(table.write(any(), anyInt(), any(), any(), any())).thenReturn(0);
        refused(ResultCodeEnum.PASSAGE_WRITTEN, () -> relays.write(POST, ANA, 2, "再来一段"));
        when(table.passage(20L)).thenReturn(passage(20, 2, ANA, false));
        refused(ResultCodeEnum.PASSAGE_OWN, () -> relays.vote(POST, ANA, 2, 20L));
        when(table.passage(10L)).thenReturn(passage(10, 1, BEN, true));
        refused(ResultCodeEnum.PASSAGE_NOT_FOUND, () -> relays.vote(POST, ANA, 2, 10L));
    }

    @Test
    void whoMayTakeAPassageOut() {
        round(2, END.plusSeconds(60));
        when(table.passage(20L)).thenReturn(passage(20, 2, ANA, false));
        refused(ResultCodeEnum.USER_NOT_AUTHORIZED, () -> relays.remove(20L, BEN));
        relays.remove(20L, ANA);
        verify(table).withdraw(20L);
        relays.remove(20L, HOST);
        verify(table).remove(20L);
        // 接进故事里的，楼主也不能删，只有版主可以
        when(table.passage(10L)).thenReturn(passage(10, 1, ANA, true));
        refused(ResultCodeEnum.USER_NOT_AUTHORIZED, () -> relays.remove(10L, HOST));
        when(rights.may("comment:delete", 4L)).thenReturn(true);
        relays.remove(10L, BEN);
        verify(table).remove(10L);
    }
}
