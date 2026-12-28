package com.yugao.service.business.egg;

import com.yugao.domain.comment.Comment;
import com.yugao.enums.CommentEntityTypeEnum;
import com.yugao.enums.TitleConditionTypeEnum;
import com.yugao.mapper.egg.FloorEggMapper;
import com.yugao.service.business.anonymous.Anonymity;
import com.yugao.service.business.title.badge.AutoBadges;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 不依赖数据库：用一个列表当帖子，里面是每一层是谁盖的 */
class FloorEggsTest {

    private final FloorEggMapper table = mock(FloorEggMapper.class);
    private final Anonymity anonymity = mock(Anonymity.class);
    private final AutoBadges badges = mock(AutoBadges.class);
    private final FloorEggs eggs = new FloorEggs(table, anonymity, badges);

    private final List<Long> floors = new ArrayList<>();
    private final Map<Integer, Long> kept = new HashMap<>();

    @BeforeEach
    void post() {
        when(table.floors(7L)).thenAnswer(call -> floors.size());
        when(table.keep(eq(7L), anyInt(), anyInt(), anyBoolean())).thenAnswer(call ->
                kept.putIfAbsent(call.getArgument(1), floors.get(call.<Integer>getArgument(2))) == null ? 1 : 0);
        when(table.builder(eq(7L), anyInt())).thenAnswer(call -> kept.get(call.<Integer>getArgument(1)));
    }

    private void reply(long user) {
        floors.add(user);
        told(user);
    }

    private void told(long user) {
        Comment comment = new Comment();
        comment.setEntityType(CommentEntityTypeEnum.POST);
        comment.setPostId(7L);
        comment.setUserId(user);
        eggs.replied(comment);
    }

    @Test
    void onlyRoundFloorsCount() {
        for (int floor : new int[]{0, 1, 99, 120, 500, 665, 686, 999, 1020, 1666, 1999})
            assertEquals(0, FloorEggs.milestone(floor), "floor " + floor);
        assertEquals(100, FloorEggs.milestone(100));
        assertEquals(100, FloorEggs.milestone(119));
        assertEquals(666, FloorEggs.milestone(666));
        assertEquals(1000, FloorEggs.milestone(1000));
        assertEquals(3000, FloorEggs.milestone(3004));
    }

    @Test
    void whoeverBuildsTheHundredthFloorGetsTheBadgeOnce() {
        for (int i = 1; i <= 99; i++) reply(1);
        verifyNoInteractions(badges);
        reply(2);
        verify(badges).check(2L, TitleConditionTypeEnum.FLOOR_100);
        // 前面删掉三层，再盖回第 100 层
        floors.subList(0, 3).clear();
        for (int i = 0; i < 6; i++) reply(3);
        verifyNoMoreInteractions(badges);
        assertEquals(Map.of(100, 2L), kept);
    }

    @Test
    void repliesThatArriveTogetherStillLeaveOneBuilder() {
        for (int i = 1; i <= 98; i++) reply(1);
        // 三条差不多同时写进去，写完以后才轮到它们看是第几层
        floors.addAll(List.of(4L, 5L, 6L));
        told(6);
        told(4);
        told(5);
        assertEquals(Map.of(100, 5L), kept);
        verify(badges, times(1)).check(5L, TitleConditionTypeEnum.FLOOR_100);
    }

    @Test
    void anonymousBoardsKeepTheRibbonButGiveNoBadge() {
        when(anonymity.hides(7L)).thenReturn(true);
        for (int i = 1; i <= 100; i++) reply(8);
        assertEquals(Map.of(100, 8L), kept);
        verify(table).keep(7L, 100, 99, true);
        verifyNoInteractions(badges);
    }

    @Test
    void repliesInsideAFloorAreNotFloors() {
        Comment inner = new Comment();
        inner.setEntityType(CommentEntityTypeEnum.POST_COMMENT_FLOOR);
        inner.setPostId(7L);
        eggs.replied(inner);
        verifyNoInteractions(table, badges);
    }

    @Test
    void aFailureNeverReachesTheReply() {
        when(table.floors(7L)).thenThrow(new IllegalStateException());
        assertDoesNotThrow(() -> told(1));
    }
}
