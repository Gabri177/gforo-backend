package com.yugao.util.content;

import java.util.regex.Pattern;

/** 段评引的话是不是原文里的。页面上选到的是排好版的字，原文是 Markdown，所以只比字和数字，标点、空格和排版符号都不管。 */
public final class QuoteCheck {

    private static final Pattern TARGET = Pattern.compile("]\\([^()\\n]*(?:\\([^()\\n]*\\)[^()\\n]*)*\\)");

    private QuoteCheck() {}

    public static boolean in(String source, String quote) {
        String wanted = letters(quote);
        if (wanted.isEmpty() || source == null)
            return false;
        // 盖住的剧透不能引出来，换成一个不会被比上的符号
        String open = Spoilers.hide(source, "\u0001");
        return letters(TARGET.matcher(open).replaceAll("]")).contains(wanted);
    }

    private static String letters(String text) {
        StringBuilder kept = new StringBuilder();
        text.codePoints().filter(point -> Character.isLetterOrDigit(point) || point == 1).map(Character::toLowerCase).forEach(kept::appendCodePoint);
        return kept.toString();
    }
}
