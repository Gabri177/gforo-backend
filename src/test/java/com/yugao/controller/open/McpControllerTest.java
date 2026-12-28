package com.yugao.controller.open;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.security.LoginUser;
import com.yugao.security.TokenUser;
import com.yugao.service.business.connect.SiteAddress;
import com.yugao.service.limiter.VisitorAddress;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 新旧两代规范，各按各的规矩 */
class McpControllerTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String META = "\"_meta\":{\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\",\"io.modelcontextprotocol/clientCapabilities\":{}}";

    private final McpTools tools = mock(McpTools.class);
    private final McpController mcp;
    private MockHttpServletResponse answer;

    McpControllerTest() {
        SiteAddress site = mock(SiteAddress.class);
        when(site.of(any())).thenReturn("https://forum.example");
        when(tools.has("whoami")).thenReturn(true);
        when(tools.list()).thenReturn(List.of(Map.of("name", "whoami")));
        when(tools.run(eq("whoami"), any(), any())).thenReturn(new McpTools.Said("hello", false));
        mcp = new McpController(tools, site, mock(VisitorAddress.class), JSON);
        AccessToken token = new AccessToken();
        token.setId(3L);
        token.setScopes("read");
        signIn(new TokenUser(7L, "someone", token, List.of()));
    }

    private static void signIn(LoginUser user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void signOut() {
        SecurityContextHolder.clearContext();
    }

    private JsonNode send(String method, String body, String... headers) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/api/mcp");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        for (int i = 0; i < headers.length; i += 2)
            request.addHeader(headers[i], headers[i + 1]);
        answer = new MockHttpServletResponse();
        return assertDoesNotThrow(() -> {
            mcp.mcp(request, answer);
            return JSON.readTree(answer.getContentAsByteArray());
        });
    }

    private JsonNode ask(String method, String params, String... headers) {
        return send("POST", "{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"" + method + "\",\"params\":{" + params + "}}", headers);
    }

    private static String[] modern(String method, String... more) {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of("MCP-Protocol-Version", "2026-07-28", "Mcp-Method", method), java.util.Arrays.stream(more)).toArray(String[]::new);
    }

    @Test
    void withoutASignInTheClientLearnsWhereToGo() {
        SecurityContextHolder.clearContext();
        for (String method : List.of("POST", "GET", "DELETE")) {
            send(method, "{}");
            assertEquals(401, answer.getStatus());
            assertEquals("Bearer resource_metadata=\"https://forum.example/.well-known/oauth-protected-resource/mcp\", scope=\"read post react notify\"", answer.getHeader("WWW-Authenticate"));
        }
        assertTrue(send("POST", "{}", "Authorization", "Bearer gf_old").path("error_description").asText().contains("https://forum.example/connect"));
        assertTrue(answer.getHeader("WWW-Authenticate").endsWith(", error=\"invalid_token\""));
        // 网页的登录不算
        signIn(new LoginUser(7L, "someone", null, 3, "device", List.of()));
        send("POST", "{}");
        assertEquals(401, answer.getStatus());
    }

    @Test
    void earlierClientsSayHelloFirst() {
        for (String version : McpController.LEGACY)
            assertEquals(version, ask("initialize", "\"protocolVersion\":\"" + version + "\"").at("/result/protocolVersion").asText());
        JsonNode hello = ask("initialize", "\"protocolVersion\":\"2030-01-01\"");
        assertEquals("2025-11-25", hello.at("/result/protocolVersion").asText());
        assertTrue(hello.at("/result/capabilities/tools").isObject() && hello.at("/result/instructions").asText().contains("whats_new"));
        assertEquals("{\"jsonrpc\":\"2.0\",\"id\":7,\"result\":{}}", ask("ping", "").toString());
        assertEquals("hello", ask("tools/call", "\"name\":\"whoami\"", "MCP-Protocol-Version", "2025-06-18").at("/result/content/0/text").asText());
        assertEquals(-32601, ask("resources/list", "").at("/error/code").asInt());
        assertEquals(200, answer.getStatus());
        assertEquals(-32602, ask("tools/call", "\"name\":\"other\"").at("/error/code").asInt());
    }

    @Test
    void newClientsSayTheVersionEveryTime() {
        JsonNode found = ask("server/discover", META, modern("server/discover"));
        assertEquals("complete", found.at("/result/resultType").asText());
        assertEquals("2026-07-28", found.at("/result/supportedVersions/0").asText());
        assertEquals("public", ask("tools/list", META, modern("tools/list")).at("/result/cacheScope").asText());
        assertEquals("hello", ask("tools/call", META + ",\"name\":\"whoami\"", modern("tools/call", "Mcp-Name", "whoami")).at("/result/content/0/text").asText());
        assertEquals(-32601, ask("ping", META, modern("ping")).at("/error/code").asInt());
        assertEquals(404, answer.getStatus());
        assertEquals(-32602, ask("tools/list", "", modern("tools/list")).at("/error/code").asInt());
        assertEquals(400, answer.getStatus());
        JsonNode wrong = ask("tools/list", META.replace("2026-07-28", "2031-01-01"), "MCP-Protocol-Version", "2031-01-01", "Mcp-Method", "tools/list");
        assertEquals(-32022, wrong.at("/error/code").asInt());
        assertEquals("2031-01-01", wrong.at("/error/data/requested").asText());
        assertEquals(400, answer.getStatus());
    }

    @Test
    void headersAndBodyMustSayTheSame() {
        for (String[] headers : List.of(new String[]{}, modern("tools/list"), modern("tools/call"), modern("tools/call", "Mcp-Name", "other"), modern("tools/call", "Mcp-Name", "=?base64?%?="),
                new String[]{"MCP-Protocol-Version", "2025-11-25", "Mcp-Method", "tools/call", "Mcp-Name", "whoami"})) {
            assertEquals(-32020, ask("tools/call", META + ",\"name\":\"whoami\"", headers).at("/error/code").asInt());
            assertEquals(400, answer.getStatus());
        }
        assertEquals("你好", McpController.decoded("=?base64?5L2g5aW9?="));
        assertEquals("whoami", McpController.decoded("whoami"));
    }

    @Test
    void whatNeedsNoAnswerGetsNone() {
        send("POST", "{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}");
        assertEquals(202, answer.getStatus());
        assertEquals(0, answer.getContentAsByteArray().length);
        send("POST", "{\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}");
        assertEquals(202, answer.getStatus());
    }

    @Test
    void severalAtOnceOnlyInTheOldVersions() {
        String two = "[{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"ping\"},{\"jsonrpc\":\"2.0\",\"method\":\"x\"},{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"nope\"}]";
        assertEquals(2, send("POST", two).size());
        assertEquals(-32600, send("POST", two, "MCP-Protocol-Version", "2025-06-18").at("/error/code").asInt());
        assertEquals(-32600, send("POST", "[]").at("/error/code").asInt());
    }

    @Test
    void nonsenseIsRefused() {
        assertEquals(-32700, send("POST", "{oops").at("/error/code").asInt());
        assertEquals(-32600, send("POST", "\"text\"").at("/error/code").asInt());
        assertEquals(-32600, send("POST", "{\"jsonrpc\":\"2.0\",\"id\":null,\"method\":\"ping\"}").at("/error/code").asInt());
        assertEquals(-32600, send("POST", "{\"id\":1,\"method\":\"ping\"}").at("/error/code").asInt());
        send("POST", "{\"x\":\"" + "a".repeat(260 * 1024) + "\"}");
        assertEquals(413, answer.getStatus());
        send("GET", "");
        assertEquals(405, answer.getStatus());
        assertEquals("POST", answer.getHeader("Allow"));
    }

    @Test
    void pagesOfOtherSitesStayOut() {
        for (String origin : List.of("https://evil.example", "null", "http://localhost.evil.example", "http://localhost@evil.example", "https://forum.example.evil.example", "::"))
            assertFalse(McpController.welcome(origin, "https://forum.example"), origin);
        for (String origin : List.of("https://forum.example", "http://localhost:6274", "http://127.0.0.1", "http://[::1]:80", "vscode-file://vscode-app"))
            assertTrue(McpController.welcome(origin, "https://forum.example"), origin);
        assertTrue(McpController.welcome(null, "https://forum.example"));
    }
}
