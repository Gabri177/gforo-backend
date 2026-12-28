package com.yugao.util.content;

/** 正文的开头一段，给别处引用时用。先把剧透换成方块再截，不然截掉一半，后半个记号没了，剧透就露出来了。 */
public final class Snippet {

    private static final int LENGTH = 400;

    private Snippet() {
    }

    public static String of(String content) {
        String safe = Spoilers.hide(content == null ? "" : content, "▇▇▇");
        return safe.codePointCount(0, safe.length()) <= LENGTH ? safe : safe.substring(0, safe.offsetByCodePoints(0, LENGTH));
    }
}
