package com.yugao.service.business.open;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.token.AccessTokens;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * 网断了，程序不知道刚才那次成没成，可以带着同一个 Idempotency-Key 再来一次：做过了就把上次的结果再给一遍，不会发出两条。
 * 没做成的不记，可以马上再试。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Repeats {

    /** replayed 是这次没有真的做，给的是上次的结果 */
    public record Done<T>(T value, boolean replayed) {
    }

    private static final int MAX_KEY = 100;
    /** 还没做完时占着位置。中途服务器停了，过这么久可以再试 */
    private static final Duration RUNNING = Duration.ofMinutes(2);
    private static final Duration KEPT = Duration.ofDays(1);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    /**
     * 对方没给 key 时，替它想一个：within 之内再来一模一样的，得到的是同一个，也就只做一次。
     * agent 断在半路，再打开时不记得给过什么 key，内容却是一样的。返回 null 就是没法记，照常做。
     */
    public String again(String what, Object request, Duration within) {
        String place = "open:again:" + Bookmarks.owner(OpenApi.me()) + ":" + AccessTokens.hash(what + "\n" + write(request)), fresh = UUID.randomUUID().toString();
        try {
            if (Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(place, fresh, within)))
                return fresh;
            String before = redis.opsForValue().get(place);
            return before == null ? fresh : before;
        } catch (DataAccessException e) {
            log.warn("认不出是不是重复的：{}", e.getMessage());
            return null;
        }
    }

    /** key 是空的，就是对方没有要求，照常做。what 是哪个接口，连同请求的内容一起认。 */
    public <T> Done<T> run(String key, String what, Object request, Class<T> type, Supplier<T> action) {
        if (key == null || key.isBlank())
            return new Done<>(action.get(), false);
        if (key.length() > MAX_KEY)
            throw new OpenApi.Refused("Idempotency-Key can have at most 100 characters");
        String place = "open:once:" + Bookmarks.owner(OpenApi.me()) + ":" + AccessTokens.hash(key);
        String mark = AccessTokens.hash(what + "\n" + write(request));
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(place, mark, RUNNING)))
            return new Done<>(before(redis.opsForValue().get(place), mark, type), true);
        T value;
        try {
            value = action.get();
        } catch (RuntimeException e) {
            redis.delete(place);
            throw e;
        }
        try {
            redis.opsForValue().set(place, mark + "\n" + write(value), KEPT);
        } catch (RuntimeException e) {
            // 已经做成了，不能因为没记住就说失败
            log.warn("没记住这次的结果：{}", e.getMessage());
        }
        return new Done<>(value, false);
    }

    private <T> T before(String kept, String mark, Class<T> type) {
        if (kept == null)
            throw new BusinessException(ResultCodeEnum.IDEMPOTENCY_BUSY);
        if (!kept.startsWith(mark))
            throw new BusinessException(ResultCodeEnum.IDEMPOTENCY_REUSED);
        if (kept.length() == mark.length())
            throw new BusinessException(ResultCodeEnum.IDEMPOTENCY_BUSY);
        try {
            return json.readValue(kept.substring(mark.length() + 1), type);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private String write(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
