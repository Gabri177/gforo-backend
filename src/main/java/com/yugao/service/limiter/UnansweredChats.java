package com.yugao.service.limiter;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/** 找没聊过的人说话，对方回话之前最多发几条。有记录就是还在等对方回话，没有就是随便聊。 */
@Component
@RequiredArgsConstructor
class UnansweredChats {

    private static final RedisScript<Long> SEND = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 1 and redis.call('INCR', KEYS[1]) > tonumber(ARGV[1]) then return 0 end
            redis.call('DEL', KEYS[2])
            return 1
            """, Long.class);

    private static final RedisScript<Long> TAKE_BACK = new DefaultRedisScript<>("""
            if tonumber(redis.call('GET', KEYS[1]) or '0') > 0 then redis.call('DECR', KEYS[1]) end
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;

    private static String key(Long from, Long to) {
        return "chat_limit:" + from + ":" + to;
    }

    /** 上次发过几条接着算，不然把聊天删掉再打开，又能多发几条。 */
    void start(Long from, Long to) {
        String sent = redis.opsForValue().get(key(from, to));
        redis.opsForValue().set(key(from, to), sent == null ? "0" : sent);
    }

    /** 记一条，返回能不能发。能发的话，对方就不用再等我回话了。 */
    boolean send(Long from, Long to) {
        return Long.valueOf(1).equals(redis.execute(SEND, List.of(key(from, to), key(to, from)), String.valueOf(LimitRules.UNANSWERED)));
    }

    /** 刚记的那条没存上，还回去。 */
    void takeBack(Long from, Long to) {
        redis.execute(TAKE_BACK, List.of(key(from, to)));
    }

    /** 聊天删掉了，两边的记录都先留着，过一阵子才忘。 */
    void end(Long one, Long other) {
        redis.expire(key(one, other), LimitRules.UNANSWERED_KEPT);
        redis.expire(key(other, one), LimitRules.UNANSWERED_KEPT);
    }
}
