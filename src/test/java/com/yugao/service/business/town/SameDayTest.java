package com.yugao.service.business.town;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 不依赖数据库，可以单独运行 */
class SameDayTest {

    private static List<LocalDate> days(String... days) {
        return List.of(days).stream().map(LocalDate::parse).toList();
    }

    private static final LocalDate TODAY = LocalDate.parse("2026-12-28");

    @Test
    void earlierYearsSinceTheFirstPost() {
        assertEquals(days("2025-12-28", "2024-12-28"), SameDay.years(TODAY, LocalDate.parse("2024-12-28")));
        assertEquals(days("2025-12-28"), SameDay.years(TODAY, LocalDate.parse("2024-12-29")));
        assertEquals(List.of(), SameDay.years(TODAY, LocalDate.parse("2026-01-01")));
    }

    @Test
    void leapDayOnlyMeetsLeapDays() {
        assertEquals(days("2024-02-29", "2020-02-29"), SameDay.years(LocalDate.parse("2028-02-29"), LocalDate.parse("2019-01-01")));
        assertEquals(12, SameDay.years(LocalDate.parse("2028-02-28"), LocalDate.parse("2000-01-01")).size());
    }

    @Test
    void earlierMonthsSkipTheOnesWithoutThatDay() {
        assertEquals(days("2026-10-31", "2026-08-31", "2026-07-31"), SameDay.months(LocalDate.parse("2026-12-31"), LocalDate.parse("2026-06-01")));
        assertEquals(days("2026-11-28"), SameDay.months(TODAY, LocalDate.parse("2026-11-28")));
        // 跨年，最多到去年的今天之前
        assertEquals(11, SameDay.months(LocalDate.parse("2027-03-05"), LocalDate.parse("2020-01-01")).size());
    }
}
