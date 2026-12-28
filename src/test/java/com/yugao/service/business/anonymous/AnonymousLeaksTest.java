package com.yugao.service.business.anonymous;

import com.yugao.converter.CommentConverter;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.report.Report;
import com.yugao.domain.user.User;
import com.yugao.dto.comment.CommentToCommentDTO;
import com.yugao.enums.*;
import com.yugao.event.EventProducer;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.service.base.RedisService;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.like.impl.LikeServiceImpl;
import com.yugao.service.limiter.Limits;
import com.yugao.service.business.title.TitleBusinessService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.notification.NotificationReadService;
import com.yugao.service.data.notification.NotificationService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.EventHandler;
import com.yugao.util.security.SecurityUtils;
import com.yugao.vo.notification.UserNotificationVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 匿名板块里，从旁边绕过去也不能知道是谁写的。帖子 9 在匿名板块，10 不在；7 是写的人，1 是在看的人。 */
class AnonymousLeaksTest {

    private final AnonymousMapper table = mock(AnonymousMapper.class);
    private final Anonymity anonymity = new Anonymity(table);
    private final CommunityMapper community = mock(CommunityMapper.class);
    private final EventProducer events = mock(EventProducer.class);
    private final CommentService comments = mock(CommentService.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final UserService users = mock(UserService.class);
    private MockedStatic<SecurityUtils> login;

    /** 没给的都用假的填上，构造方法以后多一个少一个也不用改这里 */
    private static <T> T make(Class<T> type, Object... known) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        Object[] all = Arrays.stream(constructor.getParameterTypes())
                .map(need -> Arrays.stream(known).filter(need::isInstance).findFirst().orElseGet(() -> mock(need))).toArray();
        return type.cast(constructor.newInstance(all));
    }

    @BeforeEach
    void set() {
        login = mockStatic(SecurityUtils.class);
        login.when(SecurityUtils::mustGetLoginUserId).thenReturn(1L);
        login.when(SecurityUtils::getLoginUserId).thenReturn(1L);
        when(table.hides(9L)).thenReturn(true);
        when(table.hidesReply(90L)).thenReturn(true);
        when(table.kinds(any())).thenReturn(List.of(new AnonymousMapper.Kind(9L, true), new AnonymousMapper.Kind(10L, false)));
        when(table.aliases(any())).thenReturn(List.of(new AnonymousMapper.Alias(9L, 7L, 5)));
        User writer = new User();
        writer.setId(7L);
        writer.setUsername("realname");
        when(users.getUsersByIds(any())).thenReturn(List.of(writer));
    }

    @AfterEach
    void close() {
        login.close();
    }

    private static Comment comment(long id, long post, long author) {
        Comment comment = new Comment();
        comment.setId(id);
        comment.setPostId(post);
        comment.setUserId(author);
        comment.setEntityType(CommentEntityTypeEnum.POST);
        return comment;
    }

    @Test
    void whoIsAnsweredNeverComesFromTheRequest() {
        CommentToCommentDTO dto = new CommentToCommentDTO();
        dto.setEntityType(CommentEntityTypeEnum.POST_COMMENT_FLOOR);
        dto.setEntityId(90L);
        dto.setContent("嗯");
        assertEquals(0L, CommentConverter.toCommentDTOtoComment(dto, 1L).getTargetId());
        assertTrue(Arrays.stream(CommentToCommentDTO.class.getDeclaredFields()).noneMatch(field -> field.getName().equals("targetId")));
    }

    @Test
    void blockingSomebodyDoesNotShowWhichRepliesAreTheirs() throws Exception {
        EventHandler handler = make(EventHandler.class, anonymity, community, events);
        when(community.hasBlocked(7L, 1L)).thenReturn(true);
        handler.notifyComment(7L, comment(100, 10, 1));
        handler.notifyLike(7L, 10L, true);
        verifyNoInteractions(events);
        // 匿名板块里照样通知
        handler.notifyComment(7L, comment(90, 9, 1));
        handler.notifyLike(7L, 9L, true);
        handler.notifyLike(7L, 90L, false);
        verify(events, times(3)).send(any(), eq("7"), any());
    }

    @Test
    void reactionsToo() throws Exception {
        NotificationService notices = mock(NotificationService.class);
        EventHandler handler = make(EventHandler.class, anonymity, community, notices);
        when(community.hasBlocked(7L, 1L)).thenReturn(true);
        handler.notifyReaction(7L, EntityTypeEnum.POST, 10L, ReactionKindEnum.values()[0]);
        verifyNoInteractions(notices);
        handler.notifyReaction(7L, EntityTypeEnum.COMMENT, 90L, ReactionKindEnum.values()[0]);
        verify(notices).addNotification(any());
    }

    @Test
    void publicNumbersStandStill() throws Exception {
        EventHandler handler = make(EventHandler.class, anonymity, community, events);
        handler.handleExpChange(7L, EntityTypeEnum.POST, 9L, 3);
        handler.handleExpChange(7L, EntityTypeEnum.COMMENT, 90L, -1);
        verifyNoInteractions(events);
        handler.handleExpChange(7L, EntityTypeEnum.POST, 10L, 3);
        verify(events).send(any(), eq("7"), any());

        RedisService redis = mock(RedisService.class);
        TitleBusinessService exp = mock(TitleBusinessService.class);
        LikeServiceImpl likes = make(LikeServiceImpl.class, anonymity, redis, exp, posts, comments, mock(Limits.class));
        String received = com.yugao.constants.RedisKeyConstants.buildLikeKeyWithTargetId(7L, LikeTypeEnum.USER);
        DiscussPost hidden = new DiscussPost(), open = new DiscussPost();
        hidden.setId(9L);
        hidden.setUserId(7L);
        open.setId(10L);
        open.setUserId(7L);
        when(posts.getDiscussPostById(9L)).thenReturn(hidden);
        when(posts.getDiscussPostById(10L)).thenReturn(open);
        when(comments.findCommentById(90L)).thenReturn(comment(90, 9, 7));
        when(redis.setIfAbsent(any(), any())).thenReturn(true);
        likes.likePost(9L);
        likes.likeComment(90L);
        verify(redis, never()).increment(eq(received), anyInt());
        verifyNoInteractions(exp);
        likes.likePost(10L);
        verify(redis).increment(eq(received), anyInt());
        verify(exp).addExp(eq(7L), eq(1), any(), eq(EntityTypeEnum.POST), eq(10L));
    }

    private static UserNotificationVO notice(EntityTypeEnum type, long id) {
        UserNotificationVO notice = new UserNotificationVO();
        notice.setId(id);
        notice.setSenderId(7L);
        notice.setEntityType(type);
        notice.setEntityId(id);
        return notice;
    }

    /** 帖子和回复都删掉了：平时的查法什么也查不到，只剩下它们原来在哪 */
    @Test
    void deletingDoesNotTakeTheMaskOff() throws Exception {
        when(posts.getDiscussPostsByIds(any())).thenReturn(List.of());
        when(comments.findCommentsByIds(any())).thenReturn(List.of());
        when(comments.postIdsOf(any())).thenReturn(Map.of(90L, 9L, 100L, 10L));
        NotificationReadService read = mock(NotificationReadService.class);
        VOBuilder builder = make(VOBuilder.class, anonymity, posts, comments, users, read);

        List<UserNotificationVO> list = List.of(notice(EntityTypeEnum.POST, 9), notice(EntityTypeEnum.COMMENT, 90),
                notice(EntityTypeEnum.COMMENT, 404), notice(EntityTypeEnum.COMMENT, 100), notice(EntityTypeEnum.NULL, 0));
        builder.assembleUserNotificationListVO(list, 1L);
        for (int i = 0; i < 3; i++) {
            assertNull(list.get(i).getSenderId(), "senderId " + i);
            assertNull(list.get(i).getAuthor().getUsername(), "author " + i);
        }
        assertEquals(5, list.get(0).getAuthor().getAlias());
        assertEquals(5, list.get(1).getAuthor().getAlias());
        // 平常的板块和管理员发来的，照旧写着是谁
        assertEquals("realname", list.get(3).getAuthor().getUsername());
        assertEquals("realname", list.get(4).getAuthor().getUsername());

        Report report = new Report();
        report.setTargetType(EntityTypeEnum.COMMENT);
        report.setTargetId(90L);
        report.setReporterId(1L);
        when(comments.findCommentsByIds(any())).thenReturn(List.of(comment(90, 9, 7)));
        assertNull(builder.assembleReportInfoVOList(List.of(report)).get(0).getAuthor().getUsername());
    }
}
