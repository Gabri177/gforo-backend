package com.yugao.service.limiter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.exception.BusinessException;
import com.yugao.service.limiter.ActionLimiter.Limit;
import com.yugao.service.limiter.ActionLimiter.Wait;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ActionLimiterTest {

    private static final Limit FAST = new Limit("reply", 7L, 10, Duration.ofMinutes(1));
    private static final Limit DAILY = new Limit("reply-day", 7L, 200, Duration.ofDays(1));

    private static ActionLimiter answering(long which, long millis) {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.execute(any(RedisScript.class), eq(List.of("limit:reply:7", "limit:reply-day:7")), eq("10"), eq("60000"), eq("200"), eq("86400000")))
                .thenReturn(List.of(which, millis));
        return new ActionLimiter(redis);
    }

    @Test
    void saysNothingWhenThereIsRoom() {
        assertNull(answering(0, 0).hit(List.of(FAST, DAILY)));
    }

    @Test
    void tellsGoingTooFastFromUsingUpTheDay() {
        assertEquals(new Wait(42, false), answering(1, 41_001).hit(List.of(FAST, DAILY)));
        assertEquals(new Wait(3600, true), answering(2, 3_600_000).hit(List.of(FAST, DAILY)));
    }

    @Test
    void theWaitReachesTheWebsite() throws Exception {
        BusinessException error = assertThrows(BusinessException.class, () -> answering(2, 60_000).check(FAST, DAILY));
        assertEquals("{\"seconds\":60,\"day\":true}", new ObjectMapper().writeValueAsString(error.getData()));
    }
}
