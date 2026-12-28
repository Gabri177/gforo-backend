package com.yugao.service.business.file.light;

import com.yugao.domain.file.Compression;
import com.yugao.domain.file.UploadFile;
import com.yugao.enums.LightEnum;
import com.yugao.util.serialize.SerializeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 等着压的图片和视频排的队，在 Redis 里。每个 key 是什么，写在另一头的 media/queue.go 里。
 * 准不准看数据库：这里丢了，{@link MediaService} 过一会儿会重新排上。所以 Redis 用不了时只记一笔，不报错。
 */
@Slf4j
@Component
@RequiredArgsConstructor
class MediaQueue {

    /** problem 是干不了的原因：disk 硬盘快满了，folder 文件夹没有权限。空的就是一切都好 */
    record Alive(String problem) {}

    /** 正在办的一件，办到百分之几 */
    record Now(String key, int percent) {}

    private static final String QUEUE = "media:queue", DOING = "media:doing", JOB = "media:job:", BELL = "media:bell";
    /** 这么大的图，压的时候要很多内存，和视频排在一起，一个一个来 */
    private static final long BIG_PICTURE = 8_000_000, BIG_GIF = 4 * 1024 * 1024;

    /** 已经在排、已经在办的，不会再排一遍 */
    private static final RedisScript<Long> ADD = new DefaultRedisScript<>("""
            if redis.call('ZSCORE', KEYS[1], ARGV[1]) or redis.call('ZSCORE', KEYS[2], ARGV[1]) then return 0 end
            redis.call('DEL', KEYS[3])
            redis.call('HSET', KEYS[3], 'body', ARGV[2], 'lane', ARGV[3], 'phase', ARGV[4])
            local time = redis.call('TIME')
            redis.call('ZADD', KEYS[1], ARGV[3] * 1e13 + time[1] * 1000 + math.floor(time[2] / 1000), ARGV[1])
            redis.call('LPUSH', KEYS[4], '1')
            redis.call('LTRIM', KEYS[4], 0, 0)
            return 1
            """, Long.class);
    /** 正在办的，几秒内会发现不用办了，自己停下 */
    private static final RedisScript<Long> REMOVE = new DefaultRedisScript<>("""
            redis.call('ZREM', KEYS[1], ARGV[1])
            redis.call('ZREM', KEYS[2], ARGV[1])
            return redis.call('DEL', KEYS[3])
            """, Long.class);

    private final StringRedisTemplate redis;

    void add(UploadFile file, Compression how) {
        boolean video = !file.getImage();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("video", video);
        body.put("quality", how.quality());
        body.put("maxSide", how.maxSide());
        body.put("width", file.getWidth());
        body.put("height", file.getHeight());
        // 视频先很快看一眼，做张封面，再慢慢压。看过的有时长
        boolean looked = video && file.getSeconds() != null;
        boolean big = !video && ((long) file.getWidth() * file.getHeight() > BIG_PICTURE || "image/gif".equals(file.getMime()) && file.getSize() > BIG_GIF);
        int lane = file.getLight() == LightEnum.OLDER ? 2 : looked || big ? 1 : 0;
        quietly(() -> redis.execute(ADD, List.of(QUEUE, DOING, JOB + file.getFileKey(), BELL),
                file.getFileKey(), SerializeUtil.toJson(body), String.valueOf(lane), looked ? "encode" : ""));
    }

    void remove(String key) {
        quietly(() -> redis.execute(REMOVE, List.of(QUEUE, DOING, JOB + key), key));
    }

    /** 没有人在干活就是 null */
    Alive alive() {
        String body = quietly(() -> redis.opsForValue().get("media:alive"));
        return body == null ? null : SerializeUtil.fromJson(body, Alive.class);
    }

    List<Now> now() {
        Set<String> doing = quietly(() -> redis.opsForZSet().range(DOING, 0, 9));
        return doing == null ? List.of() : doing.stream().map(key -> new Now(key, percent(key))).toList();
    }

    int percent(String key) {
        Object percent = quietly(() -> redis.opsForHash().get(JOB + key, "percent"));
        return percent == null ? 0 : Integer.parseInt(percent.toString());
    }

    private <T> T quietly(java.util.function.Supplier<T> task) {
        try {
            return task.get();
        } catch (RuntimeException e) {
            log.warn("压缩排的队现在用不了，过一会儿会重新排：{}", e.getMessage());
            return null;
        }
    }
}
