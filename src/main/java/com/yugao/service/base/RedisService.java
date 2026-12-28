package com.yugao.service.base;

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

}

