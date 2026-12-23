package com.yugao.service.limiter;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/** 一段时间里最多做几次。计数在 Redis 里，后端开几台都算在一起。 */
@Component
@RequiredArgsConstructor
public class ActionLimiter {

    private static final RedisScript<Long> HIT = new DefaultRedisScript<>("""
            local n = redis.call('INCR', KEYS[1])
            if n == 1 or redis.call('PTTL', KEYS[1]) < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[2]) end
            if n > tonumber(ARGV[1]) then return redis.call('PTTL', KEYS[1]) end
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;

    private static String key(String action, Object who) {
        return "limit:" + action + ":" + who;
    }

    /** 记一次。没超过返回 0，超过了返回还要等几秒。 */
    public long hit(String action, Object who, int max, Duration window) {
        Long left = redis.execute(HIT, List.of(key(action, who)), String.valueOf(max), String.valueOf(window.toMillis()));
        return left == null || left <= 0 ? 0 : (left + 999) / 1000;
    }

    /** 记一次，超过了就报错，并告诉对方要等几秒。 */
    public void check(String action, Object who, int max, Duration window) {
        long seconds = hit(action, who, max, window);
        if (seconds > 0)
            throw new BusinessException(ResultCodeEnum.TOO_MANY_ACTIONS, Map.of("seconds", seconds));
    }

    /** 第一次返回 true；window 之内再来同样的返回 false。 */
    public boolean first(String action, Object who, Duration window) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(action, who), "1", window));
    }

    public void reset(String action, Object who) {
        redis.delete(key(action, who));
    }
}
