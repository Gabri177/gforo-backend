package com.yugao.service.limiter;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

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
        assertEquals(List.of("play", "play-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/play/bounty/9/accept/50", true));
        assertEquals(List.of("play", "play-day", "all-changes", "all-changes-day", "all"), names("PUT", "/api/play/debate/9/A", true));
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

    /** 名字就是计数用的名字。重名的两条会算到一起，所以次数要一样，而且一个请求只能碰到其中一条，不然一次算两次。 */
    @Test
    void rulesWithOneNameCountTogetherButOnlyOnce() {
        for (LimitRules.Rule one : LimitRules.REQUESTS)
            for (LimitRules.Rule other : LimitRules.REQUESTS)
                if (one != other && one.name().equals(other.name())) {
                    assertEquals(List.of(one.max(), one.window(), one.by()), List.of(other.max(), other.window(), other.by()), one.name());
                    assertTrue(Collections.disjoint(one.methods(), other.methods()), one.name());
                }
    }

    /** 用令牌来的，每个令牌有自己的次数，另外和网页上做的事一起算在账号上 */
    @Test
    void theOpenApiHasItsOwnLimitsAndTheOldOnes() {
        assertEquals(List.of("open-read", "all"), names("GET", "/api/open/v1/feed", true));
        assertEquals(List.of("search", "open-read", "all"), names("GET", "/api/open/v1/search", true));
        assertEquals(List.of("open-change", "open-change-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/open/v1/posts", true));
        assertEquals(List.of("react", "react-day", "open-change", "open-change-day", "all-changes", "all-changes-day", "all"), names("PUT", "/api/open/v1/replies/5/like", true));
        assertEquals(List.of("react", "react-day", "follow", "follow-day", "open-change", "open-change-day", "all-changes", "all-changes-day", "all"), names("PUT", "/api/open/v1/users/9/follow", true));
        assertEquals(List.of("upload", "upload-day", "open-change", "open-change-day", "all-changes", "all-changes-day", "all"), names("POST", "/api/open/v1/uploads", true));
        assertTrue(names("PUT", "/api/open/v1/uploads/abc", true).isEmpty());
        assertEquals(LimitRules.By.TOKEN, LimitRules.REQUESTS.stream().filter(rule -> rule.name().equals("open-change")).findFirst().orElseThrow().by());
        assertEquals(List.of("token", "all-changes", "all-changes-day", "all"), names("POST", "/api/token", true));
    }

    /** 说一声“收到了”，不占发帖、点赞的次数 */
    @Test
    void confirmingTheInboxIsNotAChange() {
        assertEquals(List.of("open-inbox"), names("GET", "/api/open/v1/inbox", true));
        assertEquals(List.of("open-inbox"), names("PUT", "/api/open/v1/inbox", true));
    }

    /** 来往本身只算一次；用了哪个工具，那件事的次数由工具去算 */
    @Test
    void talkingToAnAgentHasOneLimitOfItsOwn() {
        assertEquals(List.of("mcp"), names("POST", "/api/mcp", true));
        assertEquals(List.of("mcp"), names("POST", "/api/mcp", false));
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
