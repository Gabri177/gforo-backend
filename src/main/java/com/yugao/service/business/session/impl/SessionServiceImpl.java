package com.yugao.service.business.session.impl;

import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.auth.DeviceSession;
import com.yugao.netty.util.WsUtil;
import com.yugao.service.base.RedisService;
import com.yugao.service.business.session.SessionService;
import com.yugao.service.handler.OnlineUserHandler;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SessionServiceImpl implements SessionService {

    private final RedisService redisService;
    private final WsUtil wsUtil;
    private final OnlineUserHandler onlineUserHandler;

    @Override
    public Set<DeviceSession> getSessions(Long userId) {
        String key = RedisKeyConstants.buildUserSessionKey(userId);
        return redisService.zRange(key, 0, -1)
                .stream()
                .map(json -> SerializeUtil.fromJson(json, DeviceSession.class))
                .collect(Collectors.toSet());
    }

    @Override
    public Optional<DeviceSession> findSession(Long userId, String deviceId) {
        return getSessions(userId).stream()
                .filter(session -> session.getDeviceId().equals(deviceId))
                .findFirst();
    }

    @Override
    public void updateSession(Long userId, DeviceSession session) {
        String key = RedisKeyConstants.buildUserSessionKey(userId);
        long now = System.currentTimeMillis();
        List<DeviceSession> old = getSessions(userId).stream()
                .filter(other -> !other.equals(session) && outlived(other, session, now)).toList();
        // 先存新的再删旧的，中间断了也不会把人踢下线
        redisService.zAdd(key, SerializeUtil.toJson(session), session.getLoginTimestamp());
        old.forEach(other -> redisService.zRemove(key, SerializeUtil.toJson(other)));
    }

    /**
     * 同一台设备重新登录过，以前那次就作废；只是换了通行证的，旧通行证用到它自己过期为止，
     * 不然同时发出的几个请求会有一个被拒绝。别的设备登录已经过期的，也顺手清掉。
     */
    private static boolean outlived(DeviceSession other, DeviceSession session, long now) {
        if (!other.getDeviceId().equals(session.getDeviceId()))
            return other.getRefreshExpireTimestamp() < now;
        return !other.getRefreshToken().equals(session.getRefreshToken()) || other.getAccessExpireTimestamp() < now;
    }

    @Override
    public void removeDevice(Long userId, String deviceId) {
        removeWhere(userId, session -> session.getDeviceId().equals(deviceId));
    }

    @Override
    public void removeOtherDevices(Long userId, String deviceId) {
        removeWhere(userId, session -> !session.getDeviceId().equals(deviceId));
    }

    /** 一台设备换过通行证就不止一份，要一起删，只删一份等于没有退出。 */
    private void removeWhere(Long userId, Predicate<DeviceSession> gone) {
        String key = RedisKeyConstants.buildUserSessionKey(userId);
        Map<Boolean, List<DeviceSession>> split = getSessions(userId).stream().collect(Collectors.partitioningBy(gone));
        split.get(true).forEach(session -> redisService.zRemove(key, SerializeUtil.toJson(session)));
        split.get(true).stream().map(DeviceSession::getDeviceId).distinct()
                .forEach(device -> wsUtil.disconnect(userId.toString(), device));
        if (split.get(false).isEmpty())
            onlineUserHandler.recordOffline(userId);
    }

    @Override
    public void removeAllSessions(Long userId) {
        getSessions(userId).forEach(session -> wsUtil.disconnect(userId.toString(), session.getDeviceId()));
        redisService.delete(RedisKeyConstants.buildUserSessionKey(userId));
        onlineUserHandler.recordOffline(userId);
    }

    @Override
    public void keepDevices(Long userId, int max) {
        Map<String, Long> lastLogin = getSessions(userId).stream()
                .collect(Collectors.toMap(DeviceSession::getDeviceId, DeviceSession::getLoginTimestamp, Math::max));
        lastLogin.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
                .skip(max)
                .forEach(device -> removeDevice(userId, device.getKey()));
    }

    @Override
    public boolean isDeviceSessionExist(Long userId, String deviceId) {
        return findSession(userId, deviceId).isPresent();
    }

    @Override
    public Long countSession(Long userId) {

        String key = RedisKeyConstants.buildUserSessionKey(userId);
        return redisService.zCard(key);
    }
}
