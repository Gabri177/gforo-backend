package com.yugao.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.controller.open.OpenErrors;
import com.yugao.security.TokenUser;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;

/**
 * 认自己申请的令牌（gf_ 开头的）。令牌只在开放接口里有用，开放接口也只认令牌，两边互不相通：
 * 改密码、改设置、管理令牌和后台，都不在开放接口里，所以令牌做不了。
 * 万一哪天路径判断漏了，{@link com.yugao.config.OpenOnly} 还会再挡一次。
 */
@RequiredArgsConstructor
public class TokenAuthenticationFilter extends OncePerRequestFilter {

    /** 接口说明，谁都能看 */
    public static final String DESCRIPTION = OpenErrors.PATH + "/openapi.json";
    private static final String BEARER = "Bearer ";

    private final AccessTokens tokens;
    private final VisitorAddress visitorAddress;
    private final ObjectMapper json;
    private final UrlPathHelper paths = new UrlPathHelper();

    /** 请求里带的令牌，不是 gf_ 开头的返回 null。 */
    public static String tokenOf(HttpServletRequest request) {
        return tokenIn(request.getHeader(HttpHeaders.AUTHORIZATION));
    }

    public static String tokenIn(String header) {
        if (header == null || !header.regionMatches(true, 0, BEARER, 0, BEARER.length()))
            return null;
        String token = header.substring(BEARER.length()).strip();
        return token.startsWith(AccessTokens.PREFIX) ? token : null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String path = paths.getPathWithinApplication(request);
        String token = tokenOf(request);
        if (!OpenErrors.covers(path)) {
            if (token == null)
                chain.doFilter(request, response);
            else
                OpenErrors.write(response, json, HttpStatus.FORBIDDEN, OpenErrors.wrongPlace());
            return;
        }
        if (path.equals(DESCRIPTION)) {
            chain.doFilter(request, response);
            return;
        }
        TokenUser user = tokens.authenticate(token);
        if (user == null && path.equals(OpenErrors.MCP)) {
            // 没登录的由它自己回答，要说清楚去哪里登录
            chain.doFilter(request, response);
            return;
        }
        if (user == null) {
            OpenErrors.write(response, json, HttpStatus.UNAUTHORIZED, OpenErrors.unknownToken(token != null));
            return;
        }
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user, null, user.getAuthorities()));
        tokens.used(user, visitorAddress.of(request));
        chain.doFilter(request, response);
    }
}
