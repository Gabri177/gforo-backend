package com.yugao.service.business.town;

import java.time.LocalDate;
import java.util.List;
import java.util.function.IntFunction;
import java.util.stream.IntStream;

/** “那年今日”是哪几天。近的在前。 */
public final class SameDay {

    private static final int YEARS = 12, MONTHS = 11;

    private SameDay() {}

    /** 往年的今天。2 月 29 日只找有这一天的年份 */
    public static List<LocalDate> years(LocalDate today, LocalDate first) {
        return back(today, first, YEARS, today::minusYears);
    }

    /** 前几个月的今天。31 日只找有这一天的月份 */
    public static List<LocalDate> months(LocalDate today, LocalDate first) {
        return back(today, first, MONTHS, today::minusMonths);
    }

    /** 那个月没有这一天时，java.time 会换成月底那天，所以要核对一下 */
    private static List<LocalDate> back(LocalDate today, LocalDate first, int most, IntFunction<LocalDate> step) {
        return IntStream.rangeClosed(1, most).mapToObj(step)
                .takeWhile(day -> !day.isBefore(first))
                .filter(day -> day.getDayOfMonth() == today.getDayOfMonth()).toList();
    }
}
