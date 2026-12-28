package com.yugao.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.SecurityWhiteListConstants;
import com.yugao.filter.TokenAuthenticationFilter;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.filter.JwtAuthenticationFilter;
import com.yugao.service.limiter.Limits;
import com.yugao.service.limiter.RequestLimitFilter;
import com.yugao.service.limiter.VisitorAddress;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity(prePostEnabled = true)
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final TokenAuthenticationFilter tokenAuthenticationFilter;
    private final RequestLimitFilter requestLimitFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, AccessTokens accessTokens, Limits limits, VisitorAddress visitorAddress, ObjectMapper objectMapper) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.tokenAuthenticationFilter = new TokenAuthenticationFilter(accessTokens, visitorAddress, objectMapper);
        this.requestLimitFilter = new RequestLimitFilter(limits, visitorAddress, objectMapper);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(cors -> cors.configure(http)) // 跨域配置
                .csrf(AbstractHttpConfigurer::disable)  // 关闭 CSRF
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)) // 无状态会话
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll() // 推送的连接收尾时会再走一遍，进来时已经查过身份了
                        .requestMatchers(SecurityWhiteListConstants.URLS).permitAll() // 不拦截的接口
                        .anyRequest().authenticated() // 其他请求需要身份认证
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class) // JWT 过滤器
                .addFilterBefore(tokenAuthenticationFilter, JwtAuthenticationFilter.class) // 自己申请的令牌，只在开放接口里有用
                .addFilterAfter(requestLimitFilter, JwtAuthenticationFilter.class) // 限次数，要先知道是谁
                .build();
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
