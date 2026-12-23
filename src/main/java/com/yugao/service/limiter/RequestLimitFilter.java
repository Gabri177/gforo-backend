package com.yugao.service.limiter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.security.LoginUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.util.List;

/** 按 {@link RequestLimits} 数次数，太快了就回 429，并告诉对方还要等几秒。排在认出是谁登录之后。 */
@Slf4j
@RequiredArgsConstructor
public class RequestLimitFilter extends OncePerRequestFilter {

    private final ActionLimiter limiter;
    private final VisitorAddress visitorAddress;
    private final ObjectMapper objectMapper;
    private final UrlPathHelper paths = new UrlPathHelper();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        ActionLimiter.Wait wait = limited(request);
        if (wait == null) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(wait.seconds()));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(new ResultFormat(ResultCodeEnum.TOO_MANY_ACTIONS, wait)));
    }

    private ActionLimiter.Wait limited(HttpServletRequest request) {
        Authentication who = SecurityContextHolder.getContext().getAuthentication();
        Long userId = who != null && who.getPrincipal() instanceof LoginUser user ? user.getId() : null;
        // 用解码后的路径，不然把字母写成 %63 就绕过去了
        List<ActionLimiter.Limit> limits = RequestLimits.of(request.getMethod(), paths.getPathWithinApplication(request), userId != null).stream()
                .map(rule -> new ActionLimiter.Limit("api:" + rule.name(), rule.by() == RequestLimits.By.USER && userId != null ? "u" + userId : visitorAddress.of(request), rule.max(), rule.window()))
                .toList();
        if (limits.isEmpty())
            return null;
        try {
            return limiter.hit(limits);
        } catch (DataAccessException e) {
            log.warn("Rate limits are unavailable: {}", e.getMessage());
            return null;
        }
    }
}
