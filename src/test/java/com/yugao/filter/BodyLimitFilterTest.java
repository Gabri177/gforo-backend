package com.yugao.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;

class BodyLimitFilterTest {

    private final BodyLimitFilter filter = new BodyLimitFilter(new ObjectMapper());

    /** told：有没有先说多大 */
    private MockHttpServletRequest post(String path, int size, boolean told) {
        return send("POST", path, size, told);
    }

    private MockHttpServletRequest send(String method, String path, int size, boolean told) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path) {
            @Override
            public long getContentLengthLong() {
                return told ? super.getContentLengthLong() : -1;
            }
        };
        request.setContent(new byte[size]);
        return request;
    }

    private MockHttpServletResponse answer = new MockHttpServletResponse();

    private HttpServletRequest let(MockHttpServletRequest request) throws Exception {
        MockFilterChain chain = new MockFilterChain();
        answer = new MockHttpServletResponse();
        filter.doFilter(request, answer, chain);
        return (HttpServletRequest) chain.getRequest();
    }

    @Test
    void aBodyThatSaysItIsTooLargeIsNotRead() throws Exception {
        assertNull(let(post("/api/oauth/register", BodyLimitFilter.MOST_OAUTH + 1, true)));
        assertEquals(413, answer.getStatus());
        assertNull(let(post("/api/auth/login", BodyLimitFilter.MOST + 1, true)));
        assertEquals(413, answer.getStatus());
        assertNull(let(post("/api/open/v1/posts", BodyLimitFilter.MOST + 1, true)));
        assertTrue(answer.getContentAsString().contains("\"too_large\""), answer.getContentAsString());
    }

    @Test
    void aBodyThatDoesNotSayIsCountedWhileReading() throws Exception {
        HttpServletRequest large = let(post("/api/oauth/register", BodyLimitFilter.MOST_OAUTH + 1, false));
        assertThrows(IOException.class, () -> large.getInputStream().readAllBytes());
        assertEquals(BodyLimitFilter.MOST_OAUTH, let(post("/api/oauth/register", BodyLimitFilter.MOST_OAUTH, false)).getInputStream().readAllBytes().length);
        assertEquals(BodyLimitFilter.MOST, let(post("/api/post", BodyLimitFilter.MOST, true)).getInputStream().readAllBytes().length);
    }

    @Test
    void filesAreLeftToTheUploads() throws Exception {
        for (String call : new String[]{"POST /api/file", "PUT /api/file/pieces/abc", "POST /api/open/v1/files", "PUT /api/open/v1/uploads/abc"})
            assertEquals(BodyLimitFilter.MOST + 9, let(send(call.split(" ")[0], call.split(" ")[1], BodyLimitFilter.MOST + 9, true)).getInputStream().readAllBytes().length, call);
    }

    /** 开始传一个大文件时，先说的是名字和大小，不是文件 */
    @Test
    void sayingThatAFileWillComeIsNotAFile() throws Exception {
        for (String path : new String[]{"/api/file/pieces", "/api/open/v1/uploads", "/api/file/whatever"}) {
            assertNull(let(post(path, BodyLimitFilter.MOST + 1, true)), path);
            assertEquals(413, answer.getStatus(), path);
        }
    }
}
