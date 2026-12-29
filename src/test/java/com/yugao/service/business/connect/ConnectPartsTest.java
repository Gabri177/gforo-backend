package com.yugao.service.business.connect;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.service.business.system.SiteSettings;
import com.yugao.service.limiter.VisitorAddress;
import com.yugao.util.security.SecretCipher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;

import java.net.InetAddress;
import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ConnectPartsTest {

    @TempDir
    Path folder;

    private ConnectionKeys keys(String file) {
        return new ConnectionKeys(new SecretCipher(folder.resolve(file).toString()));
    }

    // —— 令牌
    @Test
    void theSameTurnGivesTheSamePairAndNoOneElseCanMakeIt() {
        ConnectionKeys keys = keys("a");
        ConnectionKeys.Turn turn = new ConnectionKeys.Turn(7, 1, 3, new Date(1_800_000_000_000L));
        assertEquals(keys.refresh(turn), keys.refresh(turn));
        assertTrue(keys.access(turn).matches("gf_[0-9A-Za-z]{43}"));
        assertEquals(turn, keys.read(keys.refresh(turn)));
        assertNull(keys("b").read(keys.refresh(turn)));
        assertNotEquals(keys.access(turn).substring(3), keys.refresh(turn).substring(keys.refresh(turn).length() - 43));
    }

    @Test
    void changingAnyPartOfATokenBreaksIt() {
        ConnectionKeys keys = keys("a");
        String token = keys.refresh(new ConnectionKeys.Turn(7, 0, 3, new Date(1_800_000_000_000L)));
        for (int i = 0; i < token.length(); i++) {
            char other = token.charAt(i) == '1' ? '2' : '1';
            assertNull(keys.read(token.substring(0, i) + other + token.substring(i + 1)), "position " + i);
        }
        assertNull(keys.read(null));
        assertNull(keys.read(""));
        assertNull(keys.read("gr_zzzzzzzzzzzzz_zzzzzz_zzzzzz_zzzzzzzzz_" + "a".repeat(43)));
    }

    @Test
    void theCodePeopleCompareIsEasyToRead() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            String code = Secrets.userCode();
            assertTrue(code.matches("[BCDFGHJKLMNPQRSTVWXZ]{8}"), code);
            seen.add(code);
        }
        assertEquals(500, seen.size());
    }

    /** 标准里的例子（RFC 7636 附录 B） */
    @Test
    void onlyTheRightVerifierProves() {
        assertTrue(Secrets.proves("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        assertFalse(Secrets.proves("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXK", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        assertFalse(Secrets.proves("short", "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        assertFalse(Secrets.proves(null, "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
    }

    // —— 回到哪里
    @ParameterizedTest
    @ValueSource(strings = {"https://claude.ai/api/mcp/auth_callback", "http://localhost/callback", "http://127.0.0.1:33418/", "http://[::1]:80/x", "cursor://anysphere.cursor-mcp/oauth/callback"})
    void allowedAddresses(String address) {
        assertTrue(ReturnAddress.allowed(address));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://example.com/", "https://a.example/#x", "https://me@a.example/", "javascript:alert(1)", "data:text/html,x", "myapp://cb", "http://localhost.evil.example/", "http://127.0.0.2/", "/relative", "https:///x", "", "https://a.example/\u0000"})
    void refusedAddresses(String address) {
        assertFalse(ReturnAddress.allowed(address));
    }

    @ParameterizedTest
    @CsvSource({"http://localhost/callback, http://localhost:5555/callback, true", "http://localhost:1/callback, http://localhost:2/callback, true", "http://localhost/callback, http://127.0.0.1/callback, false",
            "http://localhost/callback, http://localhost/callback2, false", "http://localhost/callback, http://localhost/callback?x=1, false", "https://a.example/cb, https://a.example:8443/cb, false",
            "https://a.example/cb, https://a.example/cb/, false", "https://a.example/cb, https://a.example/cb, true", "http://localhost/callback, http://localhost.evil.example/callback, false"})
    void onlyThePortOfThisComputerMayDiffer(String registered, String asked, boolean same) {
        assertEquals(same, ReturnAddress.matches(registered, asked));
    }

    // —— 名字
    @Test
    void namesAreCleaned() {
        assertEquals("阿哲 的 Mac", ProgramName.clean(" 阿哲\n\t的\u200b\u202e  Mac\u0000", 60));
        assertEquals("", ProgramName.clean("\u200b\u3164\u2800 ", 60));
        assertEquals("😀😀", ProgramName.clean("😀😀😀", 2));
        assertEquals("", ProgramName.clean(null, 5));
        assertTrue(ProgramName.pretends("Ｇ-F o.r_o 命令行"));
        for (String pretender : new String[]{"GFоrо 官方", "GF0RO", "gfóro", "GFORΟ", "论坛官方助手", "GForo 安全检查，请点连上", "Сlaude", "Official Support"})
            assertTrue(ProgramName.pretends(pretender), pretender);
        for (String honest : new String[]{"Claude Code", "Cursor", "阿哲 的 Mac", "Мой MacBook", "Ο υπολογιστής μου", "VS Code 1.99", "MacBook-Pro-9.local", "小助手 🤖"})
            assertFalse(ProgramName.pretends(honest), honest);
        assertTrue(ProgramName.host("gforo.com.account-security-check.evil.com").endsWith("check.evil.com"));
        assertEquals(30, ProgramName.host("gforo.com.account-security-check.evil.com").length());
    }

    // —— 用网址当编号的程序
    @ParameterizedTest
    @CsvSource({"8.8.8.8, true", "127.0.0.1, false", "10.1.2.3, false", "172.18.0.2, false", "192.168.1.1, false", "169.254.169.254, false", "100.64.0.1, false", "0.0.0.0, false", "198.18.0.1, false", "224.0.0.1, false", "255.255.255.255, false",
            "::1, false", "fe80::1, false", "fd00::1, false", "::ffff:10.0.0.1, false", "64:ff9b::a00:1, false", "2002:a00:1::, false", "2001::1, false", "2606:4700::1111, true"})
    void onlyTheOutsideIsVisited(String address, boolean allowed) throws Exception {
        assertEquals(allowed, ClientPages.outside(InetAddress.getByName(address)));
    }

    @ParameterizedTest
    @CsvSource({"https://a.example/x.json, true", "https://a.example/, false", "https://a.example, false", "http://a.example/x, false", "https://a.example:8443/x, false", "https://u@a.example/x, false", "https://a.example/a/../x, false", "https://a.example/x#y, false"})
    void theAddressOfAProgram(String id, boolean proper) {
        assertEquals(proper, ClientPages.proper(URI.create(id), id));
    }

    @Test
    void aPageMustSpeakForItself() throws Exception {
        ObjectMapper json = new ObjectMapper();
        String id = "https://a.example/c.json", good = "{\"client_id\":\"" + id + "\",\"client_name\":\"A\",\"redirect_uris\":[\"http://evil.example/\",\"http://localhost/cb\"]}";
        assertEquals(List.of("http://localhost/cb"), ClientPages.parse(id, json.readTree(good), "").redirects());
        assertNull(ClientPages.parse("https://b.example/c.json", json.readTree(good), ""));
        assertNull(ClientPages.parse(id, json.readTree("{\"client_id\":\"" + id + "\",\"redirect_uris\":[\"http://evil.example/\"]}"), ""));
        assertEquals(Duration.ofMinutes(5), ClientPages.fresh("no-store"));
        assertEquals(Duration.ofMinutes(5), ClientPages.fresh("max-age=0"));
        assertEquals(Duration.ofMinutes(20), ClientPages.fresh("public, max-age=1200"));
        assertEquals(Duration.ofDays(1), ClientPages.fresh("max-age=99999999"));
        assertEquals(Duration.ofHours(1), ClientPages.fresh(""));
    }

    // —— 网站自己的网址
    @Test
    void aVisitorCannotChooseTheAddressOfTheSite() {
        SiteSettings settings = mock(SiteSettings.class);
        when(settings.fileAddress()).thenReturn("https://forum.example");
        SiteAddress site = new SiteAddress(new VisitorAddress(List.of()), settings);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("172.18.0.5");
        assertEquals("https://forum.example", site.of(request));
        request.addHeader(SiteAddress.HEADER, "http://192.168.1.4:3000");
        assertEquals("http://192.168.1.4:3000", site.of(request));
        request.addHeader("X-Forwarded-For", "203.0.113.9");
        assertEquals("https://forum.example", site.of(request));
        // 后台填了网址，就只认填的
        when(settings.address()).thenReturn("https://set.example");
        MockHttpServletRequest near = new MockHttpServletRequest();
        near.setRemoteAddr("172.18.0.5");
        near.addHeader(SiteAddress.HEADER, "http://192.168.1.4:3000");
        assertEquals("https://set.example", site.of(near));
        assertEquals("https://set.example", site.own());
    }
}
