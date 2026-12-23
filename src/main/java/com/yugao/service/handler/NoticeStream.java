package com.yugao.service.handler;

import com.yugao.constants.RedisKeyConstants;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 有新通知或新私信时，马上告诉本人的浏览器去取一次未读数。
 * 只说“有变化”，不带内容，所以连接留得比登录久一点也不会漏出什么。
 */
@Component
public class NoticeStream extends LiveStream {

    private static final int MAX_LISTENERS = 5000;
    /** 每个浏览器只连一条，一个账号最多登录 3 处，留一点余量 */
    private static final int EACH = 6;
    private static final long MAX_AGE_MS = 30 * 60_000L;

    public NoticeStream(StringRedisTemplate redis, RedisMessageListenerContainer container) {
        super(redis, container, RedisKeyConstants.NOTICE_STREAM, MAX_LISTENERS, MAX_AGE_MS);
    }

    /** 连接数到上限时返回 null。 */
    public SseEmitter join(Long userId) {
        return join(userId, EACH);
    }

    /** userId 是 0 时，告诉所有人。 */
    public void changed(Long userId) {
        if (userId != null) broadcast(userId.toString());
    }

    @Override
    protected void received(String text) {
        long target = Long.parseLong(text);
        deliver(who -> target == 0 || who == target, "changed", target == 0 ? "\"all\"" : "\"me\"");
    }
}
