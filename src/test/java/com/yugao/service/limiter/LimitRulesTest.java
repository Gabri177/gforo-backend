package com.yugao.service.limiter;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitRulesTest {

    private static List<String> names(String method, String path, boolean signedIn) {
        return LimitRules.of(method, path, signedIn).stream().map(LimitRules.Rule::name).toList();
    }

    @Test
    void guestsAreLimitedWhereTheyCanSendThings() {
        assertEquals(List.of("captcha", "captcha-hour"), names("GET", "/api/captcha", false));
        assertEquals(List.of("captcha", "captcha-hour"), names("HEAD", "/api/captcha", false));
        assertEquals(List.of("captcha-check"), names("POST", "/api/captcha", false));
        assertEquals(List.of("login", "login-hour"), names("POST", "/api/auth/login", false));
        assertEquals(List.of("forget"), names("POST", "/api/auth/forget-password/123456", false));
        assertEquals(List.of("google"), names("POST", "/api/auth/google/finish", false));
        assertTrue(names("GET", "/api/post/feed", false).isEmpty());
        assertEquals(List.of("find-topics"), names("GET", "/api/topic", false));
        assertEquals(List.of("find-topics"), names("GET", "/api/topic/info", false));
    }

    @Test
    void everythingAMemberChangesIsCounted() {
        assertEquals(List.of("react", "react-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/like/post/1", true));
        assertEquals(List.of("tip", "tip-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/board-proposal/3/back", true));
        assertEquals(List.of("all-changes", "all-changes-day", "all"), names("PUT", "/api/notification/1", true));
        assertEquals(List.of("all"), names("GET", "/api/post/feed", true));
    }

    @Test
    void piecesOfBigFilesAreNotCounted() {
        assertTrue(names("PUT", "/api/file/pieces/abc", true).isEmpty());
        assertTrue(names("GET", "/api/file/raw/abc.mp4", true).isEmpty());
        assertEquals(List.of("upload", "upload-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/file/pieces", true));
    }

    @Test
    void followingAndReportingLiveInTheSameTable() {
        assertEquals(List.of("react", "react-day", "follow", "follow-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/follow/9", true));
        assertEquals(List.of("report", "report-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/report/submit", true));
    }

    /** 名字就是计数用的名字，重名的两条会算到一起。 */
    @Test
    void everyRuleCountsOnItsOwn() {
        List<String> names = LimitRules.REQUESTS.stream().map(LimitRules.Rule::name).toList();
        assertEquals(names.size(), Set.copyOf(names).size());
    }

    @Test
    void aDayAllowsMoreThanAMoment() {
        for (LimitRules.Rule day : LimitRules.REQUESTS)
            if (day.name().endsWith("-day"))
                LimitRules.REQUESTS.stream().filter(rule -> day.name().equals(rule.name() + "-day"))
                        .forEach(rule -> assertTrue(rule.max() < day.max() && rule.window().compareTo(day.window()) < 0, day.name()));
        assertTrue(LimitRules.POST.max() < LimitRules.POST_DAY.max());
        assertTrue(LimitRules.REPLY.max() < LimitRules.REPLY_DAY.max());
        assertTrue(LimitRules.MESSAGE.max() < LimitRules.MESSAGE_DAY.max());
    }
}
