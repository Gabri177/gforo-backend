package com.yugao.service.business.town;

import com.yugao.constants.RedisKeyConstants;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.stream.LongStream;

/** 最近几个小时一共点了多少赞。赞本身不记时间，所以另外每半小时记一个数，过后自己消失。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LikePulse {

    private static final Duration SLOT = Duration.ofMinutes(30);

    private final StringRedisTemplate redis;

    /** 数不上不影响点赞 */
    public void liked() {
        try {
            String key = key(now());
            if (Objects.equals(redis.opsForValue().increment(key), 1L))
                redis.expire(key, Duration.ofHours(Weather.HOURS + 1));
        } catch (Exception e) {
            log.warn("点赞没数上：{}", e.getMessage());
        }
    }

    public long lately() {
        long now = now(), slots = Weather.HOURS * 60 / SLOT.toMinutes();
        List<String> counts = redis.opsForValue().multiGet(LongStream.rangeClosed(now - slots, now).mapToObj(LikePulse::key).toList());
        return counts == null ? 0 : counts.stream().filter(Objects::nonNull).mapToLong(Long::parseLong).sum();
    }

    private static long now() {
        return System.currentTimeMillis() / SLOT.toMillis();
    }

    private static String key(long slot) {
        return RedisKeyConstants.LIKE_PULSE + slot;
    }
}
