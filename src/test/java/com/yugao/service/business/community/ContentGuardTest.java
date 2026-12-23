package com.yugao.service.business.community;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ContentGuardTest {

    private static final List<String> WORDS = List.of("代开发票", "加 微信", "ass", "spam word");

    @Test
    void findsChineseWordsWithNoiseInside() {
        assertEquals("代开发票", ContentGuard.find(WORDS, "专业 代·开 发-票，便宜"));
        assertEquals("代开发票", ContentGuard.find(WORDS, "标题", "代\u200b开\u200b发票"));
        assertEquals("加 微信", ContentGuard.find(WORDS, "快加微信"));
    }

    @Test
    void latinWordsMustStandAlone() {
        assertNull(ContentGuard.find(WORDS, "class, pass, assign"));
        assertEquals("ass", ContentGuard.find(WORDS, "you ASS!"));
        assertEquals("spam word", ContentGuard.find(WORDS, "ＳＰＡＭ word"));
    }

    @Test
    void ignoresEmptyInput() {
        assertNull(ContentGuard.find(WORDS, null, "", "   "));
        assertNull(ContentGuard.find(List.of(" ", "。"), "你好。"));
    }
}
