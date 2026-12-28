package com.yugao.service.business.open;

import com.yugao.domain.token.AccessToken;
import com.yugao.mapper.open.BookmarkMapper;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.security.TokenUser;
import com.yugao.vo.open.Open;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 上次之后有什么新的：不漏，不倒退，说收到了才往前走。数据库用几个列表代替 */
class InboxTest {

    private final List<OpenMapper.Message> messages = new ArrayList<>();
    private final Map<String, BookmarkMapper.Row> kept = new HashMap<>();
    private final OpenMapper mapper = mock(OpenMapper.class);
    private final OpenApi api = mock(OpenApi.class);
    private final Inbox inbox;

    InboxTest() {
        BookmarkMapper bookmarks = mock(BookmarkMapper.class);
        when(bookmarks.of(anyString())).thenAnswer(call -> kept.get(call.<String>getArgument(0)));
        when(bookmarks.start(anyString(), any(), any())).thenAnswer(call -> kept.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null ? 1 : 0);
        when(bookmarks.forward(anyString(), any(), any())).thenAnswer(call -> {
            BookmarkMapper.Row now = call.getArgument(1);
            kept.merge(call.getArgument(0), now, (old, wanted) -> new BookmarkMapper.Row(Math.max(old.noticeTime(), wanted.noticeTime()),
                    wanted.noticeTime() >= old.noticeTime() ? wanted.noticeId() : old.noticeId(), Math.max(old.messageId(), wanted.messageId()),
                    Math.max(old.postId(), wanted.postId()), Math.max(old.replyId(), wanted.replyId())));
            return 1;
        });
        when(mapper.lastMessage()).thenAnswer(call -> messages.isEmpty() ? 0L : messages.get(messages.size() - 1).id());
        when(mapper.lastPost()).thenReturn(1_000_000L);
        when(mapper.newMessages(anyLong(), anyLong(), anyInt())).thenAnswer(call -> messages.stream().filter(row -> row.id() > call.<Long>getArgument(1)).limit(call.<Integer>getArgument(2)).toList());
        when(api.senders(any())).thenAnswer(call -> call.<List<OpenMapper.Message>>getArgument(0).stream().map(OpenMapper.Message::senderId).distinct()
                .collect(java.util.stream.Collectors.toMap(id -> id, id -> new Open.User(id, "u" + id, null, null, null, null))));
        inbox = new Inbox(new Bookmarks(bookmarks), new OpenEvents(mapper, api));
    }

    @BeforeEach
    void signIn() {
        signIn("read,message,notify", 5L);
    }

    private static void signIn(String scopes, Long connection) {
        AccessToken token = new AccessToken();
        token.setId(1L);
        token.setName("t");
        token.setScopes(scopes);
        token.setConnectionId(connection);
        TokenUser user = new TokenUser(7L, "someone", token, List.of());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
    }

    @AfterEach
    void forget() {
        SecurityContextHolder.clearContext();
    }

    private void arrives(long id, long secondsAgo) {
        messages.add(new OpenMapper.Message(id, 9L, 7L, "m" + id, new Date(System.currentTimeMillis() - secondsAgo * 1000), null));
    }

    private static List<Long> ids(Open.Inbox found) {
        return found.items().stream().map(item -> ((Open.Message) ((Map<?, ?>) item.data()).get("message")).id()).toList();
    }

    @Test
    void theFirstTimeStartsNow() {
        arrives(1, 999_999);
        arrives(2, 60);
        Open.Inbox first = inbox.read(null, 50);
        assertTrue(first.items().isEmpty() && !first.more());
        arrives(3, 10);
        assertEquals(List.of(3L), ids(inbox.read(null, 50)));
    }

    @Test
    void nothingIsLostWhenItBreaksBeforeTheConfirmation() {
        inbox.read(null, 50);
        for (int id = 1; id <= 5; id++)
            arrives(id, 60);
        Open.Inbox page = inbox.read(null, 2);
        assertEquals(List.of(1L, 2L), ids(page));
        assertTrue(page.more());
        assertEquals(List.of(1L, 2L), ids(inbox.read(null, 2)), "没有说收到，再来一次还是这些");
        assertEquals(List.of(3L, 4L), ids(inbox.read(page.next(), 2)), "往后翻，书签不动");
        assertEquals(List.of(1L, 2L), ids(inbox.read(null, 2)));
        inbox.seen(page.next());
        page = inbox.read(null, 50);
        assertEquals(List.of(3L, 4L, 5L), ids(page));
        assertFalse(page.more());
        // 也可以只说收到了其中一件
        inbox.seen(page.items().get(1).id());
        assertEquals(List.of(5L), ids(inbox.read(null, 50)));
    }

    @Test
    void theBookmarkNeverGoesBackOrIntoTheFuture() {
        inbox.read(null, 50);
        for (int id = 1; id <= 3; id++)
            arrives(id, 60);
        Open.Inbox all = inbox.read(null, 50);
        inbox.seen(all.next());
        inbox.seen(all.items().get(0).id());
        assertTrue(inbox.read(null, 50).items().isEmpty());
        inbox.seen("999999999999999.9.999999.9.9");
        arrives(4, 10);
        assertEquals(List.of(4L), ids(inbox.read(null, 50)));
        for (String wrong : new String[]{"", "1.2.3", "a.b.c.d.e", "1.2.3.4.5.6", "-1.2.3.4.5"})
            assertThrows(OpenApi.Refused.class, () -> inbox.seen(wrong));
    }

    /** 全站的帖子只往回找最近的 2000 条，不能悄悄少了 */
    @Test
    void saysWhenOlderPostsWereLeftOut() {
        long now = System.currentTimeMillis();
        String old = now + ".0.0.10.0", recent = now + ".0.0.999000.0";
        assertEquals(List.of("post"), inbox.read(old, 50).skipped());
        assertEquals(List.of(), inbox.read(recent, 50).skipped());
        inbox.read(null, 50);
        kept.replaceAll((who, row) -> new BookmarkMapper.Row(row.noticeTime(), row.noticeId(), row.messageId(), 10L, row.replyId()));
        assertEquals(List.of("post"), inbox.read(null, 50).skipped());
        assertEquals(List.of(), inbox.read(null, 50).skipped(), "说一次就够了");
        // 看不到帖子的令牌，不用提帖子
        signIn("message,notify", 6L);
        assertEquals(List.of(), inbox.read(old, 50).skipped());
    }

    /** 编号小的可能晚一点才存好。刚发来的先不给，才不会把它跳过去 */
    @Test
    void whatIsStillArrivingWaits() {
        inbox.read(null, 50);
        arrives(1, 60);
        arrives(2, 0);
        Open.Inbox found = inbox.read(null, 50);
        assertEquals(List.of(1L), ids(found));
        inbox.seen(found.next());
        messages.set(1, new OpenMapper.Message(2L, 9L, 7L, "m2", new Date(System.currentTimeMillis() - 5000), null));
        assertEquals(List.of(2L), ids(inbox.read(null, 50)));
    }

    /** 后来才让它看私信的，从那时开始，不会把以前的倒出来 */
    @Test
    void aNewAbilityStartsWhenItIsGiven() {
        signIn("read", 5L);
        inbox.read(null, 50);
        arrives(1, 60);
        assertTrue(inbox.read(null, 50).items().isEmpty());
        signIn("read,message", 5L);
        assertTrue(inbox.read(null, 50).items().isEmpty());
        arrives(2, 10);
        assertEquals(List.of(2L), ids(inbox.read(null, 50)));
    }

    /** 换了会话还是同一条连接；别的连接和自己动手建的令牌各有各的 */
    @Test
    void eachConnectionHasItsOwn() {
        inbox.read(null, 50);
        signIn("message", 6L);
        inbox.read(null, 50);
        signIn("message", null);
        inbox.read(null, 50);
        arrives(1, 60);
        inbox.seen(inbox.read(null, 50).next());
        assertTrue(inbox.read(null, 50).items().isEmpty());
        signIn("message", 5L);
        assertEquals(List.of(1L), ids(inbox.read(null, 50)));
        assertEquals(java.util.Set.of("c:5", "c:6", "t:1"), kept.keySet());
    }

    /** 几百件看不到的挡在前面，也找得到后面看得到的 */
    @Test
    void hiddenThingsDoNotBlockTheRest() {
        inbox.read(null, 50);
        List<OpenMapper.Notice> notices = new ArrayList<>();
        for (long id = 1; id <= 120; id++)
            notices.add(new OpenMapper.Notice(id, new Date(System.currentTimeMillis() / 1000 * 1000 - 5000 + id)));
        when(mapper.newNotices(anyLong(), any(), anyLong(), any(), anyInt())).thenAnswer(call -> notices.stream().filter(row -> row.createTime().after(call.getArgument(1))).limit(call.<Integer>getArgument(4)).toList());
        when(mapper.lastNotice()).thenReturn(120L);
        kept.computeIfPresent("c:5", (owner, row) -> new BookmarkMapper.Row(row.noticeTime() - 60_000, 0, 0, 0, 0));
        when(api.noticesByIds(any())).thenAnswer(call -> call.<List<Long>>getArgument(0).contains(119L)
                ? Map.of(119L, new Open.Notice(119L, "like", null, null, null, null, null, null, false)) : Map.of());
        Open.Inbox found = inbox.read(null, 50);
        assertEquals(1, found.items().size());
        assertFalse(found.more());
    }
}
