package com.yugao.service.business.open;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.token.AccessToken;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.security.TokenUser;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 带着同一个 Idempotency-Key 再来，不会做两遍。Redis 用一个 Map 代替 */
class RepeatsTest {

    private final Map<String, String> kept = new HashMap<>();
    private final AtomicInteger times = new AtomicInteger();
    private final Repeats repeats;

    @SuppressWarnings("unchecked")
    RepeatsTest() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> values = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(values);
        when(values.setIfAbsent(anyString(), anyString(), any(Duration.class))).thenAnswer(call -> kept.putIfAbsent(call.getArgument(0), call.getArgument(1)) == null);
        when(values.get(any())).thenAnswer(call -> kept.get(call.<String>getArgument(0)));
        org.mockito.Mockito.doAnswer(call -> kept.put(call.getArgument(0), call.getArgument(1))).when(values).set(anyString(), anyString(), any(Duration.class));
        when(redis.delete(anyString())).thenAnswer(call -> kept.remove(call.<String>getArgument(0)) != null);
        repeats = new Repeats(redis, new ObjectMapper());
    }

    private static TokenUser token(long id) {
        AccessToken token = new AccessToken();
        token.setId(id);
        token.setName("t");
        token.setScopes("post");
        return new TokenUser(7L, "someone", token, List.of());
    }

    private Repeats.Done<Integer> run(long token, String key, String request) {
        Repeats.Done<?>[] done = new Repeats.Done<?>[1];
        OpenEvents.as(token(token), () -> done[0] = repeats.run(key, "post", request, Integer.class, times::incrementAndGet));
        @SuppressWarnings("unchecked") Repeats.Done<Integer> result = (Repeats.Done<Integer>) done[0];
        return result;
    }

    @Test
    void theSameKeyGivesTheFirstAnswer() {
        assertEquals(new Repeats.Done<>(1, false), run(1, "k", "hello"));
        assertEquals(new Repeats.Done<>(1, true), run(1, "k", "hello"));
        assertEquals(1, times.get());
        // 别的令牌、别的钥匙、没有钥匙，都各算各的
        assertEquals(2, run(2, "k", "hello").value());
        assertEquals(3, run(1, "k2", "hello").value());
        assertEquals(4, run(1, null, "hello").value());
        assertEquals(5, run(1, " ", "hello").value());
    }

    @Test
    void theSameKeyForSomethingElseIsAMistake() {
        run(1, "k", "hello");
        assertEquals(ResultCodeEnum.IDEMPOTENCY_REUSED, assertThrows(BusinessException.class, () -> run(1, "k", "bye")).getResultCode());
        assertThrows(OpenApi.Refused.class, () -> run(1, "k".repeat(101), "hello"));
        assertEquals(1, times.get());
    }

    @Test
    void whileItIsRunningTheSecondWaits() {
        OpenEvents.as(token(1), () -> repeats.run("k", "post", "hello", Integer.class, () -> {
            assertEquals(ResultCodeEnum.IDEMPOTENCY_BUSY, assertThrows(BusinessException.class, () -> repeats.run("k", "post", "hello", Integer.class, () -> 9)).getResultCode());
            return 1;
        }));
    }

    @Test
    void whatFailedMayBeTriedAgain() {
        assertThrows(IllegalStateException.class, () -> OpenEvents.as(token(1), () -> repeats.run("k", "post", "hello", Integer.class, () -> {
            throw new IllegalStateException("database is down");
        })));
        assertEquals(new Repeats.Done<>(1, false), run(1, "k", "hello"));
    }

    private String again(long token, String what, String request) {
        String[] key = new String[1];
        OpenEvents.as(token(token), () -> key[0] = repeats.again(what, request, Duration.ofHours(1)));
        return key[0];
    }

    /** 没给钥匙的，内容一样就给一样的钥匙。换个令牌、换件事、改一个字，都不一样 */
    @Test
    void theVerySameThingIsRecognisedWithoutAKey() {
        String key = again(1, "post", "my secret text");
        assertEquals(key, again(1, "post", "my secret text"));
        assertNotEquals(key, again(2, "post", "my secret text"));
        assertNotEquals(key, again(1, "reply 5", "my secret text"));
        assertNotEquals(key, again(1, "post", "my secret text."));
        assertFalse(kept.keySet().toString().contains("secret"));
    }

    /** 钥匙可能是别人能猜到的，也不能从 Redis 里看出来写了什么 */
    @Test
    void neitherTheKeyNorTheTextIsStored() {
        run(1, "my-key", "my secret text");
        assertFalse(kept.toString().contains("my-key") || kept.toString().contains("secret"));
    }
}
