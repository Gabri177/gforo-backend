package com.yugao.service.business.moderation;

import com.yugao.service.validator.BoardGate;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.moderation.UserMute;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.moderation.UserMuteMapper;
import com.yugao.security.LoginUser;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.permission.BoardPosterService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.validator.CommentValidator;
import com.yugao.vo.moderation.MuteVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class MuteAndLockTest {

    private final UserMuteMapper table = mock(UserMuteMapper.class);
    private final MuteService mutes = new MuteService(table);

    @AfterEach
    void signOut() { SecurityContextHolder.clearContext(); }

    private static UserMute until(long userId, Instant when) {
        UserMute mute = new UserMute();
        mute.setUserId(userId);
        mute.setUntilTime(Date.from(when));
        mute.setReason("刷屏");
        return mute;
    }

    @Test
    void itEndsByItself() {
        assertNull(mutes.current(7L));
        when(table.selectById(7L)).thenReturn(until(7, Instant.now().minusSeconds(1)));
        assertNull(mutes.current(7L));
        assertDoesNotThrow(() -> mutes.check(7L));

        Instant end = Instant.parse("2090-01-02T03:04:05Z");
        when(table.selectById(7L)).thenReturn(until(7, end));
        BusinessException refused = assertThrows(BusinessException.class, () -> mutes.check(7L));
        assertEquals(ResultCodeEnum.USER_MUTED, refused.getResultCode());
        assertEquals(new MuteVO("2090-01-02T03:04:05Z", "刷屏"), refused.getData());

        when(table.selectBatchIds(any())).thenReturn(List.of(until(7, end), until(8, Instant.now().minusSeconds(1))));
        assertEquals(Map.of(7L, new MuteVO("2090-01-02T03:04:05Z", "刷屏")), mutes.current(List.of(7L, 8L, 9L)));
    }

    @Test
    void itLastsAsLongAsChosen() {
        Instant before = Instant.now();
        MuteVO told = mutes.mute(3L, 7L, 24, "  刷屏 ");
        ArgumentCaptor<UserMute> row = ArgumentCaptor.forClass(UserMute.class);
        verify(table).save(row.capture());
        Instant saved = row.getValue().getUntilTime().toInstant();
        assertEquals(told, new MuteVO(saved.toString(), "刷屏"));
        assertEquals(0, saved.getNano());
        assertTrue(Math.abs(Duration.between(before.plus(Duration.ofHours(24)), saved).toSeconds()) <= 2);
        assertEquals(3L, row.getValue().getOperatorId());
        assertEquals("", mutes.mute(3L, 7L, 1, null).reason());
    }

    @Test
    void nobodyRepliesToALockedPostExceptThoseWhoCanLockIt() {
        DiscussPostService posts = mock(DiscussPostService.class);
        CommentService comments = mock(CommentService.class);
        BoardPosterService boards = mock(BoardPosterService.class);
        CommentValidator validator = new CommentValidator(posts, comments, new BoardRights(boards), mock(BoardGate.class));
        DiscussPost post = new DiscussPost();
        post.setId(9L);
        post.setBoardId(4L);
        post.setLocked(true);
        when(posts.getDiscussPostById(9L)).thenReturn(post);
        Comment floor = new Comment();
        floor.setId(50L);
        floor.setPostId(9L);
        floor.setStatus(StatusEnum.NORMAL);
        when(comments.findCommentById(50L)).thenReturn(floor);
        when(boards.getBoardIdsByUserId(7L)).thenReturn(List.of(4L));
        when(boards.getBoardIdsByUserId(8L)).thenReturn(List.of(5L));

        for (Comment reply : List.of(reply(CommentEntityTypeEnum.POST, 9), reply(CommentEntityTypeEnum.POST_FLOOR, 9), reply(CommentEntityTypeEnum.POST_COMMENT_FLOOR, 50))) {
            as(6, 3);
            refused(validator, reply);
            as(8, 2, "post:lock:board");
            refused(validator, reply);
            as(7, 2, "post:lock:board");
            assertDoesNotThrow(() -> validator.check(reply));
            as(3, 1, "post:lock:any");
            assertDoesNotThrow(() -> validator.check(reply));
        }
        post.setLocked(false);
        as(6, 3);
        assertDoesNotThrow(() -> validator.check(reply(CommentEntityTypeEnum.POST, 9)));
    }

    private static void refused(CommentValidator validator, Comment reply) {
        assertEquals(ResultCodeEnum.POST_LOCKED, assertThrows(BusinessException.class, () -> validator.check(reply)).getResultCode());
    }

    private static Comment reply(CommentEntityTypeEnum type, long entity) {
        Comment comment = new Comment();
        comment.setEntityType(type);
        comment.setEntityId(entity);
        comment.setTargetId(0L);
        return comment;
    }

    static void as(long id, int level, String... permissions) {
        LoginUser me = new LoginUser(id, "u" + id, null, level, "device", List.of(permissions));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(me, null, me.getAuthorities()));
    }
}
