package com.yugao.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.config.OpenOnly;
import com.yugao.controller.open.OpenController;
import com.yugao.controller.token.TokenController;
import com.yugao.domain.token.AccessToken;
import com.yugao.exception.BusinessException;
import com.yugao.security.TokenUser;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.method.HandlerMethod;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TokenAuthenticationFilterTest {

    private static final String GOOD = "gf_" + "a".repeat(43);

    private final AccessTokens tokens = mock(AccessTokens.class);
    private final TokenAuthenticationFilter filter = new TokenAuthenticationFilter(tokens, mock(VisitorAddress.class), new ObjectMapper());

    private static TokenUser user() {
        AccessToken token = new AccessToken();
        token.setId(1L);
        token.setName("t");
        token.setScopes("read");
        return new TokenUser(7L, "someone", token, List.of());
    }

    @AfterEach
    void forget() {
        SecurityContextHolder.clearContext();
    }

    /** 返回状态码，0 是放过去了 */
    private String send(String path, String authorization) throws Exception {
        SecurityContextHolder.clearContext();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (authorization != null)
            request.addHeader("Authorization", authorization);
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return chain.getRequest() != null ? "passed" : response.getStatus() + " " + new ObjectMapper().readTree(response.getContentAsString()).at("/error/code").asText();
    }

    /** 没登录的 agent 要走到 /mcp 里面，那里会告诉它去哪里登录；别的写法不算 */
    @Test
    void theAddressForAgentsAnswersByItself() throws Exception {
        when(tokens.authenticate(GOOD)).thenReturn(user());
        assertEquals("passed", send("/api/mcp", null));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("passed", send("/api/mcp", "Bearer gf_unknown"));
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("passed", send("/api/mcp", "Bearer " + GOOD));
        assertInstanceOf(TokenUser.class, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        for (String path : List.of("/api/mcp/", "/api/mcp/x", "/api/mcpx"))
            assertEquals("403 wrong_place", send(path, "Bearer " + GOOD), path);
    }

    @Test
    void tokensWorkOnlyUnderTheOpenApi() throws Exception {
        when(tokens.authenticate(GOOD)).thenReturn(user());
        for (String path : List.of("/api/user/info", "/api/token", "/api/admin/user", "/api/open/v2/me", "/api/open/v1x", "/api/open", "/"))
            assertEquals("403 wrong_place", send(path, "Bearer " + GOOD), path);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("passed", send("/api/open/v1/me", "Bearer " + GOOD));
        assertInstanceOf(TokenUser.class, SecurityContextHolder.getContext().getAuthentication().getPrincipal());
        // 换个写法也认得出来
        assertEquals("passed", send("/api/open/v1/me", "bearer  " + GOOD + " "));
        assertEquals("403 wrong_place", send("/api/user/info", "bearer " + GOOD));
    }

    @Test
    void theOpenApiTakesNothingElse() throws Exception {
        assertEquals("401 missing_token", send("/api/open/v1/me", null));
        assertEquals("401 missing_token", send("/api/open/v1/me", "Bearer eyJhbGciOi.someone.signed-in"));
        assertEquals("401 invalid_token", send("/api/open/v1/me", "Bearer " + GOOD));
        assertEquals("401 missing_token", send("/api/open/v1/nothing", null));
    }

    @Test
    void theDescriptionIsForEveryoneAndTheSiteIsLeftAlone() throws Exception {
        assertEquals("passed", send("/api/open/v1/openapi.json", null));
        assertEquals("passed", send("/api/user/info", "Bearer eyJhbGciOi.someone.signed-in"));
        assertEquals("passed", send("/api/post/feed", null));
        verifyNoInteractions(tokens);
    }

    /** 就算路径判断漏了，也走不到别的代码里 */
    @Test
    void evenIfThePathCheckFailedOnlyOpenMethodsRun() throws Exception {
        OpenOnly guard = new OpenOnly();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/x");
        HandlerMethod open = new HandlerMethod(mock(OpenController.class), OpenController.class.getMethod("me"));
        HandlerMethod site = new HandlerMethod(mock(TokenController.class), Arrays.stream(TokenController.class.getDeclaredMethods()).filter(one -> !one.isSynthetic()).findFirst().orElseThrow());
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), site), "没有令牌的不管");
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user(), null, user().getAuthorities()));
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), open));
        assertThrows(BusinessException.class, () -> guard.preHandle(request, new MockHttpServletResponse(), site));
        assertThrows(BusinessException.class, () -> guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        request.setDispatcherType(DispatcherType.ERROR);
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), site));
    }
}
