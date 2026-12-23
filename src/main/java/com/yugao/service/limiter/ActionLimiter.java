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
import java.util.stream.Stream;

/** 一段时间里最多做几次。计数在 Redis 里，后端开几台都算在一起。 */
@Component
@RequiredArgsConstructor
public class ActionLimiter {

    /** 先看有没有到顶的，有就都不记，返回要等得最久的是第几个、还要等多少毫秒；都没到顶才一起记上。 */
    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> HIT = new DefaultRedisScript<>("""
            local which, wait = 0, 0
            for i, key in ipairs(KEYS) do
              if tonumber(redis.call('GET', key) or '0') >= tonumber(ARGV[i * 2 - 1]) then
                local left = redis.call('PTTL', key)
                if left < 0 then redis.call('DEL', key) end
                if left > wait then which, wait = i, left end
              end
            end
            if which > 0 then return { which, wait } end
            for i, key in ipairs(KEYS) do
              if redis.call('INCR', key) == 1 then redis.call('PEXPIRE', key, ARGV[i * 2]) end
            end
            return { 0, 0 }
            """, List.class);

    /** who 在 window 这么长的时间里，最多做 max 次 action。 */
    public record Limit(String action, Object who, int max, Duration window) {}

    /** 还要等几秒。day 是一天的次数用完了，不是手太快。 */
    public record Wait(long seconds, boolean day) {}

    private final StringRedisTemplate redis;

    private static String key(String action, Object who) {
        return "limit:" + action + ":" + who;
    }

    /** 几个上限一起算一次。都没到顶返回 null，有到顶的返回要等多久。 */
    public Wait hit(List<Limit> limits) {
        List<String> keys = limits.stream().map(limit -> key(limit.action(), limit.who())).toList();
        Object[] args = limits.stream().flatMap(limit -> Stream.of(limit.max(), limit.window().toMillis())).map(String::valueOf).toArray();
        List<?> answer = redis.execute(HIT, keys, args);
        int which = answer == null ? 0 : ((Number) answer.get(0)).intValue();
        if (which == 0)
            return null;
        return new Wait((((Number) answer.get(1)).longValue() + 999) / 1000, limits.get(which - 1).window().compareTo(Duration.ofDays(1)) >= 0);
    }

    /** 记一次。没超过返回 0，超过了返回还要等几秒。 */
    public long hit(String action, Object who, int max, Duration window) {
        Wait wait = hit(List.of(new Limit(action, who, max, window)));
        return wait == null ? 0 : wait.seconds();
    }

    /** 记一次，超过了就报错，并告诉对方要等多久。 */
    public void check(Limit... limits) {
        Wait wait = hit(List.of(limits));
        if (wait != null)
            throw new BusinessException(ResultCodeEnum.TOO_MANY_ACTIONS, wait);
    }

    public void check(String action, Object who, int max, Duration window) {
        check(new Limit(action, who, max, window));
    }

    /** 第一次返回 true；window 之内再来同样的返回 false。 */
    public boolean first(String action, Object who, Duration window) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key(action, who), "1", window));
    }

    public void reset(String action, Object who) {
        redis.delete(key(action, who));
    }
}
