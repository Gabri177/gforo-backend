package com.yugao.service.limiter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.controller.open.OpenErrors;
import com.yugao.security.LoginUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.util.Map;

/** 按 {@link LimitRules} 数次数，太快了就回 429，并告诉对方还要等几秒。排在认出是谁登录之后。 */
@RequiredArgsConstructor
public class RequestLimitFilter extends OncePerRequestFilter {

    private final Limits limits;
    private final VisitorAddress visitorAddress;
    private final ObjectMapper objectMapper;
    private final UrlPathHelper paths = new UrlPathHelper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Limits.Wait wait = limited(request);
        if (wait == null) {
            chain.doFilter(request, response);
            return;
        }
        if (OpenErrors.covers(paths.getPathWithinApplication(request))) {
            OpenErrors.limited(response, objectMapper, wait);
            return;
        }
        if (paths.getPathWithinApplication(request).startsWith("/api/oauth/")) {
            // 标准里的格式，不然来登录的程序看不懂
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(wait.seconds()));
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(Map.of("error", "slow_down", "error_description", "Too many tries. Wait " + wait.seconds() + " seconds")));
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(wait.seconds()));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(new ResultFormat(ResultCodeEnum.TOO_MANY_ACTIONS, wait)));
    }

    private Limits.Wait limited(HttpServletRequest request) {
        Authentication who = SecurityContextHolder.getContext().getAuthentication();
        LoginUser login = who != null && who.getPrincipal() instanceof LoginUser user ? user : null;
        // 用解码后的路径，不然把字母写成 %63 就绕过去了
        return limits.request(request.getMethod(), paths.getPathWithinApplication(request), login, () -> visitorAddress.of(request));
    }
}
