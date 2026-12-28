package com.yugao.service.handler;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collection;
import java.util.Objects;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** 谁都能连的推送：一个人占不满，占满了也给登录了的和网站自己留着位置。 */
class LiveStreamTest {

    private static final int MAX = 500;
    private final PixelStream stream = new PixelStream(mock(StringRedisTemplate.class), mock(RedisMessageListenerContainer.class));

    private long came(Stream<SseEmitter> wanted) {
        return wanted.filter(Objects::nonNull).count();
    }

    @Test
    void oneAddressNeverHoldsMoreThanItsShare() {
        assertEquals(MAX, came(IntStream.range(0, MAX).mapToObj(i -> stream.join(null, "1.2.3.4", false))));
        assertEquals(LiveStream.PUBLIC_EACH, stream.size());
        assertNotNull(stream.join(null, "5.6.7.8", false));
        assertEquals(LiveStream.PUBLIC_EACH + 1, stream.size());
    }

    @Test
    void manyAddressesAtOnceCannotGetMoreEither() {
        IntStream.range(0, 300).parallel().forEach(i -> stream.join(null, "1.2.3.4", false));
        assertEquals(LiveStream.PUBLIC_EACH, stream.size());
    }

    @Test
    void strangersLeaveRoomForMembersAndForTheSiteItself() {
        assertEquals(MAX - LiveStream.RESERVED, came(IntStream.range(0, MAX).mapToObj(i -> stream.join(null, "9.9." + i / 250 + "." + i % 250, false))));
        assertNull(stream.join(null, "5.6.7.8", false));
        assertNotNull(stream.join(null, "10.0.0.2", true));
        assertEquals(LiveStream.RESERVED - 1, came(IntStream.range(0, 200).mapToObj(i -> stream.join((long) i + 1, "5.6.7.8", false))));
        assertEquals(MAX, stream.size());
    }

    /** 第一句要由请求自己的线程写出去，不能交给别的线程，不然两边会同时动这次回应的头 */
    @Test
    void theFirstWordsWaitForTheRequestItself() {
        for (int i = 0; i < 200; i++)
            assertEquals(1, ((Collection<?>) ReflectionTestUtils.getField(stream.join((long) i, "1.2.3.4", false), "earlySendAttempts")).size());
    }

    /** 一间办公室里登录了的人各算各的 */
    @Test
    void membersBehindOneAddressDoNotPushEachOtherOut() {
        assertEquals(40, came(IntStream.range(0, 40).mapToObj(i -> stream.join((long) i + 1, "5.6.7.8", false))));
        assertEquals(40, stream.size());
    }
}
