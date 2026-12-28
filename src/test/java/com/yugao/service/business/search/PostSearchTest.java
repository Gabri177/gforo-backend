package com.yugao.service.business.search;

import com.yugao.domain.post.DiscussPost;
import com.yugao.mapper.post.PostSearchMapper;
import com.yugao.service.data.post.DiscussPostService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

/** 搜的词怎么变成数据库看得懂的话。 */
class PostSearchTest {

    private final PostSearchMapper mapper = mock(PostSearchMapper.class);
    private final DiscussPostService posts = mock(DiscussPostService.class);
    private final PostSearch search = new PostSearch(mapper, posts);
    private final List<Long> boards = List.of(1L, 2L);

    private List<PostSearchMapper.Query> asked(String keyword) {
        search.search(keyword, boards, 1, 10);
        ArgumentCaptor<PostSearchMapper.Query> asked = ArgumentCaptor.forClass(PostSearchMapper.Query.class);
        verify(mapper, atLeast(0)).count(asked.capture());
        return asked.getAllValues();
    }

    @Test
    void everyWordIsNeeded() {
        assertEquals("+\"数据库\" +\"redis\"", asked("  数据库　redis 数据库").get(0).match());
    }

    @Test
    void aSingleCharacterIsLookedUpWithoutTheIndex() {
        PostSearchMapper.Query query = asked("猫 数据库").get(0);
        assertEquals("+\"数据库\"", query.match());
        assertEquals(List.of("%猫%"), query.shorts());
        assertEquals("", asked("猫").get(2).match());
    }

    @Test
    void symbolsAreJustText() {
        assertEquals("+\"+-><()~*@\"", asked("\"+-><()~*@\"").get(0).match());
        assertEquals("%50\\%\\_a\\\\%", PostSearch.like("50%_a\\"));
        assertTrue(asked("\"\" \"").size() == 1);
    }

    @Test
    void chineseIsLoosenedWhenNothingWasFoundButEnglishIsNot() {
        List<PostSearchMapper.Query> queries = asked("数据库怎么 mysql");
        assertEquals(2, queries.size());
        assertEquals("数据库怎么", queries.get(1).match());
        assertFalse(queries.get(1).strict());
        reset(mapper);
        assertEquals(1, asked("mysql").size());
    }

    @Test
    void keepsTheOrderAndDoesNotReadPagesThatAreNotThere() {
        when(mapper.count(any())).thenReturn(12L);
        when(mapper.ids(any(), anyLong(), anyInt())).thenReturn(List.of(7L, 3L, 9L));
        when(posts.getDiscussPostsByIds(any())).thenReturn(List.of(post(3), post(7)));
        assertEquals(List.of(7L, 3L), search.search("数据库", boards, 2, 10).posts().stream().map(DiscussPost::getId).toList());
        verify(mapper).ids(any(), eq(10L), eq(10));
        PostSearch.Found none = search.search("数据库", boards, 3, 10);
        assertEquals(12, none.total());
        assertTrue(none.posts().isEmpty());
        verify(mapper, times(1)).ids(any(), anyLong(), anyInt());
    }

    @Test
    void nothingToLookForAsksNothing() {
        assertEquals(0, search.search("   ", boards, 1, 10).total());
        assertEquals(0, search.search("数据库", List.of(), 1, 10).total());
        verifyNoInteractions(mapper);
    }

    @Test
    void longTextIsCut() {
        assertEquals(100, PostSearch.words("字".repeat(500)).get(0).length());
        assertEquals(8, PostSearch.words("a1 a2 a3 a4 a5 a6 a7 a8 a9 b1").size());
    }

    private static DiscussPost post(long id) {
        DiscussPost post = new DiscussPost();
        post.setId(id);
        return post;
    }
}
