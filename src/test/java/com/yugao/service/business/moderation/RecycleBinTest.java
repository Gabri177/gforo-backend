package com.yugao.service.business.moderation;

import com.yugao.service.business.play.Plays;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.domain.brick.BrickAccount;
import com.yugao.domain.brick.BrickLog;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.enums.*;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.brick.BrickAccountMapper;
import com.yugao.mapper.brick.BrickLogMapper;
import com.yugao.mapper.brick.BrickTipMapper;
import com.yugao.mapper.comment.CommentMapper;
import com.yugao.mapper.post.DiscussPostMapper;
import com.yugao.service.business.brick.BrickNotifier;
import com.yugao.service.business.brick.BrickReward;
import com.yugao.service.business.brick.BrickService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.permission.BoardPosterService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.vo.moderation.DeletedPageVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.ZoneId;
import java.util.*;

import static com.yugao.service.business.moderation.MuteAndLockTest.as;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库，可以单独运行 */
class RecycleBinTest {

    private static final long OWNER = 1, ADMIN = 3, MODERATOR = 7, AUTHOR = 100;

    private final DiscussPostMapper postMapper = mock(DiscussPostMapper.class);
    private final CommentMapper commentMapper = mock(CommentMapper.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final CommentService comments = mock(CommentService.class);
    private final BoardPosterService boards = mock(BoardPosterService.class);
    private final PermissionHandler ranks = mock(PermissionHandler.class);
    private final BrickReward bricks = mock(BrickReward.class);
    private final EventHandler events = mock(EventHandler.class);
    private final ModerationNotifier notifier = mock(ModerationNotifier.class);
    private final Plays plays = mock(Plays.class);
    private final RecycleBin bin = new RecycleBin(postMapper, commentMapper, posts, comments, mock(UserService.class), new BoardRights(boards), ranks, bricks, events, notifier, new Anonymity(mock(AnonymousMapper.class)), plays);
    private final DiscussPost post = new DiscussPost();
    private final Comment reply = new Comment();

    @BeforeEach
    void setUp() {
        when(ranks.getUserRoleLevel(OWNER)).thenReturn(0);
        when(ranks.getUserRoleLevel(ADMIN)).thenReturn(1);
        when(ranks.getUserRoleLevel(MODERATOR)).thenReturn(2);
        when(boards.getBoardIdsByUserId(MODERATOR)).thenReturn(List.of(4L));
        post.setId(9L);
        post.setUserId(AUTHOR);
        post.setTitle("便宜卖");
        post.setBoardId(4L);
        post.setStatus(StatusEnum.DELETED);
        post.setDeleteTime(new Date());
        post.setDeleteBy(MODERATOR);
        when(postMapper.selectById(9L)).thenReturn(post);
        when(postMapper.selectBatchIds(any())).thenReturn(List.of(post));
        when(posts.restore(9L)).thenReturn(true, false);
        reply.setId(50L);
        reply.setUserId(AUTHOR);
        reply.setPostId(9L);
        reply.setEntityType(CommentEntityTypeEnum.POST_COMMENT_FLOOR);
        reply.setEntityId(40L);
        reply.setContent("同意");
        reply.setDeleteTime(new Date());
        reply.setDeleteBy(MODERATOR);
        when(comments.findCommentById(50L)).thenReturn(reply);
        when(comments.restore(50L)).thenReturn(true);
        when(comments.findCommentsByIds(any())).thenReturn(List.of());
    }

    @AfterEach
    void signOut() { SecurityContextHolder.clearContext(); }

    private static void refused(ResultCodeEnum code, Executable action) {
        assertEquals(code, assertThrows(BusinessException.class, action).getResultCode());
    }

    @Test
    void whatWasTakenAwayIsGivenBackOnce() {
        as(MODERATOR, 2, "post:delete:board");
        bin.restorePost(9L);
        refused(ResultCodeEnum.NOT_DELETED, () -> bin.restorePost(9L));
        verify(bricks, times(1)).postRestored(9L);
        verify(events, times(1)).handleExpChange(AUTHOR, EntityTypeEnum.POST, 9L, 3);
        verify(notifier, times(1)).send(AUTHOR, "POST_RESTORED", Map.of("postId", 9L, "text", "便宜卖"));
    }

    @Test
    void onlyThoseWhoMayDeleteThereCanRestore() {
        as(MODERATOR, 2, "post:delete:board");
        post.setBoardId(5L);
        refused(ResultCodeEnum.NO_PERMISSION, () -> bin.restorePost(9L));
        refused(ResultCodeEnum.NO_PERMISSION, () -> bin.posts(5L, 1, 10));
        as(AUTHOR, 3, "post:delete:own");
        refused(ResultCodeEnum.NO_PERMISSION, () -> bin.restorePost(9L));
        // 作者自己删的，管理员也恢复不了
        as(OWNER, 0, "post:delete:any");
        post.setDeleteTime(null);
        post.setDeleteBy(null);
        refused(ResultCodeEnum.NOT_DELETED, () -> bin.restorePost(9L));
        verify(posts, never()).restore(any());
    }

    @Test
    void aModeratorCannotUndoWhatAnAdminDecided() {
        post.setDeleteBy(ADMIN);
        as(MODERATOR, 2, "post:delete:board");
        when(postMapper.deleted(List.of(4L), 0, 10)).thenReturn(List.of(post));
        when(postMapper.countDeleted(List.of(4L))).thenReturn(1L);
        DeletedPageVO page = bin.posts(0L, 1, 10);
        assertEquals("RANK", page.items().get(0).getBlockedBy());
        refused(ResultCodeEnum.DELETED_BY_HIGHER, () -> bin.restorePost(9L));
        as(ADMIN, 1, "post:delete:any");
        assertDoesNotThrow(() -> bin.restorePost(9L));
    }

    @Test
    void aReplyComesBackOnlyWhereItCanBeSeen() {
        as(ADMIN, 1, "comment:delete:any");
        when(commentMapper.deleted(null, 0, 10)).thenReturn(List.of(reply));
        assertEquals("POST", bin.replies(0L, 1, 10).items().get(0).getBlockedBy());
        refused(ResultCodeEnum.RESTORE_POST_FIRST, () -> bin.restoreReply(50L));
        post.setStatus(StatusEnum.NORMAL);
        assertEquals("FLOOR", bin.replies(0L, 1, 10).items().get(0).getBlockedBy());
        refused(ResultCodeEnum.RESTORE_FLOOR_FIRST, () -> bin.restoreReply(50L));
        verify(comments, never()).restore(any());

        Comment floor = new Comment();
        floor.setId(40L);
        when(comments.findCommentsByIds(List.of(40L))).thenReturn(List.of(floor));
        assertNull(bin.replies(0L, 1, 10).items().get(0).getBlockedBy());
        bin.restoreReply(50L);
        verify(bricks).commentRestored(50L);
        verify(events).handleExpChange(AUTHOR, EntityTypeEnum.COMMENT, 50L, 1);
        verify(notifier).send(eq(AUTHOR), eq("COMMENT_RESTORED"), eq(Map.of("postId", 9L, "commentId", 50L, "text", "同意")));
    }

    /** 删、恢复、再删，砖每次都对得上，不会越来越多，也不会收不回来 */
    @Test
    void bricksAddUpHoweverOftenItIsDeletedAndRestored() {
        Map<String, BrickLog> log = new HashMap<>();
        BrickAccount account = new BrickAccount();
        account.setUserId(AUTHOR);
        account.setBalance(25L);
        long[] ids = {0};
        BrickAccountMapper accounts = mock(BrickAccountMapper.class);
        BrickLogMapper logs = mock(BrickLogMapper.class);
        when(accounts.lock(AUTHOR)).thenReturn(account);
        when(logs.add(any())).thenAnswer(call -> {
            BrickLog row = call.getArgument(0);
            row.setId(++ids[0]);
            return log.putIfAbsent(row.getUniqueKey() == null ? "row" + ids[0] : row.getUniqueKey(), row) == null ? 1 : 0;
        });
        when(logs.findByKey(any())).thenAnswer(call -> log.get(call.<String>getArgument(0)));
        when(logs.renameKey(any(), any())).thenAnswer(call -> {
            BrickLog row = log.remove(call.<String>getArgument(0));
            if (row == null) return 0;
            log.put(call.getArgument(1), row);
            return 1;
        });
        BrickService service = new BrickService(accounts, new Anonymity(mock(AnonymousMapper.class)), logs, mock(BrickTipMapper.class), mock(BrickNotifier.class), mock(UserService.class), posts, comments);
        ReflectionTestUtils.setField(service, "zone", ZoneId.of("UTC"));

        service.earn(AUTHOR, BrickReasonEnum.POST, "post:9", 9L, "便宜卖");
        assertEquals(30, account.getBalance());
        for (int i = 0; i < 3; i++) {
            service.takeBack("post:9");
            service.takeBack("post:9");
            assertEquals(25, account.getBalance());
            service.giveBack("post:9");
            service.giveBack("post:9");
            assertEquals(30, account.getBalance());
        }
        // 已经花得差不多了，收回多少就还多少
        account.setBalance(2L);
        service.takeBack("post:9");
        assertEquals(0, account.getBalance());
        service.giveBack("post:9");
        assertEquals(2, account.getBalance());
    }
}
