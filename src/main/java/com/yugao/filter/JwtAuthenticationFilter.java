package com.yugao.filter;

import com.yugao.controller.open.OpenErrors;
import org.springframework.web.util.UrlPathHelper;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.SecurityWhiteListConstants;
import com.yugao.domain.user.User;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import com.yugao.security.LoginUser;
import com.yugao.service.handler.PermissionHandler;
import com.yugao.service.handler.TokenHandler;
import com.yugao.service.handler.UserHandler;
import com.yugao.util.security.JwtUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

// 因为有过滤器 先经过过滤器然后再被Security拦截
// 两个同时起作用5

@Slf4j
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final ObjectMapper objectMapper;
    private final TokenHandler tokenHandler;
    private final PermissionHandler permissionHandler;
    private final UserHandler userHandler;
    private static final AntPathMatcher antPathMatcher = new AntPathMatcher();


    /** 开放接口只认令牌，不认网页的登录，见 TokenAuthenticationFilter */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return OpenErrors.covers(new UrlPathHelper().getPathWithinApplication(request));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain) throws ServletException, IOException {

        String path = request.getRequestURI();
        String token = request.getHeader("Authorization");
        String deviceId = request.getHeader("gforo-deviceId");
        boolean isWhiteListed = Arrays.stream(SecurityWhiteListConstants.URLS)
                .anyMatch(pattern -> antPathMatcher.match(pattern, path));

        if (isWhiteListed) {
            if (token != null && token.startsWith("Bearer ") && deviceId != null) {
                authenticateIfPossible(token, deviceId);
            }
            filterChain.doFilter(request, response);
            return;
        }

        if (token != null && token.startsWith("Bearer ") && deviceId != null) {
            if (authenticateIfPossible(token, deviceId)) {
                filterChain.doFilter(request, response);
                return ;
            }
            String pureToken = token.replace("Bearer ", "");
            String userId = jwtUtil.getUserIdWithToken(pureToken);
            if (userId != null) {
                sendJsonErrorResponse(response, HttpStatus.UNAUTHORIZED.value(), ResultCodeEnum.ACCESSION_EXPIRED);
                return ;
            }
            sendJsonErrorResponse(response, HttpStatus.FORBIDDEN.value(), ResultCodeEnum.ACCESSION_UNAUTHORIZED);
            return ;
        }
        filterChain.doFilter(request, response);
    }

    private boolean authenticateIfPossible(String bearerToken, String deviceId) {
        String token = bearerToken.replace("Bearer ", "");
        String userId = jwtUtil.getUserIdWithToken(token);
        if (userId == null) {
            SecurityContextHolder.clearContext();
            return false;
        }

        boolean verified = tokenHandler.verifyUserAccessToken(token, deviceId);
        if (!verified) {
            SecurityContextHolder.clearContext();
            return false;
        }

        User user = userHandler.getUser(Long.parseLong(userId));
        Integer userLevel = permissionHandler.getUserRoleLevel(user.getId());
        List<String> permissionCodes = permissionHandler.getPermissionCodesByUserId(user.getId());
        LoginUser loginUser = new LoginUser(
                user.getId(),
                user.getUsername(),
                user.getPassword(),
                userLevel,
                deviceId,
                permissionCodes
        );
        UsernamePasswordAuthenticationToken authentication =
                new UsernamePasswordAuthenticationToken(loginUser, null, loginUser.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(authentication);
        return true;
    }


    /**
     * 统一返回 JSON 格式的错误信息
     */
    private void sendJsonErrorResponse(HttpServletResponse response, int code, ResultCodeEnum errorCode) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(code);
        ResultFormat errorResponse = ResultFormat.error(errorCode);
        response.getWriter().write(objectMapper.writeValueAsString(errorResponse));
        response.getWriter().flush();
    }

}
