package com.yugao.service.business.play.debate;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.board.Board;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.play.PostDebate;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.DebateSideEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.play.DebateMapper;
import com.yugao.mapper.play.DebateMapper.Line;
import com.yugao.mapper.play.DebateMapper.Speaker;
import com.yugao.mapper.play.DebateMapper.Stand;
import com.yugao.mapper.play.DebateMapper.Tally;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.community.ContentGuard;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.play.PlayNotifier;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.validator.BoardGate;
import com.yugao.vo.play.DebateVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static com.yugao.enums.DebateSideEnum.A;
import static com.yugao.enums.DebateSideEnum.B;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DebatePlayTest {

    private static final long POST = 9, AUTHOR = 1, ANN = 2, BOB = 3, QUIET = 4;

    /** 数据库里的 debate_side，和唯一键、带条件的 UPDATE 一样的规则 */
    private final Map<Long, Stand> stands = new TreeMap<>();
    /** 说过话的人 */
    private final Set<Long> spoke = new HashSet<>();
    private final PostDebate debate = new PostDebate();
    private final DiscussPost post = new DiscussPost();
    private final Board board = new Board();
    private final DebateMapper mapper = mock(DebateMapper.class);
    private final AnonymousMapper anonymous = mock(AnonymousMapper.class);
    private final CommentService comments = mock(CommentService.class);
    private final LikeService likes = mock(LikeService.class);
    private final CommunityMapper community = mock(CommunityMapper.class);
    private final PlayNotifier notifier = mock(PlayNotifier.class);
    private final ContentGuard guard = mock(ContentGuard.class);
    private DebatePlay play;

    @BeforeEach
    void setUp() {
        post.setId(POST);
        post.setUserId(AUTHOR);
        post.setBoardId(5L);
        post.setTitle("甜咸之争");
        board.setId(5L);
        board.setStatus(StatusEnum.NORMAL);
        debate.setPostId(POST);
        debate.setSideA("甜豆花");
        debate.setSideB("咸豆花");
        when(mapper.selectById(POST)).thenReturn(debate);
        when(mapper.choose(eq(POST), anyLong(), any())).thenAnswer(call -> stands.putIfAbsent(call.getArgument(1), new Stand(call.getArgument(2), false)) == null ? 1 : 0);
        when(mapper.change(eq(POST), anyLong(), any())).thenAnswer(call -> {
            Stand now = stands.get(call.<Long>getArgument(1));
            if (now == null || now.switched() || now.side() == call.getArgument(2))
                return 0;
            stands.put(call.getArgument(1), new Stand(call.getArgument(2), true));
            return 1;
        });
        when(mapper.stand(eq(POST), anyLong())).thenAnswer(call -> stands.get(call.<Long>getArgument(1)));
        when(mapper.tally(any())).thenAnswer(call -> Arrays.stream(DebateSideEnum.values()).map(side -> new Tally(POST, side,
                stands.values().stream().filter(stand -> stand.side() == side).count(),
                stands.values().stream().filter(stand -> stand.side() == side && stand.switched()).count())).toList());
        when(mapper.speakers(POST)).thenAnswer(call -> stands.entrySet().stream().filter(entry -> spoke.contains(entry.getKey()))
                .map(entry -> new Speaker(entry.getKey(), entry.getValue().side())).toList());
        DiscussPostService posts = mock(DiscussPostService.class);
        when(posts.getDiscussPostById(POST)).thenReturn(post);
        BoardService boards = mock(BoardService.class);
        when(boards.getBoardById(5L)).thenReturn(board);
        UserService users = mock(UserService.class);
        when(users.getUserById(anyLong())).thenAnswer(call -> {
            User user = new User();
            user.setId(call.getArgument(0));
            user.setUsername("user" + call.getArgument(0));
            return user;
        });
        play = new DebatePlay(mapper, posts, comments, users, boards, new BoardGate(boards), likes, new Anonymity(anonymous), community, guard, mock(RedisService.class), notifier);
    }

    private static JsonNode setting(String json) throws Exception {
        return new ObjectMapper().readTree(json);
    }

    private static void fails(ResultCodeEnum code, org.junit.jupiter.api.function.Executable step) {
        assertEquals(code, assertThrows(BusinessException.class, step).getResultCode());
    }

    @Test
    void sidesMustBeTwoDifferentShortOnes() throws Exception {
        play.check(setting("{\"a\":\"甜豆花\",\"b\":\"咸豆花\",\"days\":0}"), AUTHOR);
        verify(guard).words("甜豆花", "咸豆花");
        play.check(setting("{\"a\":\"" + "长".repeat(20) + "\",\"b\":\"咸\",\"days\":7}"), AUTHOR);
        for (String bad : List.of("{}", "{\"a\":\"甜\",\"b\":\" 甜 \",\"days\":1}", "{\"a\":\"Tea\",\"b\":\"tea\",\"days\":1}", "{\"a\":\"甜\",\"b\":\"\u200b \",\"days\":1}",
                "{\"a\":\"" + "长".repeat(21) + "\",\"b\":\"咸\",\"days\":1}"))
            fails(ResultCodeEnum.DEBATE_SIDES, () -> play.check(setting(bad), AUTHOR));
        fails(ResultCodeEnum.PARAMETER_ERROR, () -> play.check(setting("{\"a\":\"甜\",\"b\":\"咸\",\"days\":2}"), AUTHOR));
        fails(ResultCodeEnum.PARAMETER_ERROR, () -> play.check(setting("{\"a\":\"甜\",\"b\":\"咸\"}"), AUTHOR));
    }

    @Test
    void oneSideEachAndOneSwitch() {
        DebateVO first = play.choose(POST, A, ANN);
        assertEquals(new DebateVO.Score(1, 0, 0, false), first.score());
        assertEquals(A, first.mine());
        assertTrue(first.maySwitch());
        // 又点了一次同一边，不算换
        assertTrue(play.choose(POST, A, ANN).maySwitch());
        play.choose(POST, B, BOB);
        DebateVO moved = play.choose(POST, B, ANN);
        assertEquals(new DebateVO.Score(0, 2, 1, false), moved.score());
        assertFalse(moved.maySwitch());
        assertEquals(B, play.choose(POST, B, ANN).mine());
        fails(ResultCodeEnum.DEBATE_SWITCHED, () -> play.choose(POST, A, ANN));
        assertEquals(new DebateVO.Score(0, 2, 1, false), play.score(POST));
    }

    @Test
    void afterTheEndNobodyCanChoose() {
        play.choose(POST, A, ANN);
        debate.setDeadline(Date.from(Instant.now().minusSeconds(1)));
        fails(ResultCodeEnum.PLAY_OVER, () -> play.choose(POST, B, BOB));
        fails(ResultCodeEnum.PLAY_OVER, () -> play.choose(POST, B, ANN));
        DebateVO view = play.view(post, ANN);
        assertTrue(view.score().over());
        assertFalse(view.maySwitch());
        debate.setDeadline(null);
        board.setCloseTime(Date.from(Instant.now().minusSeconds(1)));
        fails(ResultCodeEnum.BOARD_CLOSED, () -> play.choose(POST, B, BOB));
        assertTrue(play.view(post, null).score().over());
    }

    /** 只选了边没说话的人，别人看不到他选了什么 */
    @Test
    void onlySpeakersAreMarked() {
        play.choose(POST, A, ANN);
        play.choose(POST, B, BOB);
        play.choose(POST, B, QUIET);
        spoke.addAll(Set.of(ANN, BOB));
        DebateVO view = play.view(post, null);
        assertEquals(Map.of("u2", A, "u3", B), view.sides());
        assertNull(view.mine());
        assertEquals(new DebateVO.Score(1, 2, 0, false), view.score());
    }

    @Test
    void onAnonymousBoardsThereAreOnlyAliases() {
        when(anonymous.boards()).thenReturn(List.of(5L));
        when(anonymous.aliases(any())).thenReturn(List.of(new AnonymousMapper.Alias(POST, ANN, 17), new AnonymousMapper.Alias(POST, BOB, 300)));
        play.choose(POST, A, ANN);
        play.choose(POST, B, BOB);
        spoke.addAll(Set.of(ANN, BOB));
        reply(50, ANN, "甜的好", A, 3);
        DebateVO view = play.view(post, BOB);
        assertEquals(Map.of("a17", A, "a300", B), view.sides());
        assertTrue(view.spoke());
        assertFalse(play.view(post, null).spoke());
        assertNull(view.best().get(A).author().getId());
        assertNull(view.best().get(A).author().getUsername());
        assertEquals(17, view.best().get(A).author().getAlias());
    }

    private void reply(long id, long user, String content, DebateSideEnum side, int count) {
        Comment comment = new Comment();
        comment.setId(id);
        comment.setUserId(user);
        comment.setContent(content);
        comment.setStatus(StatusEnum.NORMAL);
        when(comments.findCommentById(id)).thenReturn(comment);
        when(mapper.lines(POST)).thenReturn(List.of(new Line(id, side)));
        when(likes.countLikeComments(any())).thenReturn(Map.of(id, count));
    }

    @Test
    void theStrongestLineOfEachSide() {
        play.choose(POST, A, ANN);
        reply(50, ANN, "甜的好 ||其实我更爱咸的||", A, 0);
        assertTrue(play.view(post, null).best().isEmpty());
        reply(50, ANN, "甜的好 ||其实我更爱咸的||", A, 2);
        DebateVO.Line line = play.view(post, null).best().get(A);
        assertEquals(2, line.likes());
        assertFalse(line.content().contains("咸"));
        when(community.hasBlocked(BOB, ANN)).thenReturn(true);
        assertTrue(play.view(post, BOB).best().isEmpty());
    }

    /** 结果只通知一遍，只告诉楼主和说过话的人，也不写是谁发的 */
    @Test
    void theResultGoesToThoseWhoSpoke() {
        play.choose(POST, A, ANN);
        play.choose(POST, B, QUIET);
        spoke.add(ANN);
        when(mapper.due(any())).thenReturn(List.of(POST));
        when(mapper.finish(eq(POST), any())).thenReturn(1, 0);
        play.finishDue();
        play.finishDue();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, Object>> content = ArgumentCaptor.forClass(Map.class);
        verify(notifier).send(eq(0L), eq(ANN), eq("DEBATE_OVER"), content.capture(), eq(POST), isNull());
        assertEquals(A, content.getValue().get("side"));
        assertEquals(1L, content.getValue().get("votesA"));
        verify(notifier).send(eq(0L), eq(AUTHOR), eq("DEBATE_OVER"), anyMap(), eq(POST), isNull());
        verify(notifier, times(2)).send(anyLong(), anyLong(), any(), anyMap(), any(), any());
        verify(notifier, never()).send(anyLong(), eq(QUIET), any(), anyMap(), any(), any());
    }
}
