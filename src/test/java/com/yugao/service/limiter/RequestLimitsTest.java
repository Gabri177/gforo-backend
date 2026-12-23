package com.yugao.service.limiter;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequestLimitsTest {

    private static List<String> names(String method, String path, boolean signedIn) {
        return RequestLimits.of(method, path, signedIn).stream().map(RequestLimits.Rule::name).toList();
    }

    @Test
    void guestsAreLimitedWhereTheyCanSendThings() {
        assertEquals(List.of("captcha", "captcha-hour"), names("GET", "/api/captcha", false));
        assertEquals(List.of("captcha", "captcha-hour"), names("HEAD", "/api/captcha", false));
        assertEquals(List.of("captcha-check"), names("POST", "/api/captcha", false));
        assertEquals(List.of("login", "login-hour"), names("POST", "/api/auth/login", false));
        assertEquals(List.of("forget"), names("POST", "/api/auth/forget-password/123456", false));
        assertTrue(names("GET", "/api/post/feed", false).isEmpty());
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
}
