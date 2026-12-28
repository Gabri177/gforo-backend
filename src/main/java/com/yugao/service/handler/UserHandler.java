package com.yugao.service.handler;

import com.yugao.constants.RedisKeyConstants;
import com.yugao.domain.user.User;
import com.yugao.service.base.RedisService;
import com.yugao.service.data.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UserHandler {

    private final RedisService redisService;
    private final UserService userService;
    private static final long KEEP_MINUTES = 3;

    /** 最多晚 3 分钟：到时间就重新读，不会因为一直有人看就一直是旧的。 */
    public User getUser(Long userId){
        String key = RedisKeyConstants.buildUserCacheKey(userId);
        String cached = redisService.get(key);
        if (cached != null)
            return redisService.parse(cached, User.class);
        User user = userService.getUserById(userId);
        if (user != null)
            redisService.setObjectTemmporarilyByMinutes(key, user, KEEP_MINUTES);
        return user;
    }

    public void updateUserCache(Long userId){
        User user = userService.getUserById(userId);
        String key = RedisKeyConstants.buildUserCacheKey(userId);
        redisService.setObjectTemmporarilyByMinutes(key, user, KEEP_MINUTES);
    }

    public void deleteUserCache(Long userId){
        String key = RedisKeyConstants.buildUserCacheKey(userId);
        redisService.delete(key);
    }
}
