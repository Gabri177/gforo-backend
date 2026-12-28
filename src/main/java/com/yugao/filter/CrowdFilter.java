package com.yugao.filter;

import com.yugao.controller.open.OpenErrors;
import org.springframework.http.HttpStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

/**
 * 同时只办这么多个请求，多出来的在门口等。
 * 每个请求一个虚拟线程，来多少接多少；全放进来的话，每个都读到一半占着内存，最后谁也办不完。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class CrowdFilter extends OncePerRequestFilter {

    private static final int WAIT_SECONDS = 10;

    private final Semaphore room;
    private final ObjectMapper objectMapper;

    public CrowdFilter(@Value("${gforo.max-requests:128}") int most, ObjectMapper objectMapper) {
        this.room = new Semaphore(most, true);
        this.objectMapper = objectMapper;
    }

    /** 传文件、看文件要多久看的是对方的网速，很久都不占内存，不算在里面。 */
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/api/file") || path.startsWith(OpenErrors.PATH + "/files") || path.startsWith(OpenErrors.PATH + "/uploads");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        if (!enter()) {
            response.setHeader("Retry-After", "5");
            if (OpenErrors.covers(request.getRequestURI())) {
                OpenErrors.write(response, objectMapper, HttpStatus.SERVICE_UNAVAILABLE, OpenErrors.busy());
                return;
            }
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(ResultFormat.error(ResultCodeEnum.TOO_MANY_ACTIONS)));
            return;
        }
        try {
            chain.doFilter(request, response);
        } finally {
            room.release();
        }
    }

    private boolean enter() {
        try {
            return room.tryAcquire(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
