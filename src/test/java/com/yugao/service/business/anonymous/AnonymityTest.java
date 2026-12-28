package com.yugao.service.business.anonymous;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.post.DiscussPost;
import com.yugao.domain.user.User;
import com.yugao.enums.StatusEnum;
import com.yugao.mapper.post.AnonymousMapper;
import com.yugao.vo.user.SimpleUserVO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AnonymityTest {

    private final AnonymousMapper table = mock(AnonymousMapper.class);
    private final Anonymity anonymity = new Anonymity(table);

    private static DiscussPost post(long id, long board, long author) {
        DiscussPost post = new DiscussPost();
        post.setId(id);
        post.setBoardId(board);
        post.setUserId(author);
        return post;
    }

    @Test
    void nothingAboutTheAuthorLeavesTheServer() throws Exception {
        when(table.boards()).thenReturn(List.of(4L));
        when(table.aliases(any())).thenReturn(List.of(new AnonymousMapper.Alias(9L, 70123L, 5)));
        User author = new User();
        author.setId(70123L);
        author.setUsername("realname");
        author.setNickname("真名");
        author.setHeaderUrl("/avatars/face.svg");
        author.setExpPoints(98765);
        author.setStatus(StatusEnum.NORMAL);
        Anonymity.Masks masks = anonymity.of(List.of(post(9, 4, 70123), post(10, 5, 70123)));

        SimpleUserVO hidden = masks.show(9L, 70123L, author);
        String sent = new ObjectMapper().writeValueAsString(hidden);
        for (String secret : List.of("70123", "realname", "真名", "face.svg", "98765"))
            assertFalse(sent.contains(secret), sent);
        assertEquals(5, hidden.getAlias());
        assertEquals("/avatars/6.svg#anon", hidden.getHeaderUrl());
        assertEquals(false, hidden.getMine());
        // 没说过话的人也不能露出来
        assertEquals(-1, masks.show(9L, 8L, author).getAlias());
        // 别的板块照常
        assertEquals("realname", masks.show(10L, 70123L, author).getUsername());
        assertNull(masks.show(10L, 70123L, author).getAlias());
    }

    @Test
    void everyoneKeepsOneAliasPerPost() {
        when(table.hides(9L)).thenReturn(true);
        when(table.has(9L, 7L)).thenReturn(0, 0, 1);
        anonymity.join(9L, 7L);
        // 第一个代号被别人占了，换一个再试
        verify(table, times(2)).give(eq(9L), eq(7L), intThat(alias -> alias >= 0 && alias < Anonymity.ALIASES));
        anonymity.join(10L, 7L);
        verify(table, never()).give(eq(10L), any(), anyInt());
    }

    @Test
    void aPostNobodyLookedUpCountsAsAnonymous() {
        User author = new User();
        author.setId(7L);
        author.setUsername("realname");
        Anonymity.Masks masks = anonymity.of(List.of(post(10, 5, 7)));
        assertFalse(masks.hides(10L));
        assertTrue(masks.hides(11L));
        assertTrue(masks.hides(null));
        assertNull(masks.show(11L, 7L, author).getUsername());
        assertEquals(-1, masks.alias(null, 7L).getAlias());
    }

    @Test
    void deletedPostsStayAnonymous() {
        // 查种类的时候不管删没删，9 在匿名板块，10 不在，11 查不到
        when(table.kinds(any())).thenReturn(List.of(new AnonymousMapper.Kind(9L, true), new AnonymousMapper.Kind(10L, false)));
        when(table.aliases(any())).thenReturn(List.of(new AnonymousMapper.Alias(9L, 7L, 5)));
        Anonymity.Masks masks = anonymity.ofIds(java.util.Arrays.asList(9L, 10L, 11L, null, 9L));
        assertTrue(masks.hides(9L));
        assertEquals(5, masks.alias(9L, 7L).getAlias());
        assertFalse(masks.hides(10L));
        assertTrue(masks.hides(11L));
        verify(table).kinds(List.of(9L, 10L, 11L));
    }
}
