package com.yugao.service.business.session;

import com.yugao.domain.auth.DeviceSession;

import java.util.Optional;
import java.util.Set;

public interface SessionService {

    Set<DeviceSession> getSessions(Long userId);
    Optional<DeviceSession> findSession(Long userId, String deviceId);
    void updateSession(Long userId, DeviceSession session);
    /** 这台设备退出登录 */
    void removeDevice(Long userId, String deviceId);

    /** 除了这台，别的设备都退出登录 */
    void removeOtherDevices(Long userId, String deviceId);
    /** 所有设备都退出登录 */
    void removeAllSessions(Long userId);

    /** 只留最近登录的几台设备 */
    void keepDevices(Long userId, int max);
    boolean isDeviceSessionExist(Long userId, String deviceId);
    Long countSession(Long userId);
}
