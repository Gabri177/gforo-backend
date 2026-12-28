package com.yugao.service.handler;

import org.springframework.context.event.ContextClosedEvent;
import com.yugao.util.concurrent.Lanes;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongPredicate;

/**
 * 往连着的人那里推消息（SSE）的共同部分。
 * 经过 Redis 广播，所以后端开几台都收得到。推送失败不影响正在做的事。
 */
@Slf4j
public abstract class LiveStream implements MessageListener {

    /** who 是要不要送给对方时看的，from 是算“同一家连了几条”用的 */
    private record Listener(long who, String from, long since) {
    }

    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final String topic;
    /** 一共能连多少条，防止有人把连接占满 */
    private final int max;
    /** 一条连接最多留多久，0 是不限 */
    private final long maxAgeMs;

    private final Map<SseEmitter, Listener> listeners = new ConcurrentHashMap<>();
    /** 每条连接自己一条道：往外写可能会卡住，不能占着别的线程，也不能让一个网慢的人拖住所有人 */
    private final Lanes lanes;
    /** 一条连接最多排着这么多条没送出去的，再多就断开，让它重新连 */
    private static final int MAX_WAITING = 200;
    /** 谁都能连的，同一家最多这么多条 */
    static final int PUBLIC_EACH = 10;
    /** 不认识的人再多，也给登录了的和自己的网站服务器留出这么多位置 */
    static final int RESERVED = 100;

    protected LiveStream(StringRedisTemplate redis, RedisMessageListenerContainer container, String topic, int max, long maxAgeMs) {
        this.redis = redis;
        this.container = container;
        this.topic = topic;
        this.max = max;
        this.maxAgeMs = maxAgeMs;
        this.lanes = new Lanes(topic);
    }

    /** 收到一条广播。text 是 broadcast 时送出去的。 */
    protected abstract void received(String text);

    @EventListener(ApplicationReadyEvent.class)
    public void listen() {
        container.addMessageListener(this, new ChannelTopic(topic));
    }

    /** who 是谁在听，公开的填 0。每个人最多 each 条，再多就断开最早的；一共的连接数到上限时返回 null。 */
    protected SseEmitter join(long who, int each) {
        return join(who, "u" + who, each, max);
    }

    /**
     * 谁都能连的。同一家最多 PUBLIC_EACH 条，再多就断开它自己最早的，不会占掉别人的位置。
     *
     * @param user    登录了的是谁，没登录是 null
     * @param address 从哪里来的
     * @param ours    是不是自己的网站服务器，全站的人都靠它那一条
     */
    protected SseEmitter joinPublic(Long user, String address, boolean ours) {
        boolean known = user != null || ours;
        return join(0, user != null ? "u" + user : "a" + address, PUBLIC_EACH, known ? max : max - RESERVED);
    }

    /** most 是现在已经有这么多条的话，就不让对方进来了。一个一个来，同时来很多条时才数得准。 */
    private synchronized SseEmitter join(long who, String from, int each, int most) {
        List<SseEmitter> mine = listeners.entrySet().stream().filter(entry -> entry.getValue().from().equals(from))
                .sorted(Comparator.comparingLong(entry -> entry.getValue().since())).map(Map.Entry::getKey).toList();
        mine.stream().limit(Math.max(0, mine.size() - each + 1)).forEach(this::leave);
        if (listeners.size() >= most) return null;
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> listeners.remove(emitter));
        emitter.onError(error -> listeners.remove(emitter));
        // 先送一点东西出去，对方才知道已经连上。要在别人看得到这条连接之前放好：这时还没真的往外写，
        // 等请求自己的线程来写。交给别的线程的话，请求还没收完尾，两边会同时动这次回应的头，连接就坏了
        try {
            emitter.send(SseEmitter.event().comment("ok"));
        } catch (IOException e) {
            return null;
        }
        listeners.put(emitter, new Listener(who, from, System.currentTimeMillis()));
        return emitter;
    }

    /** 现在连着几条 */
    int size() {
        return listeners.size();
    }

    protected void broadcast(String text) {
        try {
            redis.convertAndSend(topic, text);
        } catch (Exception e) {
            log.warn("{} 推送失败：{}", topic, e.getMessage());
        }
    }

    protected void deliver(LongPredicate who, String event, String data) {
        listeners.forEach((emitter, listener) -> {
            if (who.test(listener.who()))
                send(emitter, SseEmitter.event().name(event).data(data));
        });
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        received(new String(message.getBody(), StandardCharsets.UTF_8));
    }

    /** 隔一会儿送一个空消息：对方知道连接还在，断掉的连接也能清掉。 */
    @Scheduled(fixedRate = 20_000)
    public void beat() {
        long oldest = maxAgeMs == 0 ? 0 : System.currentTimeMillis() - maxAgeMs;
        listeners.forEach((emitter, listener) -> {
            if (listener.since() < oldest) leave(emitter);
            else send(emitter, SseEmitter.event().comment(""));
        });
    }

    private void leave(SseEmitter emitter) {
        if (listeners.remove(emitter) != null)
            // 正卡在往外写时，收尾也会跟着等
            Thread.startVirtualThread(emitter::complete);
    }

    private void send(SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        boolean accepted = lanes.offer(emitter, () -> {
            try {
                emitter.send(event);
            } catch (Exception e) {
                // 对方已经断开
                listeners.remove(emitter);
            }
        }, MAX_WAITING);
        if (!accepted) leave(emitter);
    }

    /** 关机时先把连接都断开，不然要一直等它们。浏览器会自己连到新的那台。 */
    @EventListener(ContextClosedEvent.class)
    public void close() {
        List.copyOf(listeners.keySet()).forEach(this::leave);
    }
}
