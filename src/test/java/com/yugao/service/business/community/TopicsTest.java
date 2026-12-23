package com.yugao.service.business.community;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TopicsTest {

    private static List<String> in(String content) {
        return List.copyOf(Topics.in(content).values());
    }

    @Test
    void endsAtSpacesAndPunctuation() {
        assertEquals(List.of("周末", "爬山", "露营"), in("#周末 去哪儿？今天#爬山，或者 #露营。"));
        assertEquals(List.of("露营", "爬山", "java", "vue"), in("#露营#爬山 #java#vue"));
        assertEquals(List.of("周末去哪"), in("#周末去哪# 大家说说"));
        assertEquals(List.of("全角"), in("＃全角 也行"));
        assertEquals(List.of("Node.js", "vue-router", "C++", "2026年会"), in("#Node.js. #vue-router- #C++ #2026年会"));
    }

    @Test
    void sameTopicInAnotherCaseCountsOnce() {
        assertEquals(List.of("Java"), in("#Java #java #ＪＡＶＡ"));
        assertEquals("java", Topics.only(" #Ｊava# "));
    }

    @Test
    void skipsHeadingsNumbersColorsCodeAndAddresses() {
        assertEquals(List.of(), in(null));
        assertEquals(List.of(), in("# 标题\n##小标题\n#123 #1_2 #️⃣ C# a#b &#39;"));
        assertEquals(List.of(), in("#fff #FFFFFF #3b82f6 #include<unistd.h> #define A 1"));
        assertEquals(List.of(), in("`#代码` ```\n#代码\n``` ![](/file/a-#1600x1200) [看#这里](/post/1#楼层) https://x.test/a-#锚点"));
        assertEquals(List.of(), in("#" + "长".repeat(31)));
        assertEquals(1, in("#" + "长".repeat(30)).size());
    }

    @Test
    void countsAtMostTen() {
        assertEquals(10, in(IntStream.range(0, 40).mapToObj(i -> "#话题" + i).collect(Collectors.joining(" "))).size());
    }

    @Test
    void onlyAcceptsOneWholeTopic() {
        assertEquals("爬山", Topics.only("#爬山"));
        assertNull(Topics.only("爬山"));
        assertNull(Topics.only("#爬山 路线"));
        assertNull(Topics.only("#"));
        assertNull(Topics.only("##"));
        assertNull(Topics.only(null));
    }
}
