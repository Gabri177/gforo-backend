package com.yugao.service.business.community;

import java.text.Normalizer;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 正文里的 #话题。规则和网站的 src/lib/topics.ts 一致，改一边要改两边。 */
public final class Topics {

    /** 一条内容最多算几个话题，再多就是在蹭了 */
    public static final int MAX = 10;
    /** 话题最长几个字。连着写了更长的一串，多半只是忘了空格，不当成话题 */
    public static final int MAX_LENGTH = 30;

    // 字、数字、下划线；英文里还可以有 Node.js、vue-router、C++ 这样的写法
    private static final Pattern NAME = Pattern.compile("(?:[\\p{L}\\p{M}\\p{N}_]|(?<=[A-Za-z0-9])[.-](?=[A-Za-z0-9])|(?<=[A-Za-z0-9+])\\+)+");
    private static final Pattern LETTER = Pattern.compile("\\p{L}");
    /** 网址里、单词中间、## 标题的井号都不算 */
    private static final Pattern NOT_BEFORE = Pattern.compile("[A-Za-z0-9_/&#＃.=?\\\\]");
    /** #fff、#3b82f6 是颜色 */
    private static final Pattern COLOR = Pattern.compile("(?i)(?=.*\\d|(.)\\1+$)(?:[0-9a-f]{3}|[0-9a-f]{6}|[0-9a-f]{8})");
    private static final Set<String> CODE_WORDS = Set.of("include", "define", "undef", "ifdef", "ifndef", "endif", "pragma");
    /** 链接、图片和网址里的井号是地址的一部分 */
    private static final Pattern ADDRESS = Pattern.compile("!?\\[[^]\\n]{0,400}+]\\([^)\\n]{0,2000}+\\)|(?i:https?://|www\\.)[^\\s<>]+");

    private Topics() {
    }

    private static boolean isHash(char c) {
        return c == '#' || c == '＃';
    }

    /** 大小写、全半角不同的算同一个。 */
    public static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
    }

    /** 名字能不能当话题。 */
    static boolean isName(String name) {
        return NAME.matcher(name).matches() && LETTER.matcher(name).find()
                && name.codePointCount(0, name.length()) <= MAX_LENGTH && key(name).length() <= 40
                && !COLOR.matcher(name).matches() && !CODE_WORDS.contains(name);
    }

    /** 用到的话题，按出现的顺序：统一的写法 → 原来的写法。 */
    public static Map<String, String> in(String content) {
        Map<String, String> res = new LinkedHashMap<>();
        if (content == null || (content.indexOf('#') < 0 && content.indexOf('＃') < 0))
            return res;
        String text = ADDRESS.matcher(Mentions.withoutCode(content)).replaceAll(" ");
        Matcher name = NAME.matcher(text);
        int end = -1; // 上一个话题在哪里结束，#露营#爬山 这样连着写也认
        for (int i = 0; i < text.length() && res.size() < MAX; i++) {
            if (!isHash(text.charAt(i)) || (i > 0 && i != end && NOT_BEFORE.matcher(text.substring(i - 1, i)).matches()))
                continue;
            name.region(i + 1, text.length()).useTransparentBounds(true);
            if (!name.lookingAt() || !isName(name.group()))
                continue;
            res.putIfAbsent(key(name.group()), name.group());
            end = name.end();
            i = end - 1;
        }
        return res;
    }

    /** 搜索框里只写了一个话题时，返回统一的写法，否则是 null。#话题# 这种写法也认。 */
    public static String only(String keyword) {
        String word = keyword == null ? "" : keyword.strip();
        if (word.length() < 2 || !isHash(word.charAt(0)))
            return null;
        String name = word.substring(1, isHash(word.charAt(word.length() - 1)) ? word.length() - 1 : word.length());
        return isName(name) ? key(name) : null;
    }
}
