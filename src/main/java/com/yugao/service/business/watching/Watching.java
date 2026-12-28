package com.yugao.service.business.watching;

import com.yugao.domain.comment.Comment;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 每个帖子现在有几个人在看、有没有人正在写。
 * <p>
 * 浏览器只和网站的服务器连着，几个人在看由它来数，隔几秒把每个帖子的人数报过来一次，所以花多少力气只看
 * 有几个帖子有人看，和有几千个人在看没有关系。网站有几台就报几份，这里加起来。哪一台没消息了，它那份过一会儿就不算。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class Watching {

    /** 一份人数最多信这么久，网站每 10 秒左右报一次 */
    static final Duration TRUST = Duration.ofSeconds(25);
    private static final Duration KEEP = Duration.ofSeconds(60);
    /** 一台网站报的人数最多信到这么多，免得乱报 */
    static final int MOST = 5_000;

    private static final String KEY = "watching:", SITE = "s:", REPLY = "reply", FOUND = "found";
    /** 有人在看时才记，没人看的帖子不留东西 */
    private static final DefaultRedisScript<Long> NOTE = new DefaultRedisScript<>(
            "if redis.call('exists', KEYS[1]) == 1 then return redis.call('hset', KEYS[1], ARGV[1], ARGV[2]) end return 0", Long.class);

    /** 一台网站上有几个人在看、几个人正在写 */
    public record Here(int watching, int typing) {}

    /** @param reply 有人在看以后，最新的一条回复是哪条，没有就是空的；found 是金砖什么时候被挖走的 */
    public record Now(int watching, int typing, Long reply, Long found) {}

    private final StringRedisTemplate redis;

    /** 网站报来自己那份，顺便把现在的总数带回去。watching 是 0 就是都走了。 */
    public Map<Long, Now> sync(String site, Map<Long, Here> posts) {
        long now = System.currentTimeMillis();
        List<Long> ids = new ArrayList<>(posts.keySet());
        List<Object> answers = redis.executePipelined((RedisCallback<Object>) connection -> {
            for (Long id : ids) {
                byte[] key = bytes(KEY + id), field = bytes(SITE + site);
                Here here = posts.get(id);
                if (here.watching() <= 0)
                    connection.hashCommands().hDel(key, field);
                else {
                    connection.hashCommands().hSet(key, field, bytes(write(here, now)));
                    connection.keyCommands().pExpire(key, KEEP.toMillis());
                }
            }
            for (Long id : ids)
                connection.hashCommands().hGetAll(bytes(KEY + id));
            return null;
        });
        Map<Long, Now> result = new HashMap<>();
        // 前面是写的结果，最后几个才是读出来的
        int from = answers.size() - ids.size();
        for (int i = 0; i < ids.size(); i++) {
            @SuppressWarnings("unchecked")
            Map<String, String> all = (Map<String, String>) answers.get(from + i);
            result.put(ids.get(i), read(all, now));
        }
        return result;
    }

    static String write(Here here, long now) {
        int watching = Math.min(here.watching(), MOST);
        return watching + ":" + Math.max(0, Math.min(here.typing(), watching)) + ":" + (now + TRUST.toMillis());
    }

    /** 各台报的加起来，太久没消息的那份不算。 */
    static Now read(Map<String, String> all, long now) {
        int watching = 0, typing = 0;
        for (Map.Entry<String, String> entry : all.entrySet()) {
            String[] parts = entry.getValue().split(":");
            if (!entry.getKey().startsWith(SITE) || parts.length != 3 || Long.parseLong(parts[2]) <= now)
                continue;
            watching += Integer.parseInt(parts[0]);
            typing += Integer.parseInt(parts[1]);
        }
        return new Now(watching, typing, number(all.get(REPLY)), number(all.get(FOUND)));
    }

    private static Long number(String text) {
        return text == null ? null : Long.valueOf(text);
    }

    public void replied(Comment comment) {
        note(comment.getPostId(), REPLY, String.valueOf(comment.getId()));
    }

    public void found(Long postId) {
        note(postId, FOUND, String.valueOf(System.currentTimeMillis()));
    }

    /** 只是让正在看的人早点知道，出错不要紧。 */
    private void note(Long postId, String field, String value) {
        try {
            redis.execute(NOTE, List.of(KEY + postId), field, value);
        } catch (RuntimeException e) {
            log.warn("Could not tell the readers of post {}: {}", postId, e.getMessage());
        }
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
