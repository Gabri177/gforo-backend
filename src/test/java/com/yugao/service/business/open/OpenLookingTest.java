package com.yugao.service.business.open;

import com.yugao.enums.TokenScopeEnum;
import com.yugao.mapper.open.OpenMapper;
import com.yugao.security.TokenUser;
import com.yugao.service.business.open.OpenEvents.Looking;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Function;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenLookingTest {

    private final OpenMapper mapper = mock(OpenMapper.class);
    private final OpenApi api = mock(OpenApi.class);
    private final OpenEvents events = new OpenEvents(mapper, api);

    private static TokenUser reader(boolean mayRead) {
        TokenUser me = mock(TokenUser.class);
        when(me.getId()).thenReturn(7L);
        when(me.can(TokenScopeEnum.READ)).thenReturn(mayRead);
        return me;
    }

    private static List<Long> to(long from, long until) {
        return LongStream.rangeClosed(from, until).boxed().toList();
    }

    /** 一边取满了，另一边更后面的要等下一次，不然位置跳过去，中间的就再也送不到了 */
    @Test
    void nothingIsSkippedWhenOneSideIsFull() {
        assertEquals(List.of(1L, 2L, 3L, 5L), OpenEvents.together(List.of(1L, 3L), List.of(2L, 3L, 5L), Function.identity(), 50));
        assertEquals(List.of(1L, 2L, 3L), OpenEvents.together(List.of(1L, 2L, 3L), List.of(2L, 9L), Function.identity(), 3));
        assertEquals(to(1, 50), OpenEvents.together(to(1, 50), to(20, 69), Function.identity(), 50));
        assertEquals(List.of(4L), OpenEvents.together(List.of(4L), List.of(), Function.identity(), 50));
    }

    @Test
    void onlyWhatMayBeReadIsWatched() {
        when(mapper.openBoards(List.of(3L, 4L))).thenReturn(List.of(3L));
        when(mapper.openPosts(List.of(12L))).thenReturn(List.of());
        Looking wanted = new Looking(List.of(3L, 4L), List.of(12L));
        assertEquals(new Looking(List.of(3L), List.of()), events.allowed(reader(true), wanted));
        assertEquals(Looking.NOWHERE, events.allowed(reader(false), wanted));
        assertEquals(Looking.NOWHERE, events.allowed(reader(true), Looking.NOWHERE));
    }

    /** 没在看什么的连接，不多查一次 */
    @Test
    void nobodyLookingCostsNothing() {
        OpenEvents.Progress progress = events.start(null);
        events.next(reader(true), progress, Looking.NOWHERE);
        verify(mapper, never()).newPostsIn(any(), any(), anyLong(), any(), anyInt());
        verify(mapper, never()).newRepliesIn(any(), any(), any(), anyLong(), any(), anyInt());
        events.next(reader(true), progress, new Looking(List.of(), List.of(12L)));
        verify(mapper, never()).newPostsIn(any(), any(), anyLong(), any(), anyInt());
        verify(mapper).newRepliesIn(eq(List.of()), eq(List.of(12L)), eq(7L), anyLong(), any(), anyInt());
    }
}
