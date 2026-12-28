package com.yugao.netty.open;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.constants.RedisKeyConstants;
import com.yugao.security.TokenUser;
import com.yugao.service.business.open.OpenEvents;
import com.yugao.service.business.token.AccessTokens;
import com.yugao.service.limiter.Limits;
import com.yugao.vo.open.Open;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFutureListener;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.PingWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

/**
 * 开放接口的实时连接（/open/v1/stream）。有动静时叫醒对应的连接，它自己去数据库里取还没送的。
 * 对方收得慢就先不取，不会越积越多；一直不收的断开，它带着最后收到的编号再来就能接上。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenStreams implements MessageListener {

    /** 关闭的原因，4 开头的留给自己定 */
    static final int BAD_TOKEN = 4401, TOO_MANY = 4429, TOO_SLOW = 1013, BAD_REQUEST = 4400;
    private static final int EACH = 3, MAX = 2000;
    /** 存的时间只精确到秒，可能多算将近一秒，所以比 SETTLE_MS 再多等一点 */
    private static final long LATER_MS = OpenEvents.SETTLE_MS + 1100;
    /** 这么久没把东西收完，就当对方不在了 */
    private static final long STUCK_MS = 60_000;
    private static final long LOOK_MS = 400;
    /** 只连着听、不调别的接口的，也要让主人看到这个令牌有人在用。隔这么久记一次 */
    private static final long USED_EVERY_MS = 5 * 60_000;
    /** 正在排队等着认的最多这么多，再多就直接请对方晚点来，不然排得没有尽头 */
    private static final int MOST_WAITING = 200;

    private final OpenEvents events;
    private final AccessTokens tokens;
    private final Limits limits;
    private final ObjectMapper json;
    private final RedisMessageListenerContainer redis;

    private final Map<Channel, OpenStream> open = new ConcurrentHashMap<>();
    /** 查数据库不能占着 Netty 的线程。人再多，也只有这么几个线程在查 */
    private final ScheduledExecutorService workers = Executors.newScheduledThreadPool(4, task -> {
        Thread thread = new Thread(task, "open-stream");
        thread.setDaemon(true);
        return thread;
    });
    private volatile String newest = "";
    private final AtomicInteger waiting = new AtomicInteger();

    /** 给对方的一条消息。id 是 null 的是连接本身的事，不用记。 */
    record Said(@JsonInclude(JsonInclude.Include.NON_NULL) String id, String type, Object data) {
    }

    /** 连上了。skipped 是离开太久、前面有一段没有补的种类，要自己从普通的列表里看。 */
    record Ready(String user, String token, List<String> skipped) {
    }

    @EventListener(ApplicationReadyEvent.class)
    public void listen() {
        redis.addMessageListener(this, List.of(new ChannelTopic(RedisKeyConstants.NOTICE_STREAM), new ChannelTopic(RedisKeyConstants.TOKEN_STREAM)));
    }

    /** 对方给了令牌。在别的线程里查，查好了才算连上。address 是对方的网络地址，给主人看的。 */
    void join(Channel channel, String token, String since, String address) {
        if (waiting.get() >= MOST_WAITING) {
            close(channel, TOO_SLOW, "server_busy");
            return;
        }
        waiting.incrementAndGet();
        work(() -> {
            waiting.decrementAndGet();
            // 排队的时候已经走了的，不用再查
            if (!channel.isActive())
                return;
            try {
                welcome(channel, token, since, address);
            } catch (RuntimeException e) {
                log.warn("实时连接没连成", e);
                close(channel, TOO_SLOW, "server_busy");
            }
        });
    }

    private void welcome(Channel channel, String token, String since, String address) {
        TokenUser user = tokens.authenticate(token);
        if (user == null) {
            close(channel, BAD_TOKEN, "invalid_token");
            return;
        }
        if (!mayConnect(user)) {
            close(channel, TOO_MANY, "rate_limited");
            return;
        }
        OpenEvents.Progress progress = events.start(since);
        if (progress == null) {
            close(channel, BAD_REQUEST, "invalid_since");
            return;
        }
        // 同一个令牌连得太多，断开最早的，不然程序重启几次就连不上了
        List<OpenStream> mine = open.values().stream().filter(stream -> stream.user.getTokenId().equals(user.getTokenId()))
                .sorted(Comparator.comparingLong(stream -> stream.since)).toList();
        mine.stream().limit(Math.max(0, mine.size() - EACH + 1)).forEach(old -> close(old.channel, TOO_MANY, "too_many_connections"));
        if (open.size() >= MAX) {
            close(channel, TOO_SLOW, "server_busy");
            return;
        }
        OpenStream stream = new OpenStream(channel, user, progress, address);
        open.put(channel, stream);
        channel.closeFuture().addListener(done -> open.remove(channel));
        tokens.used(user, address);
        say(channel, new Said(progress.place(), "ready", new Ready(user.getUsername(), user.getTokenName(), progress.skipped(user))));
        wake(stream);
    }

    /** 现在连着的 */
    Collection<OpenStream> open() {
        return open.values();
    }

    private boolean mayConnect(TokenUser user) {
        try {
            return limits.openStream(user.getTokenId());
        } catch (DataAccessException e) {
            // Redis 断了的时候不拦，和别的接口一样
            log.warn("Rate limits are unavailable: {}", e.getMessage());
            return true;
        }
    }

    private void work(Runnable task) {
        try {
            workers.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    log.warn("实时连接出错", e);
                }
            });
        } catch (RejectedExecutionException e) {
            // 正在关服务器
        }
    }

    private boolean say(Channel channel, Said what) {
        try {
            channel.writeAndFlush(new TextWebSocketFrame(json.writeValueAsString(what)));
            return true;
        } catch (JsonProcessingException e) {
            log.error("事件写不出来", e);
            return false;
        }
    }

    static void close(Channel channel, int code, String reason) {
        channel.writeAndFlush(new CloseWebSocketFrame(code, reason)).addListener(ChannelFutureListener.CLOSE);
    }

    /** 可能有新东西了。正在取的话，取完会再看一遍，不会同时取两次。 */
    void wake(OpenStream stream) {
        if (stream.wanted.getAndIncrement() == 0)
            work(() -> pull(stream));
    }

    private void pull(OpenStream stream) {
        int seen = stream.wanted.get();
        boolean more = false;
        try {
            if (stream.channel.isActive() && stream.channel.isWritable())
                more = send(stream);
        } catch (RuntimeException e) {
            // 比如数据库刚好断了一下，下次再取
            log.warn("实时连接没取到东西", e);
        } finally {
            if (more || !stream.wanted.compareAndSet(seen, 0))
                work(() -> pull(stream));
        }
    }

    /** @return 是不是还没取完 */
    private boolean send(OpenStream stream) {
        // 每次都重新认一遍：令牌刚作废的，后面的一条也不能再给
        TokenUser user = tokens.recheck(stream.user.getTokenId());
        if (user == null) {
            close(stream.channel, BAD_TOKEN, "token_revoked");
            return false;
        }
        stream.user = user;
        int[] sent = {0};
        OpenEvents.as(user, () -> {
            for (Open.Event event : events.next(user, stream.progress, stream.looking)) {
                say(stream.channel, new Said(event.id(), event.type(), event.data()));
                sent[0]++;
            }
        });
        return sent[0] > 0 && stream.channel.isWritable();
    }

    /** 对方说正开着什么。隔一小会儿才查，换得再快也不会一直去问数据库；回答里只有真的会送的。 */
    void look(Channel channel, OpenEvents.Looking wanted) {
        OpenStream stream = open.get(channel);
        if (stream == null || stream.wish.getAndSet(wanted) != null)
            return;
        try {
            workers.schedule(() -> {
                try {
                    stream.looking = events.allowed(stream.user, stream.wish.getAndSet(null));
                    say(channel, new Said(null, "looking", stream.looking));
                    wake(stream);
                } catch (RuntimeException e) {
                    log.warn("没查到对方在看什么", e);
                }
            }, LOOK_MS, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            // 正在关服务器
        }
    }

    /** 对方又收得下了 */
    void writable(Channel channel) {
        OpenStream stream = open.get(channel);
        if (stream != null && channel.isWritable()) {
            stream.stuckSince = 0;
            wake(stream);
        }
    }

    private void wakeAll(Predicate<OpenStream> which) {
        open.values().stream().filter(which).forEach(this::wake);
    }

    /** Redis 里传来的：谁有新通知或新私信，哪个令牌作废了。 */
    @Override
    public void onMessage(Message message, byte[] pattern) {
        String topic = new String(message.getChannel(), StandardCharsets.UTF_8), text = new String(message.getBody(), StandardCharsets.UTF_8);
        if (topic.equals(RedisKeyConstants.TOKEN_STREAM)) {
            long id = Long.parseLong(text.substring(1));
            open.values().stream().filter(stream -> (text.charAt(0) == 't' ? stream.user.getTokenId() : stream.user.getId()) == id)
                    .forEach(stream -> close(stream.channel, BAD_TOKEN, "token_revoked"));
            return;
        }
        long user = Long.parseLong(text);
        Predicate<OpenStream> whose = stream -> user == 0 || stream.user.getId() == user;
        wakeAll(whose);
        // 通知要等一下才取得到，见 OpenEvents.SETTLE_MS
        if (open.values().stream().anyMatch(whose))
            workers.schedule(() -> wakeAll(whose), LATER_MS, TimeUnit.MILLISECONDS);
    }

    /** 新帖和新回复不会一个一个来说。隔几秒看一眼全站有没有新的，没有就什么都不做；也补上 Redis 漏掉的。 */
    @Scheduled(fixedDelay = 3000)
    public void look() {
        if (open.isEmpty())
            return;
        String now = events.newest();
        if (!now.equals(newest)) {
            newest = now;
            workers.schedule(() -> wakeAll(stream -> true), LATER_MS, TimeUnit.MILLISECONDS);
        }
    }

    /** 知道连接还在不在，顺便看令牌还算不算数、对方是不是一直没收。 */
    @Scheduled(fixedRate = 25_000)
    public void beat() {
        long now = System.currentTimeMillis();
        for (OpenStream stream : open.values()) {
            if (now - stream.usedAt >= USED_EVERY_MS) {
                stream.usedAt = now;
                work(() -> tokens.used(stream.user, stream.address));
            }
            if (stream.channel.isWritable()) {
                stream.channel.writeAndFlush(new PingWebSocketFrame());
                wake(stream);
            } else if (stream.stuckSince == 0) {
                stream.stuckSince = now;
            } else if (now - stream.stuckSince > STUCK_MS) {
                stream.channel.close();
            }
        }
    }

    @PreDestroy
    void stop() {
        open.keySet().forEach(channel -> close(channel, 1001, "restarting"));
        workers.shutdown();
    }
}
