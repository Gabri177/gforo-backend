package com.yugao.service.business.file;

import java.util.Locale;
import java.util.regex.Pattern;

/** 用户起的文件名，和网址里用的 key。 */
public final class FileNames {

    private static final int MAX = 100;
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{20}");

    private FileNames() {
    }

    public static boolean isKey(String key) {
        return key != null && KEY.matcher(key).matches();
    }

    static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    /** 去掉路径和看不见的字符（有的字符能让 exe 看起来像 pdf），太长时从中间截，留住后缀 */
    static String clean(String original) {
        String name = (original == null ? "" : original).replaceAll(".*[/\\\\]", "")
                .replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", "").trim();
        if (name.isEmpty())
            return "file";
        if (name.length() <= MAX)
            return name;
        String extension = extensionOf(name);
        String tail = extension.isEmpty() || extension.length() > 10 ? "" : "." + extension;
        String head = name.substring(0, MAX - tail.length());
        // 别把表情切成半个
        if (Character.isHighSurrogate(head.charAt(head.length() - 1)))
            head = head.substring(0, head.length() - 1);
        return head + tail;
    }

    /** 换了格式，后缀也跟着换。没有后缀的加上 */
    public static String withExtension(String name, String extension) {
        String old = extensionOf(name);
        String base = old.isEmpty() || old.length() > 10 ? name : name.substring(0, name.length() - old.length() - 1);
        return clean((base.isEmpty() ? "file" : base) + "." + extension);
    }
}
