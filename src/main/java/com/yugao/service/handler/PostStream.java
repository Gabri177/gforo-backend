package com.yugao.service.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.converter.UserConverter;
import com.yugao.domain.post.DiscussPost;
import com.yugao.vo.post.NewPostVO;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 有新帖或帖子被删时，马上推给连着的人（SSE）。
 * 经过 Redis 广播，所以后端开几台都收得到。推送失败不影响发帖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PostStream implements MessageListener {

    public static final String CREATED = "created";
    public static final String DELETED = "deleted";
    /** 正常只有网站的服务器来连，每台一条。上限是防止有人把连接占满 */
    private static final int MAX_LISTENERS = 500;

    private final StringRedisTemplate redis;
    private final RedisMessageListenerContainer container;
    private final ObjectMapper objectMapper;
    private final UserHandler userHandler;

    private final Set<SseEmitter> listeners = ConcurrentHashMap.newKeySet();
    /** 往外写可能会卡住，不能占着 Redis 和定时任务的线程 */
    private final ExecutorService sender = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "post-stream");
        thread.setDaemon(true);
        return thread;
    });

    @EventListener(ApplicationReadyEvent.class)
    public void listen() {
        container.addMessageListener(this, new ChannelTopic(RedisKeyConstants.POST_STREAM));
    }

    /** 连接数到上限时返回 null。 */
    public SseEmitter join() {
        if (listeners.size() >= MAX_LISTENERS) return null;
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> listeners.remove(emitter));
        emitter.onError(error -> listeners.remove(emitter));
        listeners.add(emitter);
        // 先送一点东西出去，对方才知道已经连上
        sender.execute(() -> send(emitter, SseEmitter.event().comment("ok")));
        return emitter;
    }

    public void created(DiscussPost post) {
        broadcast(CREATED, () -> new NewPostVO(post.getId(), post.getBoardId(),
                UserConverter.toSimpleVO(userHandler.getUser(post.getUserId()))));
    }

    public void deleted(Long postId) {
        broadcast(DELETED, () -> new NewPostVO(postId, null, null));
    }

    private interface Payload {
        NewPostVO get();
    }

    private void broadcast(String event, Payload payload) {
        try {
            redis.convertAndSend(RedisKeyConstants.POST_STREAM, event + "\n" + objectMapper.writeValueAsString(payload.get()));
        } catch (Exception e) {
            log.warn("新帖推送失败：{}", e.getMessage());
        }
    }

    @Override
    public void onMessage(Message message, byte[] pattern) {
        String[] parts = new String(message.getBody(), StandardCharsets.UTF_8).split("\n", 2);
        if (parts.length < 2) return;
        sender.execute(() -> listeners.forEach(emitter -> send(emitter, SseEmitter.event().name(parts[0]).data(parts[1]))));
    }

    /** 隔一会儿送一个空消息：对方知道连接还在，断掉的连接也能清掉。 */
    @Scheduled(fixedRate = 20_000)
    public void beat() {
        sender.execute(() -> listeners.forEach(emitter -> send(emitter, SseEmitter.event().comment(""))));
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
        listeners.forEach(SseEmitter::complete);
        sender.shutdownNow();
    }
}
