package com.yugao.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.SecurityWhiteListConstants;
import com.yugao.filter.JwtAuthenticationFilter;
import com.yugao.service.limiter.ActionLimiter;
import com.yugao.service.limiter.RequestLimitFilter;
import com.yugao.service.limiter.VisitorAddress;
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
    private final RequestLimitFilter requestLimitFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter, ActionLimiter actionLimiter, VisitorAddress visitorAddress, ObjectMapper objectMapper) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.requestLimitFilter = new RequestLimitFilter(actionLimiter, visitorAddress, objectMapper);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        System.out.println("🔐 SecurityFilterChain 初始化中...");
        return http
                .cors(cors -> cors.configure(http)) // 跨域配置
                .csrf(AbstractHttpConfigurer::disable)  // 关闭 CSRF
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)) // 无状态会话
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(SecurityWhiteListConstants.URLS).permitAll() // 不拦截的接口
                        .anyRequest().authenticated() // 其他请求需要身份认证
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class) // JWT 过滤器
                .addFilterAfter(requestLimitFilter, JwtAuthenticationFilter.class) // 限次数，要先知道是谁
                .build();
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
