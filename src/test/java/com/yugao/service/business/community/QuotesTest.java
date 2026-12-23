package com.yugao.service.business.community;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuotesTest {

    private static List<Long> ids(String content) {
        return List.copyOf(Quotes.ids(content));
    }

    @Test
    void findsEachQuotedPostOnce() {
        assertEquals(List.of(12L, 7L), ids("[甲](/post/12)\n看 [乙](/post/7?reply=3#f-2) 和 [甲](/post/12#f-1)"));
        assertEquals(10, ids(String.join("\n", java.util.stream.IntStream.range(1, 40).mapToObj(i -> "[x](/post/" + i + ")").toList())).size());
    }

    @Test
    void skipsCodePicturesAndOtherPages() {
        assertEquals(List.of(), ids(null));
        assertEquals(List.of(), ids("`[甲](/post/12)` ![图](/post/12) [外站](https://x.test/post/12) [别的](/post/12/edit) /post/12"));
    }
}
