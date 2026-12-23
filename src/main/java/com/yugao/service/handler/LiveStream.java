package com.yugao.service.handler;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.LongPredicate;

/**
 * 往连着的人那里推消息（SSE）的共同部分。
 * 经过 Redis 广播，所以后端开几台都收得到。推送失败不影响正在做的事。
 */
@Slf4j
public abstract class LiveStream implements MessageListener {

    private record Listener(long who, long since) {
    }

    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final String topic;
    /** 一共能连多少条，防止有人把连接占满 */
    private final int max;
    /** 一条连接最多留多久，0 是不限 */
    private final long maxAgeMs;

    private final Map<SseEmitter, Listener> listeners = new ConcurrentHashMap<>();
    /** 往外写可能会卡住，不能占着 Redis 和定时任务的线程 */
    private final ExecutorService sender;

    protected LiveStream(StringRedisTemplate redis, RedisMessageListenerContainer container, String topic, int max, long maxAgeMs) {
        this.redis = redis;
        this.container = container;
        this.topic = topic;
        this.max = max;
        this.maxAgeMs = maxAgeMs;
        this.sender = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, topic);
            thread.setDaemon(true);
            return thread;
        });
    }

    /** 收到一条广播。text 是 broadcast 时送出去的。 */
    protected abstract void received(String text);

    @EventListener(ApplicationReadyEvent.class)
    public void listen() {
        container.addMessageListener(this, new ChannelTopic(topic));
    }

    /** who 是谁在听，公开的填 0。每个人最多 each 条，再多就断开最早的；一共的连接数到上限时返回 null。 */
    protected SseEmitter join(long who, int each) {
        List<SseEmitter> mine = listeners.entrySet().stream().filter(entry -> entry.getValue().who() == who)
                .sorted(Comparator.comparingLong(entry -> entry.getValue().since())).map(Map.Entry::getKey).toList();
        mine.stream().limit(Math.max(0, mine.size() - each + 1)).forEach(this::leave);
        if (listeners.size() >= max) return null;
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> listeners.remove(emitter));
        emitter.onError(error -> listeners.remove(emitter));
        listeners.put(emitter, new Listener(who, System.currentTimeMillis()));
        // 先送一点东西出去，对方才知道已经连上
        sender.execute(() -> send(emitter, SseEmitter.event().comment("ok")));
        return emitter;
    }

    protected void broadcast(String text) {
        try {
            redis.convertAndSend(topic, text);
        } catch (Exception e) {
            log.warn("{} 推送失败：{}", topic, e.getMessage());
        }
    }

    protected void deliver(LongPredicate who, String event, String data) {
        sender.execute(() -> listeners.forEach((emitter, listener) -> {
            if (who.test(listener.who()))
                send(emitter, SseEmitter.event().name(event).data(data));
        }));
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        received(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    /** 隔一会儿送一个空消息：对方知道连接还在，断掉的连接也能清掉。 */
    @Scheduled(fixedRate = 20_000)
    public void beat() {
        long oldest = maxAgeMs == 0 ? 0 : System.currentTimeMillis() - maxAgeMs;
        sender.execute(() -> listeners.forEach((emitter, listener) -> {
            if (listener.since() < oldest) leave(emitter);
            else send(emitter, SseEmitter.event().comment(""));
        }));
    }

    private void leave(SseEmitter emitter) {
        listeners.remove(emitter);
        emitter.complete();
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (Exception e) {
            // 对方已经断开
            listeners.remove(emitter);
        }
    }

    @PreDestroy
    public void close() {
        listeners.keySet().forEach(SseEmitter::complete);
        sender.shutdownNow();
    }
}
