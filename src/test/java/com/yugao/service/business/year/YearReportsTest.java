package com.yugao.service.business.year;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.mapper.year.YearMapper;
import com.yugao.mapper.year.YearMapper.*;
import com.yugao.service.business.like.LikeService;
import com.yugao.service.business.year.YearReports.Report;
import com.yugao.service.handler.UserHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class YearReportsTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    // 上海已经是 2027 年元旦，伦敦还在 2026 年
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-31T17:00:00Z"), SHANGHAI);

    private final YearMapper mapper = mock(YearMapper.class);
    private final LikeService likes = mock(LikeService.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);
    private final Map<String, String> saved = new HashMap<>();
    private final YearReports reports = new YearReports(mapper, likes, mock(UserHandler.class), redis, new ObjectMapper(), CLOCK);

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.get(anyString())).thenAnswer(call -> saved.get(call.<String>getArgument(0)));
        doAnswer(call -> saved.put(call.getArgument(0), call.getArgument(1))).when(values).set(anyString(), anyString(), any());
    }

    private static Slot slot(String kind, String utc, int times, long chars) {
        return new Slot(kind, Instant.parse(utc).getEpochSecond() / 1800, times, chars);
    }

    @Test
    void aYearStartsAndEndsAtMidnightInShanghai() {
        reports.report(1L, 2026);
        verify(mapper).slots(eq(1L), eq(Instant.parse("2025-12-31T16:00:00Z").getEpochSecond()), eq(Instant.parse("2026-12-31T16:00:00Z").getEpochSecond()), anyString());
    }

    @Test
    void newYearComesWithShanghaiToo() {
        assertDoesNotThrow(() -> reports.report(1L, 2027));
        assertEquals(ResultCodeEnum.YEAR_NOT_FOUND, assertThrows(BusinessException.class, () -> reports.report(1L, 2028)).getResultCode());
        assertThrows(BusinessException.class, () -> reports.report(1L, 1999));
    }

    @Test
    void hoursAndDaysFollowTheForumClock() {
        when(mapper.slots(any(), anyLong(), anyLong(), any())).thenReturn(List.of(
                slot("POST", "2026-03-01T15:30:00Z", 2, 300), // 上海 23:30
                slot("REPLY", "2026-03-01T16:00:00Z", 3, 60), // 上海第二天 0 点
                slot("REPLY", "2026-03-01T16:30:00Z", 1, 5)));
        Report report = reports.report(1L, 2026);
        assertEquals(2, report.posts());
        assertEquals(4, report.replies());
        assertEquals(365, report.chars());
        assertEquals(2, report.days());
        assertEquals(2, report.hours().get(23));
        assertEquals(4, report.hours().get(0));
    }

    @Test
    void bestPostHasTheMostLikesThenReplies() {
        when(mapper.slots(any(), anyLong(), anyLong(), any())).thenReturn(List.of(slot("POST", "2026-03-01T15:30:00Z", 4, 1)));
        when(mapper.posts(any(), anyLong(), anyLong())).thenReturn(LongStream.rangeClosed(1, 4).mapToObj(id -> new Post(id, "第 " + id, new Date(id), (int) id)).toList());
        when(likes.countLikePosts(any())).thenReturn(Map.of(2L, 5, 3L, 5));
        Report report = reports.report(1L, 2026);
        assertEquals(3L, report.best().id());
        assertEquals(5, report.best().likes());
        assertEquals(1L, report.first().id());
    }

    @Test
    void onlyTheHighestLevelIsKept() {
        when(mapper.slots(any(), anyLong(), anyLong(), any())).thenReturn(List.of(slot("POST", "2026-03-01T15:30:00Z", 1, 1)));
        when(mapper.badges(any(), anyLong(), anyLong())).thenReturn(List.of(new Badge(9L, "满月工友", null, null, "check_in"), new Badge(3L, "三级", null, null, "exp"), new Badge(2L, "二级", null, null, "exp")));
        Report report = reports.report(1L, 2026);
        assertEquals(List.of(9L, 3L), report.badges().stream().map(Badge::id).toList());
        assertEquals(2, report.badgeCount());
    }

    @Test
    void longestRunOfDays() {
        assertEquals(0, YearReports.longest(List.of()));
        assertEquals(1, YearReports.longest(List.of(LocalDate.of(2026, 5, 1))));
        assertEquals(3, YearReports.longest(List.of(LocalDate.of(2026, 2, 27), LocalDate.of(2026, 2, 28), LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 5), LocalDate.of(2026, 3, 6))));
    }

    @Test
    void countedOnceADayAndQuietYearsAreNotSaved() {
        reports.report(1L, 2026);
        reports.report(1L, 2026);
        verify(mapper, times(2)).slots(any(), anyLong(), anyLong(), any());
        when(mapper.slots(any(), anyLong(), anyLong(), any())).thenReturn(List.of(slot("POST", "2026-03-01T15:30:00Z", 1, 1)));
        Report first = reports.report(2L, 2026);
        assertEquals(first, reports.report(2L, 2026));
        verify(mapper, times(3)).slots(any(), anyLong(), anyLong(), any());
        assertTrue(saved.keySet().contains("year:2:2026:2027-01-01"));
    }
}
