package com.yugao.service.business.session;

import com.yugao.domain.auth.DeviceSession;
import com.yugao.service.business.session.impl.SessionServiceImpl;
import com.yugao.service.base.RedisService;
import com.yugao.service.handler.OnlineUserHandler;
import com.yugao.netty.util.WsUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 换过几次通行证以后，退出和改密码仍然要退得干净。 */
class SessionServiceTest {

    private static final long USER = 7L;
    private static final long HOUR = 3_600_000;

    private final Set<String> stored = new LinkedHashSet<>();
    private final RedisService redis = mock(RedisService.class);
    private final WsUtil sockets = mock(WsUtil.class);
    private final OnlineUserHandler online = mock(OnlineUserHandler.class);
    private final SessionService sessions = new SessionServiceImpl(redis, sockets, online);

    @BeforeEach
    void store() {
        when(redis.zRange(anyString(), anyLong(), anyLong())).thenAnswer(call -> new LinkedHashSet<>(stored));
        doAnswer(call -> stored.add(call.getArgument(1))).when(redis).zAdd(anyString(), anyString(), anyDouble());
        doAnswer(call -> stored.remove(call.<String>getArgument(1))).when(redis).zRemove(anyString(), anyString());
    }

    @Test
    void signingOutEndsEveryCopyOfTheDevice() {
        login("phone", "r1", "a1", 1);
        login("phone", "r1", "a2", 1);
        login("laptop", "r2", "b1", 2);
        sessions.removeDevice(USER, "phone");
        assertThat(tokens()).containsExactly("b1");
        verify(sockets).disconnect("7", "phone");
        verify(online, never()).recordOffline(any());
    }

    @Test
    void theLastDeviceLeavingMeansOffline() {
        login("phone", "r1", "a1", 1);
        sessions.removeDevice(USER, "phone");
        assertThat(stored).isEmpty();
        verify(online).recordOffline(USER);
    }

    @Test
    void changingThePasswordKeepsOnlyThisDevice() {
        login("phone", "r1", "a1", 1);
        login("laptop", "r2", "b1", 2);
        login("laptop", "r2", "b2", 2);
        login("tablet", "r3", "c1", 3);
        sessions.removeOtherDevices(USER, "laptop");
        assertThat(tokens()).containsExactlyInAnyOrder("b1", "b2");
        verify(sockets, never()).disconnect("7", "laptop");
    }

    @Test
    void anOldPassStaysOnlyUntilItExpires() {
        save("phone", "r1", "expired", 1, -HOUR, HOUR);
        save("phone", "r1", "stillGood", 1, HOUR, HOUR);
        login("phone", "r1", "newest", 1);
        assertThat(tokens()).containsExactlyInAnyOrder("stillGood", "newest");
    }

    @Test
    void signingInAgainReplacesTheEarlierSignIn() {
        login("phone", "r1", "a1", 1);
        save("forgotten", "r0", "old", 0, -HOUR, -HOUR);
        login("phone", "r2", "a2", 2);
        assertThat(tokens()).containsExactly("a2");
    }

    @Test
    void theLimitCountsDevicesNotPasses() {
        login("first", "r1", "a", 1);
        login("second", "r2", "b", 2);
        login("third", "r3", "c1", 3);
        login("third", "r3", "c2", 3);
        login("third", "r3", "c3", 3);
        login("fourth", "r4", "d", 4);
        sessions.keepDevices(USER, 3);
        assertThat(tokens()).containsExactlyInAnyOrder("b", "c1", "c2", "c3", "d");
    }

    private void login(String device, String refresh, String access, long at) {
        save(device, refresh, access, at, HOUR, 24 * HOUR);
    }

    private void save(String device, String refresh, String access, long at, long accessFor, long refreshFor) {
        DeviceSession session = new DeviceSession();
        session.setDeviceId(device);
        session.setRefreshToken(refresh);
        session.setAccessToken(access);
        session.setLoginTimestamp(at);
        session.setAccessExpireTimestamp(System.currentTimeMillis() + accessFor);
        session.setRefreshExpireTimestamp(System.currentTimeMillis() + refreshFor);
        sessions.updateSession(USER, session);
    }

    private Set<String> tokens() {
        return sessions.getSessions(USER).stream().map(DeviceSession::getAccessToken).collect(Collectors.toSet());
    }
}
