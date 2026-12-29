package com.yugao.service.limiter;

import org.springframework.util.AntPathMatcher;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * 全站的次数限制都写在这一张表里，别处不写数字。
 * 按接口限的，在 REQUESTS 里加一行就生效；要看是谁、发给谁的，在下面加一条，再到 {@link Limits} 里加一个方法。
 */
public final class LimitRules {

    /** 按谁来数：访客的网络地址，登录的账号（没登录就按地址），还是每个令牌各算各的。 */
    public enum By { VISITOR, USER, TOKEN }

    /** methods 是空的，就是所有请求方式都算。 */
    public record Rule(String name, By by, Set<String> methods, List<String> paths, int max, Duration window) {

        boolean covers(String method, String path) {
            return (methods.isEmpty() || methods.contains(method)) && paths.stream().anyMatch(pattern -> MATCHER.match(pattern, path));
        }
    }

    /** 不按接口、按事情限的。who 是算在谁头上。 */
    public record Action(String name, int max, Duration window) {

        ActionLimiter.Limit of(Object who) {
            return of(who, max);
        }

        ActionLimiter.Limit of(Object who, int max) {
            return new ActionLimiter.Limit(name, who, max, window);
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
    private static final List<String> NOT_COUNTED = List.of("/api/file/pieces/*", "/api/file/raw/*", "/api/open/v1/uploads/*");
    private static final List<String> OPEN = List.of("/api/open/v1/**");
    /** 说一声“收到了”不算改东西。这几个只按写着它们自己的那几行算 */
    private static final Set<String> APART = Set.of("/api/open/v1/inbox", "/api/mcp");

    private static final List<String> REACT = List.of("/api/like/**", "/api/favorite/**", "/api/follow/**", "/api/block/**", "/api/poll/**", "/api/reaction/**", "/api/board/follow/**", "/api/topic/follow",
            "/api/open/v1/**/like", "/api/open/v1/**/reaction", "/api/open/v1/**/follow");
    private static final List<String> EDIT = List.of("/api/post/**", "/api/comment/**", "/api/user/**", "/api/title/my/**");
    private static final List<String> TIP = List.of("/api/brick/tip", "/api/board-proposal/*/back");
    /** 帖子里的玩法：悬赏采纳、辩论选边、信不信、投票、打卡 */
    private static final List<String> PLAY = List.of("/api/play/**");
    private static final List<String> UPLOAD = List.of("/api/file", "/api/file/pieces", "/api/open/v1/files", "/api/open/v1/uploads");

    static final List<Rule> REQUESTS = List.of(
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
            new Rule("google", By.VISITOR, SEND, List.of("/api/auth/google/*"), 30, TEN_MINUTES),
            new Rule("search", By.USER, READ, List.of("/api/post/search", "/api/comment/search", "/api/open/v1/search"), 60, MINUTE),
            new Rule("find-topics", By.USER, READ, List.of("/api/topic/**"), 120, MINUTE),
            new Rule("file-state", By.VISITOR, READ, List.of("/api/file/state"), 240, MINUTE),
            new Rule("stream", By.VISITOR, READ, List.of("/api/post/stream", "/api/town/canvas/stream"), 30, MINUTE),

            new Rule("find-pixel", By.USER, READ, List.of("/api/town/canvas/pixel/**"), 120, MINUTE),
            // 登录后才能用的。带 day 的是一天的总数，不然脚本放慢一点，一直刷也没人管
            new Rule("find-people", By.USER, READ, List.of("/api/chat/users", "/api/chat/search"), 120, MINUTE),
            new Rule("verify-mail", By.USER, SEND, List.of("/api/user/send-verify-email"), 5, HOUR),
            new Rule("verify-mail-day", By.USER, SEND, List.of("/api/user/send-verify-email"), 20, DAY),
            new Rule("react", By.USER, CHANGE, REACT, 60, MINUTE),
            new Rule("react-day", By.USER, CHANGE, REACT, 1000, DAY),
            new Rule("play", By.USER, CHANGE, PLAY, 60, MINUTE),
            new Rule("play-day", By.USER, CHANGE, PLAY, 600, DAY),
            new Rule("passage", By.USER, SEND, List.of("/api/play/relay/*/passages"), 6, MINUTE),
            new Rule("passage-day", By.USER, SEND, List.of("/api/play/relay/*/passages"), 60, DAY),
            new Rule("follow", By.USER, SEND, List.of("/api/follow/**"), 30, TEN_MINUTES),
            new Rule("follow-day", By.USER, SEND, List.of("/api/follow/**"), 200, DAY),
            // 和上面是同一个名字，所以算在一起
            new Rule("follow", By.USER, Set.of("PUT"), List.of("/api/open/v1/users/*/follow"), 30, TEN_MINUTES),
            new Rule("follow-day", By.USER, Set.of("PUT"), List.of("/api/open/v1/users/*/follow"), 200, DAY),
            new Rule("treasure", By.USER, Set.of(), List.of("/api/treasure/*"), 40, MINUTE), // 不然可以一个帖子一个帖子地问过去
            new Rule("treasure-day", By.USER, Set.of(), List.of("/api/treasure/*"), 1500, DAY),
            new Rule("year", By.USER, READ, List.of("/api/year/*"), 30, MINUTE),
            new Rule("edit", By.USER, Set.of("PUT", "DELETE"), EDIT, 30, MINUTE),
            new Rule("edit-day", By.USER, Set.of("PUT", "DELETE"), EDIT, 500, DAY),
            new Rule("tip", By.USER, SEND, TIP, 20, MINUTE),
            new Rule("tip-day", By.USER, SEND, TIP, 200, DAY),
            new Rule("paint", By.USER, Set.of("PUT"), List.of("/api/town/canvas/pixel/**"), 20, MINUTE),
            new Rule("propose", By.USER, SEND, List.of("/api/board-proposal"), 5, HOUR),
            new Rule("propose-day", By.USER, SEND, List.of("/api/board-proposal"), 10, DAY),
            new Rule("report", By.USER, SEND, List.of("/api/report/submit"), 10, TEN_MINUTES),
            new Rule("report-day", By.USER, SEND, List.of("/api/report/submit"), 50, DAY),
            new Rule("upload", By.USER, SEND, UPLOAD, 60, TEN_MINUTES),
            new Rule("upload-day", By.USER, SEND, UPLOAD, 500, DAY),
            new Rule("token", By.USER, SEND, List.of("/api/token"), 20, HOUR),
            // 命令行和 agent 来登录。网上的 agent 很多人共用几个地址，刷新和问点了没有也很勤，所以放得宽
            new Rule("connect-start", By.VISITOR, Set.of(), List.of("/api/oauth/device", "/api/oauth/authorize"), 60, TEN_MINUTES),
            new Rule("connect-register", By.VISITOR, SEND, List.of("/api/oauth/register"), 60, HOUR),
            new Rule("connect-token", By.VISITOR, SEND, List.of("/api/oauth/token", "/api/oauth/revoke"), 300, MINUTE),
            new Rule("connect-about", By.VISITOR, READ, List.of("/api/.well-known/**"), 120, MINUTE),
            // 八位的码，一个一个试要几万年
            new Rule("connect-ask", By.USER, READ, List.of("/api/connect/ask/*"), 40, MINUTE),
            new Rule("connect-answer", By.USER, SEND, List.of("/api/connect/approve", "/api/connect/deny"), 20, TEN_MINUTES),
            new Rule("connect-answer-day", By.USER, SEND, List.of("/api/connect/approve", "/api/connect/deny"), 100, DAY),
            new Rule("connect-change", By.USER, CHANGE, List.of("/api/connect/*", "/api/connect/*/*"), 40, MINUTE),

            // 每个令牌各有各的，一个失控的脚本不会把别的也拖住。上面按账号的那些照样算
            new Rule("open-read", By.TOKEN, READ, OPEN, 120, MINUTE),
            new Rule("open-change", By.TOKEN, CHANGE, OPEN, 30, MINUTE),
            new Rule("open-change-day", By.TOKEN, CHANGE, OPEN, 1000, DAY),
            new Rule("open-inbox", By.TOKEN, Set.of(), List.of("/api/open/v1/inbox"), 120, MINUTE),
            // agent 的每次来往。用了哪个工具，再按那件事自己的规矩算一次，见 McpTools
            new Rule("mcp", By.TOKEN, Set.of(), List.of("/api/mcp"), 240, MINUTE),
            new Rule("open-description", By.VISITOR, READ, List.of("/api/open/v1/openapi.json"), 60, MINUTE)
    );

    /** 上面没写到的，登录后也有个总数，挡住脚本没完没了地发。一个人正常点不到。 */
    public static final Rule ALL_CHANGES = new Rule("all-changes", By.USER, CHANGE, List.of("/api/**"), 200, MINUTE);
    public static final Rule ALL_CHANGES_DAY = new Rule("all-changes-day", By.USER, CHANGE, List.of("/api/**"), 5000, DAY);
    public static final Rule ALL = new Rule("all", By.USER, Set.of(), List.of("/api/**"), 1200, MINUTE);

    // 站长在后台“社区”页能改的，这里是没改过时的数
    public static final Action POST = new Action("post", 5, TEN_MINUTES);
    public static final Action POST_DAY = new Action("post-day", 20, DAY);
    public static final Action REPLY = new Action("reply", 10, MINUTE);
    public static final Action REPLY_DAY = new Action("reply-day", 200, DAY);
    public static final Action MESSAGE = new Action("message", 20, MINUTE);
    public static final Action MESSAGE_DAY = new Action("message-day", 300, DAY);

    /** 让 AI 总结帖子要花钱：一个人一天几次，全站的由站长在后台定 */
    static final Action SUMMARY = new Action("summary-day", 10, DAY);
    static final Action SUMMARY_ALL = new Action("summary-all-day", 100, DAY);

    /** 主动找没聊过的人，一天最多这么多个，不然可以给全站的人群发 */
    static final Action NEW_CHAT = new Action("new-chat-day", 30, DAY);
    /** 对方回话之前最多发几条。删掉聊天也记着，过这么久才忘 */
    static final int UNANSWERED = 3;
    static final Duration UNANSWERED_KEPT = Duration.ofDays(7);
    /** 私信的连接。发一条要占两次：连上、内容，多到这个数的只会是脚本 */
    static final Action SOCKET = new Action("socket", 600, MINUTE);
    /** 开放接口的实时连接，按令牌算。每次连上都要去数据库里补看漏掉的，断了又连、连了又断的只会是写错了的脚本 */
    static final Action OPEN_STREAM = new Action("open-stream", 20, MINUTE);
    /** 同一个账号连着输错密码，要等这么久才能再试。几次由站长在后台“网站”里定 */
    static final Duration WRONG_PASSWORD_WAIT = Duration.ofMinutes(15);
    /** 登录成功过的设备，记这么久 */
    static final Duration DEVICE_KEPT = Duration.ofDays(90);

    /** 找回密码的邮件，按收信的账号算，不然可以拿来骚扰别人 */
    static final Action FORGET_MAIL = new Action("forget-mail", 5, HOUR);
    /** 同一张图、同一个邮件验证码，猜错这么多次就作废 */
    static final int CAPTCHA_TRIES = 5;
    static final int CODE_TRIES = 5;
    /** 一样的内容，这么久之内不能再发 */
    static final Duration SAME_CONTENT = MINUTE;
    /** 取消了赞又点，这么久之内不再通知对方 */
    static final Duration LIKE_NOTICE = Duration.ofDays(7);

    private LimitRules() {}

    public static List<Rule> of(String method, String path, boolean signedIn) {
        if (NOT_COUNTED.stream().anyMatch(pattern -> MATCHER.match(pattern, path)))
            return List.of();
        // HEAD 和 GET 走的是同一段代码
        String actual = "HEAD".equals(method) ? "GET" : method;
        if (APART.contains(path))
            return REQUESTS.stream().filter(rule -> rule.paths().contains(path)).toList();
        List<Rule> found = new ArrayList<>(REQUESTS.stream().filter(rule -> rule.covers(actual, path)).toList());
        if (signedIn) {
            Stream.of(ALL_CHANGES, ALL_CHANGES_DAY, ALL).filter(rule -> rule.covers(actual, path)).forEach(found::add);
        }
        return found;
    }
}
