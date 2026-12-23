package com.yugao.service.business.community;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.limiter.ActionLimiter;
import com.yugao.service.limiter.ActionLimiter.Limit;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.DigestUtils;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** 发言前的检查：有没有过滤词、是不是太快、是不是刚发过一样的。 */
@Component
@RequiredArgsConstructor
public class ContentGuard {

    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}\\p{Mn}]");
    private static final Pattern LATIN = Pattern.compile("[\\x20-\\x7e]+");

    private final CommunitySettings settings;
    private final ActionLimiter limiter;

    /** 有过滤词就报错，并告诉对方是哪个词，方便改。 */
    public void words(String... texts) {
        String found = find(settings.words(), texts);
        if (found != null)
            throw new BusinessException(ResultCodeEnum.WORD_NOT_ALLOWED, Map.of("word", found));
    }

    static String find(List<String> words, String... texts) {
        for (String text : texts) {
            if (text == null || text.isBlank())
                continue;
            // 全角换半角，去掉看不见的字符
            String plain = INVISIBLE.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("").toLowerCase(Locale.ROOT);
            // 中文词中间夹空格、标点也算；英文词要整个词才算，不然会误伤
            StringBuilder dense = new StringBuilder();
            plain.codePoints().filter(Character::isLetterOrDigit).forEach(dense::appendCodePoint);
            for (String word : words) {
                String low = Normalizer.normalize(word, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT).trim();
                if (low.isEmpty())
                    continue;
                boolean hit;
                if (LATIN.matcher(low).matches()) {
                    hit = Pattern.compile("(?<![a-z0-9])" + Pattern.quote(low) + "(?![a-z0-9])").matcher(plain).find();
                } else {
                    StringBuilder key = new StringBuilder();
                    low.codePoints().filter(Character::isLetterOrDigit).forEach(key::appendCodePoint);
                    hit = key.length() > 0 && dense.indexOf(key.toString()) >= 0;
                }
                if (hit)
                    return word;
            }
        }
        return null;
    }

    private void once(String action, Long userId, String text) {
        if (!limiter.first(action, userId + ":" + DigestUtils.md5DigestAsHex(text.trim().getBytes(StandardCharsets.UTF_8)), Duration.ofMinutes(1)))
            throw new BusinessException(ResultCodeEnum.SAME_CONTENT);
    }

    public void post(Long userId, String title, String content) {
        words(title, content);
        limiter.check(new Limit("post", userId, settings.posts(), Duration.ofMinutes(10)), new Limit("post-day", userId, settings.dayPosts(), Duration.ofDays(1)));
        once("same-post", userId, title + "\n" + content);
    }

    /** where 是回在哪里：同一个地方一分钟内不能连着发一样的，别处可以。 */
    public void reply(Long userId, String where, String content) {
        words(content);
        limiter.check(new Limit("reply", userId, settings.replies(), Duration.ofMinutes(1)), new Limit("reply-day", userId, settings.dayReplies(), Duration.ofDays(1)));
        once("same-reply", userId, where + "\n" + content);
    }

    /** 没发成功时撤掉记号，马上重发不会被当成重复。 */
    public void forgetPost(Long userId, String title, String content) {
        limiter.reset("same-post", userId + ":" + DigestUtils.md5DigestAsHex((title + "\n" + content).trim().getBytes(StandardCharsets.UTF_8)));
    }

    public void forgetReply(Long userId, String where, String content) {
        limiter.reset("same-reply", userId + ":" + DigestUtils.md5DigestAsHex((where + "\n" + content).trim().getBytes(StandardCharsets.UTF_8)));
    }

    /** 私信不看内容，只限次数。 */
    public void message(Long userId) {
        limiter.check(new Limit("message", userId, settings.messages(), Duration.ofMinutes(1)), new Limit("message-day", userId, settings.dayMessages(), Duration.ofDays(1)));
    }

    /** 主动找没聊过的人，一天只能找这么多个，不然可以给全站的人群发。 */
    public void newChat(Long userId) {
        limiter.check(new Limit("new-chat-day", userId, 30, Duration.ofDays(1)));
    }
}
