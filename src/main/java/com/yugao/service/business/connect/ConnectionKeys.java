package com.yugao.service.business.connect;

import com.yugao.service.business.token.AccessTokens;
import com.yugao.util.security.SecretCipher;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 连接用的两种令牌都是算出来的，不是随机的：哪条连接、第几轮、第几次刷新、什么时候发的，加上只有服务器盖得出来的章。
 * 所以数据库里不用存 refresh_token，也认得出每一个是不是自己发的、有多旧；
 * 同一次刷新问几遍，得到的都是同一对，断网重试和几个窗口同时来都不会乱。
 */
@Component
@RequiredArgsConstructor
class ConnectionKeys {

    static final String PREFIX = "gr_";
    private static final Pattern SHAPE = Pattern.compile(PREFIX + "([0-9a-z]{1,13})_([0-9a-z]{1,6})_([0-9a-z]{1,6})_([0-9a-z]{1,9})_([0-9A-Za-z]{" + Secrets.LENGTH + "})");

    private final SecretCipher cipher;

    /** 是哪条连接、第几轮、第几次刷新时发的，什么时候发的 */
    record Turn(long connection, int epoch, int turn, Date at) {

        private String text() {
            return String.join("_", Long.toString(connection, 36), Integer.toString(epoch, 36), Integer.toString(turn, 36), Long.toString(at.getTime() / 1000, 36));
        }
    }

    String refresh(Turn turn) {
        return PREFIX + turn.text() + "_" + stamp("refresh", turn);
    }

    String access(Turn turn) {
        return AccessTokens.PREFIX + stamp("access", turn);
    }

    /** 给同一台电脑上另外开着的窗口的，和现在那一对没有关系。 */
    String window(long connection, int epoch, Date at) {
        return AccessTokens.PREFIX + stamp("window", new Turn(connection, epoch, 0, at));
    }

    private String stamp(String kind, Turn turn) {
        return Secrets.letters(cipher.seal("connection:" + kind + ":" + turn.text()));
    }

    /** 不是我们发的，返回 null。 */
    Turn read(String refresh) {
        Matcher parts = refresh == null ? null : SHAPE.matcher(refresh);
        if (parts == null || !parts.matches())
            return null;
        try {
            Turn turn = new Turn(Long.parseLong(parts.group(1), 36), Integer.parseInt(parts.group(2), 36), Integer.parseInt(parts.group(3), 36),
                    new Date(Long.parseLong(parts.group(4), 36) * 1000));
            return Secrets.same(refresh(turn), refresh) ? turn : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
