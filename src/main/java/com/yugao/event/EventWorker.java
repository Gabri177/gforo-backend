package com.yugao.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.event.Event;
import com.yugao.util.concurrent.Lanes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 办 {@link EventProducer} 交来的事，怎么办由各个 {@link EventSubscriber} 说。
 * 没办成的隔一会儿再试，一共试 4 次，还不行就放到一边，不挡着后面的。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EventWorker implements SmartLifecycle {

    /** 每个话题手上最多同时有多少件，多了就先不领。一个话题卡住，不影响别的 */
    private static final int EACH_TOPIC = 64;
    /** Redis 坏了时就地办，手上最多压这么多 */
    private static final int MAX_HERE = 2_000;
    private static final String LATER = "later";

    private final EventQueue queue;
    private final RedisConnectionFactory redis;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<EventSubscriber> subscribers; // 办事的人也会交新的事，互相依赖，用到时再取

    List<Duration> pauses = List.of(Duration.ofSeconds(1), Duration.ofSeconds(5), Duration.ofSeconds(15));

    private final Map<String, EventSubscriber.Handler> handlers = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> busy = new ConcurrentHashMap<>();
    private final Lanes lanes = new Lanes("event");
    /** 手上正在办的，重新领的时候不会领两遍 */
    private final Set<String> running = ConcurrentHashMap.newKeySet();
    /** 办好了，但是没能划掉的。再领到时只划掉，不再办 */
    private final Set<String> finished = ConcurrentHashMap.newKeySet();
    private final AtomicInteger here = new AtomicInteger();
    private volatile boolean on;
    private volatile Thread reader;

    @Override
    public void start() {
        subscribers.forEach(subscriber -> subscriber.topics().forEach((topic, handler) -> {
            if (handlers.putIfAbsent(topic, handler) != null)
                throw new IllegalStateException("Two subscribers for the topic " + topic);
            busy.put(topic, new AtomicInteger());
        }));
        on = true;
        reader = Thread.ofVirtual().name("event-reader").start(this::read);
    }

    private void read() {
        while (on) {
            try (RedisConnection connection = redis.getConnection()) {
                boolean mine = false;
                while (on) {
                    if (!queue.hold()) {
                        mine = false;
                        Thread.sleep(EventQueue.LEASE.dividedBy(5));
                        continue;
                    }
                    if (!mine) {
                        takeOver(connection);
                        mine = true;
                    }
                    List<String> free = busy.entrySet().stream().filter(topic -> topic.getValue().get() < EACH_TOPIC).map(Map.Entry::getKey).toList();
                    if (free.isEmpty()) Thread.sleep(50);
                    else queue.next(connection, free, EACH_TOPIC / 2).forEach(this::take);
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                if (!on) return;
                // 连不上 Redis。等它回来，把没办完的重新领一遍
                log.warn("后台的事暂时领不到：{}", e.getMessage());
                if (!sleep(Duration.ofSeconds(1))) return;
            }
        }
    }

    private void takeOver(RedisConnection connection) {
        for (String topic : handlers.keySet()) {
            queue.prepare(topic);
            String after = "0";
            List<EventQueue.Entry> found;
            while (!(found = queue.unfinished(connection, topic, after, 100)).isEmpty()) {
                found.forEach(this::take);
                after = found.get(found.size() - 1).id();
            }
        }
    }

    private void take(EventQueue.Entry entry) {
        String id = entry.topic() + "/" + entry.id();
        if (!running.add(id)) return;
        AtomicInteger count = busy.get(entry.topic());
        count.incrementAndGet();
        lanes.run(entry.topic() + "/" + entry.key(), () -> {
            try {
                if (on) work(entry, id);
            } finally {
                running.remove(id);
                count.decrementAndGet();
            }
        });
    }

    private void work(EventQueue.Entry entry, String id) {
        String failed = null;
        if (entry.body() != null && !finished.contains(id)) {
            Event<?> event;
            try {
                event = objectMapper.readValue(entry.body(), Event.class);
            } catch (Exception e) {
                log.error("{} {} 看不懂，放到一边", entry.topic(), entry.id());
                settle(id, () -> queue.bury(entry, "unreadable"));
                return;
            }
            failed = attempt(entry.topic(), event);
            if (LATER.equals(failed)) return;
        }
        String why = failed;
        settle(id, () -> {
            if (why == null) queue.done(entry);
            else queue.bury(entry, why);
        });
    }

    private void settle(String id, Runnable cross) {
        try {
            cross.run();
            finished.remove(id);
        } catch (Exception e) {
            finished.add(id);
            log.warn("{} 办好了，但没能划掉：{}", id, e.getMessage());
        }
    }

    /** 返回 null 是办好了；LATER 是正在关机，留在队里，下次启动接着办；不然是最后一次为什么没办成。 */
    private String attempt(String topic, Event<?> event) {
        for (int tries = 1; ; tries++) {
            try {
                handlers.get(topic).handle(event);
                return null;
            } catch (Exception e) {
                if (tries > pauses.size()) {
                    log.error("{} {} 试了 {} 次都没办成，放到一边", topic, event.getEventId(), tries, e);
                    return e.toString();
                }
                Duration pause = pauses.get(tries - 1);
                log.warn("{} {} 第 {} 次没办成，{} 秒后再试：{}", topic, event.getEventId(), tries, pause.toSeconds(), e.toString());
                if (!sleep(pause)) return LATER;
            }
        }
    }

    /** 排不上队时就在这台机器上办。 */
    void here(String topic, String key, Event<?> event) {
        if (!handlers.containsKey(topic)) return;
        if (here.incrementAndGet() > MAX_HERE) {
            here.decrementAndGet();
            log.error("{} {} 丢掉了：Redis 用不了，手上也压得太多了", topic, event.getEventId());
            return;
        }
        // 和队里来的走一样的路：写成文字再读回来，办事的人看到的才一样
        lanes.run(topic + "/" + key, () -> {
            try {
                attempt(topic, objectMapper.convertValue(event, Event.class));
            } finally {
                here.decrementAndGet();
            }
        });
    }

    /** 睡一会儿，醒来还该接着干就返回 true。 */
    private boolean sleep(Duration time) {
        try {
            for (long left = time.toMillis(); left > 0 && on; left -= 100) Thread.sleep(Math.min(left, 100));
        } catch (InterruptedException e) {
            return false;
        }
        return on;
    }

    /** 不再领新的，手上的办完再走。 */
    @Override
    public void stop() {
        on = false;
        try {
            reader.join(EventQueue.WAIT.plusSeconds(1));
            if (!lanes.await(Duration.ofSeconds(5))) log.warn("还有没办完的事，下次启动接着办");
            queue.letGo();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            log.warn("后台的事没能好好收尾：{}", e.getMessage());
        }
    }

    @Override
    public boolean isRunning() {
        return on;
    }

    /** 数字越大越早停：在不再接待访客之后，断开 Redis 之前 */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 4096;
    }
}
