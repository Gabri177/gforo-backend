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
import java.util.Map;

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
        long seconds = secondsToWait(request);
        if (seconds == 0) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(429);
        response.setHeader("Retry-After", String.valueOf(seconds));
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(new ResultFormat(ResultCodeEnum.TOO_MANY_ACTIONS, Map.of("seconds", seconds))));
    }

    private long secondsToWait(HttpServletRequest request) {
        Authentication who = SecurityContextHolder.getContext().getAuthentication();
        Long userId = who != null && who.getPrincipal() instanceof LoginUser user ? user.getId() : null;
        try {
            // 用解码后的路径，不然把字母写成 %63 就绕过去了
            for (RequestLimits.Rule rule : RequestLimits.of(request.getMethod(), paths.getPathWithinApplication(request), userId != null)) {
                String key = rule.by() == RequestLimits.By.USER && userId != null ? "u" + userId : visitorAddress.of(request);
                long seconds = limiter.hit("api:" + rule.name(), key, rule.max(), rule.window());
                // 已经被挡下的，不再算进更长时间的次数里
                if (seconds > 0) return seconds;
            }
        } catch (DataAccessException e) {
            log.warn("Rate limits are unavailable: {}", e.getMessage());
        }
        return 0;
    }
}
