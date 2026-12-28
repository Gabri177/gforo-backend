package com.yugao.service.handler;

import org.springframework.dao.DataAccessException;
import lombok.extern.slf4j.Slf4j;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;
import java.time.Duration;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.user.User;
import com.yugao.service.base.RedisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Component
@RequiredArgsConstructor
public class OnlineUserHandler {

    private final RedisService redisService;
    private final UserHandler userHandler;
    private static final long EVERY_NANOS = 30_000_000_000L;
    private final Map<Long, Long> recorded = new ConcurrentHashMap<>();
    private static final String KEY = RedisKeyConstants.ONLINE_USER;
    private static final String DAILY_ACTIVE_KEY = RedisKeyConstants.DAILY_ACTIVE_USER;
    private static final String MONTHLY_ACTIVE_KEY = RedisKeyConstants.MONTHLY_ACTIVE_USER;


    /** 每次请求都会来，同一个人半分钟记一次就够。 */
    public void recordOnline(Long userId) {
        long now = System.nanoTime();
        Long last = recorded.get(userId);
        if (last != null && now - last < EVERY_NANOS)
            return;
        if (recorded.size() > 50_000)
            recorded.values().removeIf(at -> now - at >= EVERY_NANOS);
        recorded.put(userId, now);
        String id = userId.toString();
        try {
            redisService.sAddAll(id, Map.of(
                    KEY, Duration.ofMinutes(3), // 可调
                    DAILY_ACTIVE_KEY, Duration.ofHours(36), // 日活
                    MONTHLY_ACTIVE_KEY, Duration.ofDays(40))); // 月活
            // 上面的 KEY 是大家共用一个过期时间，只够数人数。要知道某个人在不在，看这个
            redisService.set(RedisKeyConstants.ONLINE_NOW + id, "1", 3, TimeUnit.MINUTES);
        } catch (DataAccessException e) {
            log.debug("少记了一次在线：{}", e.getMessage()); // 不能因为这个就当成没登录
        }
    }

    public void recordOffline(Long userId) {
        recorded.remove(userId);

        redisService.sRemove(KEY, userId.toString());
        redisService.delete(RedisKeyConstants.ONLINE_NOW + userId);
    }

    /** 这些人里，现在在的是哪几个。 */
    public Set<Long> online(Collection<Long> userIds) {
        List<Long> ids = List.copyOf(userIds);
        if (ids.isEmpty())
            return Set.of();
        List<String> found = redisService.multiGet(ids.stream().map(id -> RedisKeyConstants.ONLINE_NOW + id).toList());
        return IntStream.range(0, ids.size()).filter(i -> found.get(i) != null).mapToObj(ids::get).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public long getOnlineCount() {
        return redisService.sCard(KEY);
    }

    public Set<User> getOnlineUsers() {
        Set<String> userJson =  redisService.sMembers(KEY);
        return userJson.stream()
                .map(userId -> userHandler.getUser(Long.parseLong(userId)))
                .collect(Collectors.toSet());
    }
}

