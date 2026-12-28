package com.yugao.util.content;

import java.util.regex.Pattern;

/** 正文里用 ||两道竖线|| 盖住的剧透。和网站的 lib/spoilers.ts 是同一条规则：可以跨一次换行，不能跨空行；\| 不算竖线。 */
public final class Spoilers {

    private static final Pattern COVERED = Pattern.compile("(?<![|\\\\])\\|\\|(?![|\\s])((?:(?!\\|\\|)(?!\\n\\s*\\n)[\\s\\S])+?)(?<![\\s\\\\])\\|\\|(?!\\|)");

    private Spoilers() {}

    /** 不能原样露出来的地方（推送、引用、送去总结），先换成别的字 */
    public static String hide(String text, String instead) {
        return text == null ? null : COVERED.matcher(text).replaceAll(java.util.regex.Matcher.quoteReplacement(instead));
    }
}
