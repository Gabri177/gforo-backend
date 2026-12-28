package com.yugao.util.content;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class QuoteCheckTest {

    @Test
    void whatIsSeenOnThePageIsFoundInTheMarkdown() {
        String source = "昨天去了**新开的**咖啡馆，[菜单](https://a.com/secret)很长。\n\n> 第二段 Hello, World!";
        assertTrue(QuoteCheck.in(source, "去了新开的咖啡馆，菜单很长"));
        assertTrue(QuoteCheck.in(source, "很长。 第二段 hello world"));
        assertFalse(QuoteCheck.in(source, "去了旧的咖啡馆"));
        assertFalse(QuoteCheck.in(source, "secret"));
        assertFalse(QuoteCheck.in(source, "。，！"));
        assertFalse(QuoteCheck.in(null, "去了"));
    }

    @Test
    void spoilersCannotBeQuotedOut() {
        String source = "结局是||管家做的||，没想到吧";
        assertFalse(QuoteCheck.in(source, "管家做的"));
        assertFalse(QuoteCheck.in(source, "结局是没想到吧"));
        assertTrue(QuoteCheck.in(source, "没想到吧"));
        assertTrue(QuoteCheck.in("a || b 不是剧透 || c", "不是剧透"));
    }
}
