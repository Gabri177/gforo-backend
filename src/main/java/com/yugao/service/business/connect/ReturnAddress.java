package com.yugao.service.business.connect;

import java.net.URI;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/** agent 连好以后要回到的网址。登记时查一遍形状，来授权时要和登记的一模一样，只有本机的可以换端口。 */
final class ReturnAddress {

    static final int MAX = 500;
    private static final Set<String> LOOPBACK = Set.of("127.0.0.1", "[::1]", "localhost");
    /** 标准只收 https 和本机的。这几个编辑器用自己的开头，系统会直接交给它们；别的开头谁都能抢着登记，不收 */
    private static final Set<String> EDITORS = Set.of("cursor", "vscode", "vscode-insiders", "windsurf");

    private ReturnAddress() {}

    private static URI parse(String text) {
        try {
            if (text == null || text.isEmpty() || text.length() > MAX || !text.chars().allMatch(c -> c > 0x20 && c < 0x7f))
                return null;
            URI uri = new URI(text);
            return uri.isAbsolute() && !uri.isOpaque() && uri.getRawUserInfo() == null && uri.getRawFragment() == null ? uri : null;
        } catch (java.net.URISyntaxException e) {
            return null;
        }
    }

    private static String scheme(URI uri) {
        return uri.getScheme().toLowerCase(Locale.ROOT);
    }

    static boolean allowed(String text) {
        URI uri = parse(text);
        if (uri == null || uri.getHost() == null)
            return false;
        return switch (scheme(uri)) {
            case "https" -> true;
            case "http" -> LOOPBACK.contains(uri.getHost().toLowerCase(Locale.ROOT));
            default -> EDITORS.contains(scheme(uri));
        };
    }

    /** 回到这台电脑自己 */
    static boolean local(String text) {
        URI uri = parse(text);
        return uri != null && uri.getHost() != null && scheme(uri).equals("http") && LOOPBACK.contains(uri.getHost().toLowerCase(Locale.ROOT));
    }

    static boolean matches(String registered, String asked) {
        if (!allowed(asked))
            return false;
        if (registered.equals(asked))
            return true;
        if (!local(registered) || !local(asked))
            return false;
        URI one = parse(registered), other = parse(asked);
        return one.getHost().equalsIgnoreCase(other.getHost()) && Objects.equals(path(one), path(other)) && Objects.equals(one.getRawQuery(), other.getRawQuery());
    }

    private static String path(URI uri) {
        return uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
    }

    /** 给人看的：网站的主机名，本机的就是 localhost，编辑器的就是它的名字 */
    static String place(String text) {
        URI uri = parse(text);
        if (uri == null || uri.getHost() == null)
            return null;
        return local(text) ? "localhost" : scheme(uri).equals("https") ? uri.getHost().toLowerCase(Locale.ROOT) : scheme(uri);
    }
}
