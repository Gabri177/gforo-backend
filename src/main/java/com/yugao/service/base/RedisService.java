package com.yugao.service.base;

import java.util.Map;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

public interface RedisService {

    void set(String key, String value);

    String get(String key);

    // 批量读取，返回顺序与 keys 一致，不存在的为 null
    List<String> multiGet(List<String> keys);

    void set(String key, String value, long timeout, TimeUnit unit);

    boolean hasKey(String key);

    void delete(String key);

    /** 原来没有才写上。同时来几次，只有一次返回 true。 */
    boolean setIfAbsent(String key, String value);

    /** 删掉，返回原来有没有。同时来几次，只有一次返回 true。 */
    boolean remove(String key);

    void setTemporarilyByMinutes(String key, String value, long timeoutByMinutes);

    void setObjectTemmporarilyByMinutes(String key, Object value, long timeoutByMinutes);

    <T> T getObject(String key, Class<T> clazz);

    /** 取出来就删掉，同时来两次也只有一次拿得到。没有时是 null。 */
    <T> T takeObject(String key, Class<T> clazz);

    void increment(String key, int i);

    void decrement(String key, int i);

    void zAdd(String key, String value, double score);

    void expire(String key, long timeout, TimeUnit unit);

    void zRemove(String key, String value);

    void zScore(String key, String value);

    Long zCard(String key);

    void zRemRangeByRank(String key, long start, long end);

    Set<String> zRange(String key, long start, long end);

    void sAdd(String key, String value);

    Long sCard(String key);

    Set<String> sMembers(String key);

    void sRemove(String key, String value);


    <T> T parse(String json, Class<T> clazz);

    /** 把 value 放进几个集合里，各留各的时间，只跑一趟。 */
    void sAddAll(String value, Map<String, Duration> sets);

    /** 总数和当天的数各加一，登录了的再记一下是谁，只跑一趟。 */
    void countVisit(String totalKey, String dayKey, String peopleKey, Long userId, Duration keep);
}
