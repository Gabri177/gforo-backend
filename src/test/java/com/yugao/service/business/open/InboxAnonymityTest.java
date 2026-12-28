package com.yugao.service.business.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.yugao.domain.board.Board;
import com.yugao.domain.comment.Comment;
import com.yugao.domain.notification.Notification;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.token.AccessToken;
import com.yugao.domain.user.User;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.EntityTypeEnum;
import com.yugao.enums.NotificationTypeEnum;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.notification.NotificationMapper;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.mapper.system.CommunityMapper;
import com.yugao.security.TokenUser;
import com.yugao.service.builder.VOBuilder;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.search.CommentSearchService;
import com.yugao.service.data.board.BoardService;
import com.yugao.service.data.comment.CommentService;
import com.yugao.service.data.post.DiscussPostService;
import com.yugao.service.data.user.UserService;
import com.yugao.service.handler.PostCards;
import com.yugao.vo.open.Open;
import org.apache.ibatis.annotations.Select;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 收件箱和实时连接里，匿名板块的人也不能被认出来。帖子 9 在匿名板块，10 不在；回复 90、100 在它们里面；7 是写的人，1 是在看的人。 */
class InboxAnonymityTest {

    private static final long ME = 1, WRITER = 7;

    private final AnonymousMapper table = mock(AnonymousMapper.class);
    private final Anonymity anonymity = new Anonymity(table);
    private final CommunityMapper community = mock(CommunityMapper.class);
    private final CommentService comments = mock(CommentService.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final UserService users = mock(UserService.class);
    private final BoardService boards = mock(BoardService.class);
    private final NotificationMapper notices = mock(NotificationMapper.class);
    private final Map<Long, DiscussPost> kept = new HashMap<>();
    private final Map<Long, Comment> replies = new HashMap<>();
    private OpenApi api;

    /** 没给的都用假的填上，构造方法以后多一个少一个也不用改这里 */
    private static <T> T make(Class<T> type, Object... known) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        return type.cast(constructor.newInstance(Arrays.stream(constructor.getParameterTypes())
                .map(need -> Arrays.stream(known).filter(need::isInstance).findFirst().orElseGet(() -> mock(need))).toArray()));
    }

    private static <T> List<T> some(Map<Long, T> all, Collection<Long> ids) {
        return ids.stream().distinct().filter(all::containsKey).map(all::get).toList();
    }

    @BeforeEach
    void set() throws Exception {
        for (long id : new long[]{9, 10}) {
            DiscussPost post = new DiscussPost();
            post.setId(id);
            post.setUserId(ME);
            post.setBoardId(id);
            post.setTitle("post " + id);
            post.setContent("text");
            post.setCreateTime(new Date());
            kept.put(id, post);
            Comment reply = new Comment();
            reply.setId(id * 10);
            reply.setPostId(id);
            reply.setUserId(WRITER);
            reply.setEntityType(CommentEntityTypeEnum.POST);
            reply.setContent("an answer");
            reply.setCreateTime(new Date());
            replies.put(id * 10, reply);
        }
        User writer = new User();
        writer.setId(WRITER);
        writer.setUsername("realname");
        when(users.getUsersByIds(any())).thenReturn(List.of(writer));
        when(table.boards()).thenReturn(List.of(9L));
        when(table.kinds(any())).thenReturn(List.of(new AnonymousMapper.Kind(9L, true), new AnonymousMapper.Kind(10L, false)));
        when(table.aliases(any())).thenReturn(List.of(new AnonymousMapper.Alias(9L, WRITER, 5)));
        when(posts.getDiscussPostsByIds(any())).thenAnswer(call -> some(kept, call.getArgument(0)));
        when(comments.findCommentsByIds(any())).thenAnswer(call -> some(replies, call.getArgument(0)));
        when(comments.postIdsOf(any())).thenReturn(Map.of(90L, 9L, 100L, 10L));
        when(boards.getAllBoard(StatusEnum.NORMAL)).thenReturn(kept.keySet().stream().map(id -> {
            Board board = new Board();
            board.setId(id);
            return board;
        }).toList());
        when(notices.selectBatchIds(any())).thenReturn(List.of(notice(1, 9, EntityTypeEnum.POST), notice(2, 90, EntityTypeEnum.COMMENT),
                notice(3, 10, EntityTypeEnum.POST), notice(4, 100, EntityTypeEnum.COMMENT)));
        when(community.blockedIds(ME)).thenReturn(List.of());

        VOBuilder builder = make(VOBuilder.class, anonymity, posts, comments, users);
        api = make(OpenApi.class, builder, notices, community, make(PostCards.class, posts, boards, builder), make(CommentSearchService.class, users, posts, anonymity));
    }

    private static Notification notice(long id, long entity, EntityTypeEnum type) {
        Notification notice = new Notification();
        notice.setId(id);
        notice.setSenderId(WRITER);
        notice.setTargetId(ME);
        notice.setType(NotificationTypeEnum.LIKE);
        notice.setEntityId(entity);
        notice.setEntityType(type);
        notice.setCreateTime(new Date());
        return notice;
    }

    private Map<Long, Open.Notice> read() {
        AccessToken token = new AccessToken();
        token.setId(3L);
        token.setScopes("read,notify");
        Map<Long, Open.Notice> found = new HashMap<>();
        OpenEvents.as(new TokenUser(ME, "me", token, List.of()), () -> found.putAll(api.noticesByIds(List.of(1L, 2L, 3L, 4L))));
        return found;
    }

    private static void hidden(Open.User from) throws Exception {
        assertEquals(5, from.alias());
        assertEquals(true, from.anonymous());
        String said = new ObjectMapper().registerModule(new JavaTimeModule()).writeValueAsString(from);
        assertFalse(said.contains("realname") || said.contains("\"id\":" + WRITER), said);
    }

    @Test
    void noticesFromAnonymousBoardsOnlyHaveTheAlias() throws Exception {
        Map<Long, Open.Notice> found = read();
        assertEquals(List.of(1L, 2L, 3L, 4L), found.keySet().stream().sorted().toList());
        hidden(found.get(1L).from());
        hidden(found.get(2L).from());
        assertEquals("realname", found.get(3L).from().username());
        assertEquals("realname", found.get(4L).from().username());
    }

    @Test
    void deletingDoesNotTakeTheMaskOff() throws Exception {
        // 帖子没了，回复还在；或者两个都没了：不送，更不会带着名字送
        DiscussPost post = kept.remove(9L);
        assertEquals(List.of(3L, 4L), read().keySet().stream().sorted().toList());
        replies.remove(90L);
        assertEquals(List.of(3L, 4L), read().keySet().stream().sorted().toList());
        // 只有回复没了
        kept.put(9L, post);
        Map<Long, Open.Notice> left = read();
        assertEquals(List.of(1L, 3L, 4L), left.keySet().stream().sorted().toList());
        hidden(left.get(1L).from());
    }

    @Test
    void blockingDoesNotTellWhichOnesAreTheirs() throws Exception {
        when(community.blockedIds(ME)).thenReturn(List.of(WRITER));
        Map<Long, Open.Notice> found = read();
        // 平常的板块里不再出现，匿名板块里一件都不少
        assertEquals(List.of(1L, 2L), found.keySet().stream().sorted().toList());
        hidden(found.get(1L).from());
        hidden(found.get(2L).from());
    }

    @Test
    void followedRepliesOnlyHaveTheAlias() throws Exception {
        Date now = new Date();
        Map<Long, Open.ReplyHit> found = new HashMap<>();
        AccessToken token = new AccessToken();
        token.setId(3L);
        token.setScopes("read");
        OpenEvents.as(new TokenUser(ME, "me", token, List.of()), () -> found.putAll(api.repliesByRow(List.of(
                new OpenMapper.Reply(90L, 9L, WRITER, "an answer", now), new OpenMapper.Reply(100L, 10L, WRITER, "an answer", now)))));
        hidden(found.get(90L).author());
        assertEquals("realname", found.get(100L).author().username());
        // 帖子查不到了，就不送
        kept.remove(9L);
        assertTrue(api.repliesByRow(List.of(new OpenMapper.Reply(90L, 9L, WRITER, "an answer", now))).isEmpty());
    }

    /** 查新帖和新回复的语句里，匿名板块不看拉黑。真的数据库另外测过，这里防止以后改掉 */
    @Test
    void theQueriesLeaveBlockingOutOfAnonymousBoards() {
        Map<String, String> queries = Arrays.stream(OpenMapper.class.getDeclaredMethods()).filter(method -> method.isAnnotationPresent(Select.class))
                .collect(Collectors.toMap(Method::getName, method -> String.join(" ", method.getAnnotation(Select.class).value())));
        for (String name : List.of("newPosts", "newReplies"))
            assertTrue(queries.get(name).contains("(b.anonymous = 1 OR NOT EXISTS(SELECT 1 FROM user_block"), name);
    }
}
