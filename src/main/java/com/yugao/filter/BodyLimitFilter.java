package com.yugao.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.controller.open.OpenErrors;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.result.ResultFormat;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Duration;

/**
 * 除了传文件，发来的内容不能太大，也不能一个字一个字地拖着不发完。
 * 不登录也能发到的接口不少，内容会整个变成内存里的对象，几兆就能把后端撑垮。
 */
@Component
@RequiredArgsConstructor
@Order(Ordered.HIGHEST_PRECEDENCE)
public class BodyLimitFilter extends OncePerRequestFilter {

    /** 最长的一篇帖子也只有几十 KB */
    static final int MOST = 512 * 1024, MOST_OAUTH = 64 * 1024;
    private static final Duration PATIENCE = Duration.ofSeconds(20);

    private final ObjectMapper objectMapper;

    /** 真的带着文件的那四个，大小由上传那边自己看。说一声“要开始传了”的不算，那只是几个字。 */
    static boolean carriesFile(HttpServletRequest request) {
        String path = request.getRequestURI();
        return switch (request.getMethod()) {
            case "POST" -> path.equals("/api/file") || path.equals(OpenErrors.PATH + "/files");
            case "PUT" -> path.startsWith("/api/file/pieces/") || path.startsWith(OpenErrors.PATH + "/uploads/");
            default -> false;
        };
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return carriesFile(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        int most = request.getRequestURI().startsWith("/api/oauth/") ? MOST_OAUTH : MOST;
        if (request.getContentLengthLong() <= most) {
            chain.doFilter(new Limited(request, most), response);
            return;
        }
        // 没读完就回话，这条连接不能再接着用
        response.setHeader("Connection", "close");
        if (OpenErrors.covers(request.getRequestURI())) {
            OpenErrors.write(response, objectMapper, HttpStatus.PAYLOAD_TOO_LARGE, OpenErrors.tooLarge());
            return;
        }
        response.setStatus(HttpStatus.PAYLOAD_TOO_LARGE.value());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(ResultFormat.error(ResultCodeEnum.PARAMETER_ERROR)));
    }

    /** 没说有多大的，边读边数。 */
    private static final class Limited extends HttpServletRequestWrapper {

        private final int most;
        private ServletInputStream counted;

        private Limited(HttpServletRequest request, int most) {
            super(request);
            this.most = most;
        }

        @Override
        public ServletInputStream getInputStream() throws IOException {
            if (counted == null)
                counted = new Counted(super.getInputStream(), most);
            return counted;
        }
    }

    private static final class Counted extends ServletInputStream {

        private final ServletInputStream body;
        private final long until = System.nanoTime() + PATIENCE.toNanos();
        private int left;

        private Counted(ServletInputStream body, int most) {
            this.body = body;
            this.left = most;
        }

        private int count(int read) throws IOException {
            if (read > 0 && (left -= read) < 0)
                throw new IOException("The request is too large");
            if (read >= 0 && System.nanoTime() > until)
                throw new IOException("The request took too long to arrive");
            return read;
        }

        @Override
        public int read() throws IOException {
            int one = body.read();
            count(one < 0 ? -1 : 1);
            return one;
        }

        @Override
        public int read(byte[] into, int from, int length) throws IOException {
            return count(body.read(into, from, length));
        }

        @Override
        public boolean isFinished() {
            return body.isFinished();
        }

        @Override
        public boolean isReady() {
            return body.isReady();
        }

        @Override
        public void setReadListener(ReadListener listener) {
            body.setReadListener(listener);
        }

        @Override
        public void close() throws IOException {
            body.close();
        }
    }
}
