package com.yugao.event;

import io.lettuce.core.RedisBusyException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisStreamCommands.XAddOptions;
import org.springframework.data.redis.connection.stream.ByteRecord;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 后台要办的事排的队，放在 Redis 里（Redis Streams），后端重启也不会丢。
 * 每个话题一条队。办完一件就划掉一件，所以平时是空的。
 */
@Component
@RequiredArgsConstructor
class EventQueue {

    /** 排着的一件事。body 是空的，说明太久没人办，已经被挤掉了。 */
    record Entry(String topic, String id, String key, String body) {}

    private static final String STREAM = "events:";
    private static final String GROUP = "gforo";
    private static final String OWNER = "events-owner";
    private static final String DEAD = "events-dead";
    /** 正常不会排到这么多，防止一直没人办时把 Redis 撑满 */
    private static final long MAX_WAITING = 100_000;
    private static final long MAX_DEAD = 1_000;
    static final Duration WAIT = Duration.ofMillis(1500);
    static final Duration LEASE = Duration.ofSeconds(10);
    /** 刚刚没排上，这段时间里就不再试了，免得每个人都等一遍 */
    private static final long REST_MS = 3_000;

    private static final RedisScript<Long> HOLD = new DefaultRedisScript<>("""
            local owner = redis.call('GET', KEYS[1])
            if owner and owner ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[1], ARGV[1], 'PX', ARGV[2])
            return 1
            """, Long.class);
    private static final RedisScript<Long> LET_GO = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final RedisScript<Long> DONE = new DefaultRedisScript<>("""
            redis.call('XACK', KEYS[1], ARGV[1], ARGV[2])
            return redis.call('XDEL', KEYS[1], ARGV[2])
            """, Long.class);

    private final StringRedisTemplate redis;
    private final String me = UUID.randomUUID().toString();
    private volatile long restUntil;

    void add(String topic, String key, String body) {
        if (System.currentTimeMillis() < restUntil)
            throw new DataAccessResourceFailureException("Redis did not take the last one");
        try {
            append(STREAM + topic, Map.of("key", key, "body", body), MAX_WAITING);
        } catch (RuntimeException e) {
            restUntil = System.currentTimeMillis() + REST_MS;
            throw e;
        }
    }

    private void append(String stream, Map<String, String> fields, long max) {
        redis.opsForStream().add(StreamRecords.mapBacked(fields).withStreamKey(stream), XAddOptions.maxlen(max).approximateTrimming(true));
    }

    /** 同一时间只有一台后端在办，这样先后才不会乱。它停下来以后，别的会接着办。 */
    boolean hold() {
        return Long.valueOf(1).equals(redis.execute(HOLD, List.of(OWNER), me, String.valueOf(LEASE.toMillis())));
    }

    void letGo() {
        redis.execute(LET_GO, List.of(OWNER), me);
    }

    void prepare(String topic) {
        try {
            redis.execute((RedisConnection connection) -> connection.streamCommands().xGroupCreate(bytes(STREAM + topic), GROUP, ReadOffset.from("0"), true));
        } catch (RedisSystemException e) {
            // 早就建好了
            if (!(e.getCause() instanceof RedisBusyException)) throw e;
        }
    }

    /** 领了还没办完的。上一台突然停了，或者自己重启过，就从这里接着办。 */
    List<Entry> unfinished(RedisConnection connection, String topic, String after, int count) {
        return read(connection, StreamReadOptions.empty().count(count), Map.of(topic, ReadOffset.from(after)));
    }

    /** 领新的，没有就等一小会儿。 */
    List<Entry> next(RedisConnection connection, List<String> topics, int count) {
        Map<String, ReadOffset> offsets = new HashMap<>();
        topics.forEach(topic -> offsets.put(topic, ReadOffset.lastConsumed()));
        return read(connection, StreamReadOptions.empty().count(count).block(WAIT), offsets);
    }

    @SuppressWarnings("unchecked")
    private List<Entry> read(RedisConnection connection, StreamReadOptions options, Map<String, ReadOffset> topics) {
        StreamOffset<byte[]>[] offsets = topics.entrySet().stream()
                .map(topic -> StreamOffset.create(bytes(STREAM + topic.getKey()), topic.getValue())).toArray(StreamOffset[]::new);
        // 名字固定：谁接手，都接着办上一台领走的
        List<ByteRecord> found = connection.streamCommands().xReadGroup(Consumer.from(GROUP, "worker"), options, offsets);
        return found == null ? List.of() : found.stream().map(EventQueue::entry).toList();
    }

    private static Entry entry(ByteRecord record) {
        String key = "", body = null;
        if (record.getValue() != null) {
            for (Map.Entry<byte[], byte[]> field : record.getValue().entrySet()) {
                String value = new String(field.getValue(), StandardCharsets.UTF_8);
                if ("key".equals(new String(field.getKey(), StandardCharsets.UTF_8))) key = value;
                else body = value;
            }
        }
        return new Entry(new String(record.getRequiredStream(), StandardCharsets.UTF_8).substring(STREAM.length()), record.getId().getValue(), key, body);
    }

    void done(Entry entry) {
        redis.execute(DONE, List.of(STREAM + entry.topic()), GROUP, entry.id());
    }

    /** 试了几次都不行的放到一边，留着查原因。用 redis-cli XRANGE events-dead - + 看。 */
    void bury(Entry entry, String why) {
        append(DEAD, Map.of("topic", entry.topic(), "key", entry.key(), "body", entry.body() == null ? "" : entry.body(), "why", why), MAX_DEAD);
        done(entry);
    }

    private static byte[] bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
