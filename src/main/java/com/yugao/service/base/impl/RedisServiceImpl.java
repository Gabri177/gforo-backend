package com.yugao.service.base.impl;

import org.springframework.data.redis.core.script.RedisScript;
import java.util.stream.Stream;
import java.util.Map;
import java.time.Duration;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.exception.BusinessException;
import com.yugao.enums.ResultCodeEnum;
import com.yugao.service.base.RedisService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class RedisServiceImpl implements RedisService {

    // 几件事一趟做完。不用 executePipelined：它每次都会新开一个连接，人一多端口就用光了
    private static final RedisScript<Void> ADD_TO_SETS = RedisScript.of("""
            for i, key in ipairs(KEYS) do
                redis.call('SADD', key, ARGV[1])
                redis.call('EXPIRE', key, ARGV[i + 1])
            end
            """);
    private static final RedisScript<Void> COUNT_VISIT = RedisScript.of("""
            redis.call('INCR', KEYS[1])
            redis.call('INCR', KEYS[2])
            redis.call('EXPIRE', KEYS[2], ARGV[1])
            if ARGV[2] ~= '' then
                redis.call('SADD', KEYS[3], ARGV[2])
                redis.call('EXPIRE', KEYS[3], ARGV[1])
            end
            """);

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Override
    public void set(String key, String value) {

        redisTemplate.opsForValue().set(key, value);
    }

    @Override
    public String get(String key) {
        return redisTemplate.opsForValue().get(key);
    }

    @Override
    public List<String> multiGet(List<String> keys) {
        if (keys == null || keys.isEmpty())
            return Collections.emptyList();
        List<String> values = redisTemplate.opsForValue().multiGet(keys);
        return values == null ? Collections.emptyList() : values;
    }


    @Override
    public void set(String key, String value, long timeout, TimeUnit unit) {
        redisTemplate.opsForValue().set(key, value, timeout, unit);
    }

    @Override
    public boolean hasKey(String key) {
        return redisTemplate.hasKey(key);
    }

    @Override
    public void delete(String key) {
        redisTemplate.delete(key);
    }

    @Override
    public boolean setIfAbsent(String key, String value) {
        return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(key, value));
    }

    @Override
    public boolean remove(String key) {
        return Boolean.TRUE.equals(redisTemplate.delete(key));
    }

    @Override
    public void setTemporarilyByMinutes(String key, String value, long timeoutByMinutes) {
        redisTemplate.opsForValue().set(key, value, timeoutByMinutes, TimeUnit.MINUTES);
    }

    @Override
    public void setObjectTemmporarilyByMinutes(String key, Object value, long timeoutByMinutes) {
        try {
            String val = objectMapper.writeValueAsString(value);
            setTemporarilyByMinutes(key, val, timeoutByMinutes);
        } catch (Exception e) {
            throw new BusinessException(ResultCodeEnum.REDIS_SAVING_ERROR);
        }
    }

    @Override
    public <T> T getObject(String key, Class<T> clazz) {
        String json = get(key);
        if (json == null)
            throw new BusinessException(ResultCodeEnum.VERIFY_EXPIRED);
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception e) {
            throw new BusinessException(ResultCodeEnum.JSON_PARSE_ERROR);
        }
    }

    @Override
    public <T> T takeObject(String key, Class<T> clazz) {
        String json = redisTemplate.opsForValue().getAndDelete(key);
        if (json == null)
            return null;
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception e) {
            throw new BusinessException(ResultCodeEnum.JSON_PARSE_ERROR);
        }
    }

    @Override
    public void increment(String key, int i) {
        redisTemplate.opsForValue().increment(key, i);
    }

    @Override
    public void decrement(String key, int i) {
        redisTemplate.opsForValue().decrement(key, i);
    }

    @Override
    public void zAdd(String key, String value, double score) {

        redisTemplate.opsForZSet().add(key, value, score);
    }

    @Override
    public void expire(String key, long timeout, TimeUnit unit) {

        redisTemplate.expire(key, timeout, unit);
    }

    @Override
    public void zRemove(String key, String value) {

        redisTemplate.opsForZSet().remove(key, value);
    }

    @Override
    public void zScore(String key, String value) {

        redisTemplate.opsForZSet().score(key, value);
    }

    @Override
    public Long zCard(String key) {

        return redisTemplate.opsForZSet().size(key);
    }

    @Override
    public void zRemRangeByRank(String key, long start, long end) {

        redisTemplate.opsForZSet().removeRange(key, start, end);
    }

    @Override
    public Set<String> zRange(String key, long start, long end) {

        return redisTemplate.opsForZSet().range(key, start, end);
    }

    @Override
    public void sAdd(String key, String value) {

        redisTemplate.opsForSet().add(key, value);
    }

    @Override
    public Long sCard(String key) {

        return redisTemplate.opsForSet().size(key);
    }

    @Override
    public Set<String> sMembers(String key) {

        return redisTemplate.opsForSet().members(key);
    }

    @Override
    public void sRemove(String key, String value) {

        redisTemplate.opsForSet().remove(key, value);
    }


    @Override
    public <T> T parse(String json, Class<T> clazz) {
        try {
            return objectMapper.readValue(json, clazz);
        } catch (Exception e) {
            throw new BusinessException(ResultCodeEnum.JSON_PARSE_ERROR);
        }
    }

    @Override
    public void sAddAll(String value, Map<String, Duration> sets) {
        List<String> keys = List.copyOf(sets.keySet());
        Object[] args = Stream.concat(Stream.of(value), keys.stream().map(key -> seconds(sets.get(key)))).toArray();
        redisTemplate.execute(ADD_TO_SETS, keys, args);
    }

    @Override
    public void countVisit(String totalKey, String dayKey, String peopleKey, Long userId, Duration keep) {
        redisTemplate.execute(COUNT_VISIT, List.of(totalKey, dayKey, peopleKey), seconds(keep), userId == null ? "" : userId.toString());
    }

    private static String seconds(Duration duration) {
        return Long.toString(duration.toSeconds());
    }
}
