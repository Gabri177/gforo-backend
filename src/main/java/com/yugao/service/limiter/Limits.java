package com.yugao.service.limiter;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.LoginUser;
import com.yugao.security.TokenUser;
import com.yugao.service.business.community.CommunitySettings;
import com.yugao.service.business.system.SiteSettings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * 限次数的唯一入口。数字都在 {@link LimitRules}，这里只管“什么事、算在谁头上”。
 * 没有返回值的，超过了会报错，并告诉对方还要等多久；返回 boolean 的，false 就是不行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Limits {

    /** 还要等几秒。day 是一天的次数用完了，不是手太快。 */
    public record Wait(long seconds, boolean day) {}

    private static final String LOGIN = "login-password";

    private final ActionLimiter limiter;
    private final UnansweredChats unanswered;
    private final CommunitySettings settings;
    private final SiteSettings site;

    /** 按接口限的。login 是谁登录了，没登录是 null；address 是从哪里来的，用得着时才去找。Redis 坏了就不限。 */
    public Wait request(String method, String path, LoginUser login, Supplier<String> address) {
        List<ActionLimiter.Limit> found = LimitRules.of(method, path, login != null).stream()
                .map(rule -> new ActionLimiter.Limit("api:" + rule.name(), whoOf(rule.by(), login, address), rule.max(), rule.window()))
                .toList();
        if (found.isEmpty())
            return null;
        try {
            return limiter.hit(found);
        } catch (DataAccessException e) {
            log.warn("Rate limits are unavailable: {}", e.getMessage());
            return null;
        }
    }

    private static Object whoOf(LimitRules.By by, LoginUser login, Supplier<String> address) {
        if (by == LimitRules.By.TOKEN && login instanceof TokenUser user)
            return "t" + user.getTokenId();
        return by == LimitRules.By.USER && login != null ? "u" + login.getId() : address.get();
    }

    // —— 发帖、回复

    public void post(Long userId, String text) {
        limiter.check(LimitRules.POST.of(userId, settings.posts()), LimitRules.POST_DAY.of(userId, settings.dayPosts()));
        once("same-post", userId, text);
    }

    /** where 是回在哪里：同一个地方不能连着发一样的，别处可以。 */
    public void reply(Long userId, String where, String text) {
        limiter.check(LimitRules.REPLY.of(userId, settings.replies()), LimitRules.REPLY_DAY.of(userId, settings.dayReplies()));
        once("same-reply", userId, where + "\n" + text);
    }

    /** 没发成功时撤掉记号，马上重发不会被当成重复。 */
    public void forgetPost(Long userId, String text) {
        limiter.reset("same-post", content(userId, text));
    }

    public void forgetReply(Long userId, String where, String text) {
        limiter.reset("same-reply", content(userId, where + "\n" + text));
    }

    private void once(String action, Long userId, String text) {
        if (!limiter.first(action, content(userId, text), LimitRules.SAME_CONTENT))
            throw new BusinessException(ResultCodeEnum.SAME_CONTENT);
    }

    private static String content(Long userId, String text) {
        return userId + ":" + DigestUtils.md5DigestAsHex(text.trim().getBytes(StandardCharsets.UTF_8));
    }

    // —— 私信

    public void message(Long userId) {
        limiter.check(LimitRules.MESSAGE.of(userId, settings.messages()), LimitRules.MESSAGE_DAY.of(userId, settings.dayMessages()));
    }

    /** 第一次找这个人聊。 */
    public void startChat(Long from, Long to) {
        limiter.check(LimitRules.NEW_CHAT.of(from));
        unanswered.start(from, to);
    }

    /** 对方还没回话时，只能先发几条。 */
    public boolean mayMessage(Long from, Long to) {
        return unanswered.send(from, to);
    }

    /** 刚才那条没存上，不算发过。 */
    public void messageLost(Long from, Long to) {
        unanswered.takeBack(from, to);
    }

    public void endChat(Long one, Long other) {
        unanswered.end(one, other);
    }

    /** 私信的连接，连上和每次发东西都算。 */
    public boolean socket(String userId) {
        return limiter.allows(LimitRules.SOCKET.of(userId));
    }

    /** 开放接口的实时连接，这个令牌又来连了一次。 */
    public boolean openStream(Long tokenId) {
        return limiter.allows(LimitRules.OPEN_STREAM.of(tokenId));
    }

    /** 让 AI 总结一个帖子。siteMax 是全站一天最多几次。 */
    public void summary(Long userId, int siteMax) {
        limiter.check(LimitRules.SUMMARY.of(userId), LimitRules.SUMMARY_ALL.of("all", siteMax));
    }

    // —— 输密码

    /**
     * 登录时，比对密码之前先记一次，对了再清掉。同一个账号连着输错太多次就要等一会儿，换着地址来猜也一样。
     * 在这台设备上登录成功过的人单独算，别人乱猜不会把他也关在门外。
     */
    public void loginTry(Long userId, String device) {
        passwordTry(LOGIN, loginOf(userId, device));
    }

    public void loggedIn(Long userId, String device) {
        limiter.reset(LOGIN, loginOf(userId, device));
        limiter.remember("login-device", deviceOf(userId, device), LimitRules.DEVICE_KEPT);
    }

    /** 用邮件重设了密码，是本人，重新数。 */
    public void passwordReset(Long userId, String device) {
        limiter.reset(LOGIN, userId);
        loggedIn(userId, device);
    }

    /** 改密码时填现在的密码，和登录分开数。 */
    public void oldPasswordTry(Long userId) {
        passwordTry("old-password", userId);
    }

    public void oldPasswordRight(Long userId) {
        limiter.reset("old-password", userId);
    }

    private void passwordTry(String action, Object who) {
        Wait wait = limiter.hit(List.of(new ActionLimiter.Limit(action, who, site.loginTries(), LimitRules.WRONG_PASSWORD_WAIT)));
        if (wait != null)
            throw new BusinessException(ResultCodeEnum.TOO_MANY_WRONG_PASSWORDS, wait);
    }

    private Object loginOf(Long userId, String device) {
        String known = deviceOf(userId, device);
        return limiter.remembers("login-device", known) ? known : userId;
    }

    private static String deviceOf(Long userId, String device) {
        return content(userId, device == null ? "" : device);
    }

    // —— 邮件和验证码

    /** 同一个邮箱，隔几分钟才能再发一封。 */
    public void mail(String email) {
        if (!limiter.first("mail", email.trim().toLowerCase(Locale.ROOT), Duration.ofMinutes(site.mailMinutes())))
            throw new BusinessException(ResultCodeEnum.TOO_SHORT_INTERVAL);
    }

    public void forgetMail(Long userId) {
        limiter.check(LimitRules.FORGET_MAIL.of(userId));
    }

    /** 猜一次图形验证码。minutes 是它多久过期，下同。 */
    public boolean captchaTry(String captchaId, long minutes) {
        return limiter.allows(new ActionLimiter.Limit("captcha", captchaId, LimitRules.CAPTCHA_TRIES, Duration.ofMinutes(minutes)));
    }

    /** 猜一次邮件里的六位数。 */
    public boolean codeTry(String key, long minutes) {
        return limiter.allows(new ActionLimiter.Limit("code", key, LimitRules.CODE_TRIES, Duration.ofMinutes(minutes)));
    }

    /** 换了新的六位数，重新数。 */
    public void resetCodeTries(String key) {
        limiter.reset("code", key);
    }

    // —— 通知

    /** 是不是头一回点这个赞，来回点就不再打扰对方。 */
    public boolean firstLike(Long userId, String type, Long targetId) {
        return limiter.first("like-notice", userId + ":" + type + ":" + targetId, LimitRules.LIKE_NOTICE);
    }
}
