package com.yugao.util.content;

import java.util.regex.Pattern;

/**
 * 把带排版的正文变成一小段纯文字，给通知、列表和外面的程序用。
 * 每条规则都写成长度有上限、不回头重试的，故意发一大串怪符号也拖不慢。
 */
public final class PlainText {

    private static final Pattern PICTURE = Pattern.compile("!\\[[^\\]]{0,400}+]\\([^)]{0,2000}+\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]{0,400}+)]\\([^)]{0,2000}+\\)");
    /** 表格里的横线，和分隔线 */
    private static final Pattern RULE = Pattern.compile("(?m)^(?=[^\\n]*[|-])[ \\t:|-]++$");
    /** 只有在一行开头才是标题、引用和列表，正文里的 # 是话题 */
    private static final Pattern START = Pattern.compile("(?m)^[ \\t]{0,3}(#{1,6}|>|[-*+])[ \\t]+");
    /** 名字里的下划线留着 */
    private static final Pattern MARKS = Pattern.compile("[*`~|]+|(?<![A-Za-z0-9])_+|_+(?![A-Za-z0-9])");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private PlainText() {
    }

    /** 开头的 max 个字，盖住的剧透不露出来。 */
    public static String start(String markdown, int max) {
        if (markdown == null)
            return "";
        String text = PICTURE.matcher(Spoilers.hide(markdown, "▇▇▇")).replaceAll(" ");
        text = LINK.matcher(text).replaceAll("$1");
        text = START.matcher(RULE.matcher(text).replaceAll(" ")).replaceAll("");
        text = SPACES.matcher(MARKS.matcher(text).replaceAll("")).replaceAll(" ").trim();
        return text.codePointCount(0, text.length()) <= max ? text : text.substring(0, text.offsetByCodePoints(0, max)) + "…";
    }
}
