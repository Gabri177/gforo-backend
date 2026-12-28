package com.yugao.service.business.connect;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** 程序和电脑自己报的名字，给人看之前收拾干净。 */
final class ProgramName {

    static final String CLI = "gforo 命令行";
    /** 写在代发的内容旁边的，和 access_token.name 一样长 */
    static final int PROGRAM = 30;
    static final int DEVICE = 60;

    /** 和 gforo 这几个字母长得一样的：别的字母表里的，还有数字 */
    private static final String ALIKE = "0оοօᴏгɡցԍƒғϝ", MEANT = "ooooorgggfff";
    private static final Pattern CLAIMS = Pattern.compile("官方|官网|官網|论坛|論壇|管理员|管理員|客服|official");
    private static final Set<Character.UnicodeScript> LOOK_LATIN = Set.of(Character.UnicodeScript.CYRILLIC, Character.UnicodeScript.GREEK, Character.UnicodeScript.ARMENIAN, Character.UnicodeScript.CHEROKEE);

    private ProgramName() {}

    /** 看不见的字、换行、改变方向的都去掉，几个空格算一个，太长就截断。什么都不剩时返回空的。 */
    static String clean(String raw, int max) {
        if (raw == null)
            return "";
        StringBuilder out = new StringBuilder();
        raw.codePoints().limit(1000).forEach(c -> {
            if (Character.isWhitespace(c) || Character.isSpaceChar(c)) {
                if (!out.isEmpty() && out.charAt(out.length() - 1) != ' ')
                    out.append(' ');
                return;
            }
            switch (Character.getType(c)) {
                case Character.CONTROL, Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> { }
                default -> {
                    // 这几个算字母，画出来却是空的
                    if (c != 0x115F && c != 0x1160 && c != 0x3164 && c != 0xFFA0 && c != 0x2800)
                        out.appendCodePoint(c);
                }
            }
        });
        String text = out.toString().strip();
        return text.codePointCount(0, text.length()) <= max ? text : text.substring(0, text.offsetByCodePoints(0, max)).strip();
    }

    /** 太长时留后面的：网址的主人写在最后，前面的谁都能随便写。 */
    static String host(String host) {
        return host.length() <= PROGRAM ? host : "…" + host.substring(host.length() - PROGRAM + 1);
    }

    /** 装成是我们自己的：叫我们的名字（换成长得像的字母也算）、说自己是官方的，或者一个词里掺着两种字母。 */
    static boolean pretends(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        StringBuilder looks = new StringBuilder();
        plain.codePoints().filter(Character::isLetterOrDigit).forEach(c -> {
            int at = ALIKE.indexOf(c);
            looks.appendCodePoint(at < 0 ? c : MEANT.charAt(at));
        });
        return looks.indexOf("gforo") >= 0 || CLAIMS.matcher(plain.replaceAll("[^\\p{L}\\p{N}]", "")).find() || Arrays.stream(plain.split("\\P{L}+")).anyMatch(ProgramName::mixed);
    }

    private static boolean mixed(String word) {
        Set<Character.UnicodeScript> used = word.codePoints().mapToObj(Character.UnicodeScript::of).collect(Collectors.toSet());
        return used.contains(Character.UnicodeScript.LATIN) && used.stream().anyMatch(LOOK_LATIN::contains);
    }
}
