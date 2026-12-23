package com.yugao.service.limiter;

import org.springframework.util.AntPathMatcher;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 每个接口最多能用多快，全写在这张表里，由 {@link RequestLimitFilter} 统一检查。
 * 新接口要限制，在这里加一行就行。
 * 发帖、回复、私信的次数是站长在后台“社区”页设的，在 ContentGuard 里。
 */
public final class RequestLimits {

    /** 按谁来数：访客的网络地址，还是登录的账号（没登录就按地址）。 */
    public enum By { VISITOR, USER }

    /** methods 是空的，就是所有请求方式都算。 */
    public record Rule(String name, By by, Set<String> methods, List<String> paths, int max, Duration window) {

        boolean covers(String method, String path) {
            return (methods.isEmpty() || methods.contains(method)) && paths.stream().anyMatch(pattern -> MATCHER.match(pattern, path));
        }
    }

    private static final AntPathMatcher MATCHER = new AntPathMatcher();
    private static final Set<String> READ = Set.of("GET");
    private static final Set<String> SEND = Set.of("POST");
    private static final Set<String> CHANGE = Set.of("POST", "PUT", "DELETE");
    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration TEN_MINUTES = Duration.ofMinutes(10);
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    /** 大文件是一块一块传的，几秒就有上百块；看图和视频也会连着要很多次。这两样按容量限制，不按次数。 */
    private static final List<String> NOT_COUNTED = List.of("/api/file/pieces/*", "/api/file/raw/*");

    private static final List<String> REACT = List.of("/api/like/**", "/api/favorite/**", "/api/follow/**", "/api/block/**", "/api/poll/**");
    private static final List<String> EDIT = List.of("/api/post/**", "/api/comment/**", "/api/user/**", "/api/title/my/**");
    private static final List<String> TIP = List.of("/api/brick/tip", "/api/board-proposal/*/back");
    private static final List<String> UPLOAD = List.of("/api/file", "/api/file/pieces");

    public static final List<Rule> RULES = List.of(
            // 不登录就能用的
            new Rule("captcha", By.VISITOR, READ, List.of("/api/captcha"), 10, MINUTE),
            new Rule("captcha-hour", By.VISITOR, READ, List.of("/api/captcha"), 100, HOUR),
            new Rule("captcha-check", By.VISITOR, SEND, List.of("/api/captcha"), 20, MINUTE),
            new Rule("login", By.VISITOR, SEND, List.of("/api/auth/login"), 10, MINUTE),
            new Rule("login-hour", By.VISITOR, SEND, List.of("/api/auth/login"), 60, HOUR),
            new Rule("register", By.VISITOR, SEND, List.of("/api/register"), 20, HOUR),
            new Rule("register-day", By.VISITOR, SEND, List.of("/api/register"), 50, DAY),
            new Rule("activate", By.VISITOR, SEND, List.of("/api/register/activate"), 20, TEN_MINUTES),
            new Rule("forget", By.VISITOR, SEND, List.of("/api/auth/forget-password/**"), 20, TEN_MINUTES),
            new Rule("search", By.USER, READ, List.of("/api/post/search", "/api/comment/search"), 60, MINUTE),
            new Rule("stream", By.VISITOR, READ, List.of("/api/post/stream"), 30, MINUTE),

            // 登录后才能用的。带 day 的是一天的总数，不然脚本放慢一点，一直刷也没人管
            new Rule("find-people", By.USER, READ, List.of("/api/chat/users", "/api/chat/search"), 120, MINUTE),
            new Rule("verify-mail", By.USER, SEND, List.of("/api/user/send-verify-email"), 5, HOUR),
            new Rule("verify-mail-day", By.USER, SEND, List.of("/api/user/send-verify-email"), 20, DAY),
            new Rule("react", By.USER, CHANGE, REACT, 60, MINUTE),
            new Rule("react-day", By.USER, CHANGE, REACT, 1000, DAY),
            new Rule("follow-day", By.USER, SEND, List.of("/api/follow/**"), 200, DAY),
            new Rule("edit", By.USER, Set.of("PUT", "DELETE"), EDIT, 30, MINUTE),
            new Rule("edit-day", By.USER, Set.of("PUT", "DELETE"), EDIT, 500, DAY),
            new Rule("tip", By.USER, SEND, TIP, 20, MINUTE),
            new Rule("tip-day", By.USER, SEND, TIP, 200, DAY),
            new Rule("propose", By.USER, SEND, List.of("/api/board-proposal"), 5, HOUR),
            new Rule("propose-day", By.USER, SEND, List.of("/api/board-proposal"), 10, DAY),
            new Rule("report-day", By.USER, SEND, List.of("/api/report/submit"), 50, DAY),
            new Rule("upload", By.USER, SEND, UPLOAD, 60, TEN_MINUTES),
            new Rule("upload-day", By.USER, SEND, UPLOAD, 500, DAY)
    );

    /** 上面没写到的，登录后也有个总数，挡住脚本没完没了地发。一个人正常点不到。 */
    public static final Rule ALL_CHANGES = new Rule("all-changes", By.USER, CHANGE, List.of("/api/**"), 200, MINUTE);
    public static final Rule ALL_CHANGES_DAY = new Rule("all-changes-day", By.USER, CHANGE, List.of("/api/**"), 5000, DAY);
    public static final Rule ALL = new Rule("all", By.USER, Set.of(), List.of("/api/**"), 1200, MINUTE);

    private RequestLimits() {}

    public static List<Rule> of(String method, String path, boolean signedIn) {
        if (NOT_COUNTED.stream().anyMatch(pattern -> MATCHER.match(pattern, path)))
            return List.of();
        // HEAD 和 GET 走的是同一段代码
        String actual = "HEAD".equals(method) ? "GET" : method;
        List<Rule> found = new ArrayList<>(RULES.stream().filter(rule -> rule.covers(actual, path)).toList());
        if (signedIn) {
            Stream.of(ALL_CHANGES, ALL_CHANGES_DAY, ALL).filter(rule -> rule.covers(actual, path)).forEach(found::add);
        }
        return found;
    }
}
