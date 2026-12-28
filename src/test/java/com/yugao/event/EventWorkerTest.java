package com.yugao.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.yugao.domain.event.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** 后台办事：办好才划掉、没办成再试、实在不行放一边、同一个人的按顺序、Redis 坏了就地办。 */
class EventWorkerTest {

    private final ObjectMapper json = new ObjectMapper();
    private final EventQueue queue = mock(EventQueue.class);
    /** 假的队：排着的，和领了还没划掉的 */
    private final LinkedBlockingQueue<EventQueue.Entry> waiting = new LinkedBlockingQueue<>();
    private final Map<String, EventQueue.Entry> pending = new ConcurrentHashMap<>();
    private final Set<String> done = ConcurrentHashMap.newKeySet();
    private final Map<String, String> buried = new ConcurrentHashMap<>();
    private final AtomicInteger ids = new AtomicInteger();
    private final ConcurrentLinkedQueue<String> handled = new ConcurrentLinkedQueue<>();
    private volatile Consumer<Event<?>> work = event -> {};
    private volatile boolean mine = true;
    private EventWorker worker;
    private EventProducer producer;

    @BeforeEach
    void setUp() throws Exception {
        when(queue.hold()).thenAnswer(call -> mine);
        when(queue.next(any(), any(), anyInt())).thenAnswer(call -> {
            List<EventQueue.Entry> found = new ArrayList<>();
            EventQueue.Entry first = waiting.poll(50, TimeUnit.MILLISECONDS);
            if (first != null) found.add(first);
            waiting.drainTo(found, 30);
            found.forEach(entry -> pending.put(entry.id(), entry));
            return found;
        });
        when(queue.unfinished(any(), any(), any(), anyInt())).thenAnswer(call -> "0".equals(call.getArgument(2)) ? List.copyOf(pending.values()) : List.of());
        doAnswer(call -> {
            EventQueue.Entry entry = call.getArgument(0);
            pending.remove(entry.id());
            done.add(entry.id());
            return null;
        }).when(queue).done(any());
        doAnswer(call -> {
            EventQueue.Entry entry = call.getArgument(0);
            pending.remove(entry.id());
            buried.put(entry.id(), call.getArgument(1));
            return null;
        }).when(queue).bury(any(), any());
        doAnswer(call -> {
            waiting.add(new EventQueue.Entry(call.getArgument(0), String.valueOf(ids.incrementAndGet()), call.getArgument(1), call.getArgument(2)));
            return null;
        }).when(queue).add(any(), any(), any());
        worker = worker();
        producer = new EventProducer(queue, worker, json);
    }

    private EventWorker worker() {
        RedisConnectionFactory redis = mock(RedisConnectionFactory.class);
        when(redis.getConnection()).thenAnswer(call -> mock(RedisConnection.class));
        EventSubscriber subscriber = () -> Map.of("mail", event -> {
            work.accept(event);
            handled.add(String.valueOf(event.getPayload()));
        });
        @SuppressWarnings("unchecked") ObjectProvider<EventSubscriber> subscribers = mock(ObjectProvider.class);
        doAnswer(call -> {
            call.<Consumer<EventSubscriber>>getArgument(0).accept(subscriber);
            return null;
        }).when(subscribers).forEach(any());
        EventWorker made = new EventWorker(queue, redis, json, subscribers);
        made.pauses = List.of(Duration.ofMillis(20), Duration.ofMillis(20), Duration.ofMillis(20));
        return made;
    }

    @AfterEach
    void tearDown() {
        worker.stop();
    }

    private void send(String key, String text) {
        Event<String> event = new Event<>();
        event.setPayload(text);
        producer.send("mail", key, event);
    }

    private static void until(BooleanSupplier ready) throws InterruptedException {
        for (int i = 0; i < 300 && !ready.getAsBoolean(); i++) Thread.sleep(10);
        assertTrue(ready.getAsBoolean(), "等了 3 秒还没有");
    }

    @Test
    void crossesOffOnlyAfterItIsDone() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        work = event -> await(go);
        worker.start();
        send("1", "a");
        until(() -> pending.size() == 1);
        Thread.sleep(50);
        assertTrue(done.isEmpty());
        go.countDown();
        until(() -> done.size() == 1);
        assertEquals(List.of("a"), List.copyOf(handled));
    }

    @Test
    void triesAgainAfterAFailure() throws Exception {
        AtomicInteger tries = new AtomicInteger();
        work = event -> {
            if (tries.incrementAndGet() < 3) throw new IllegalStateException("信箱没反应");
        };
        worker.start();
        send("1", "a");
        until(() -> done.size() == 1);
        assertEquals(3, tries.get());
        assertTrue(buried.isEmpty());
    }

    @Test
    void putsAsideWhatNeverWorksAndGoesOn() throws Exception {
        AtomicInteger tries = new AtomicInteger();
        work = event -> {
            if ("bad".equals(event.getPayload())) {
                tries.incrementAndGet();
                throw new IllegalStateException("怎么都不行");
            }
        };
        worker.start();
        send("1", "bad");
        send("1", "good");
        until(() -> done.size() == 1);
        assertEquals(4, tries.get());
        assertTrue(buried.get("1").contains("怎么都不行"));
        assertEquals(List.of("good"), List.copyOf(handled));
    }

    @Test
    void putsAsideWhatItCannotRead() throws Exception {
        worker.start();
        waiting.add(new EventQueue.Entry("mail", "77", "", "{不是 json"));
        until(() -> buried.containsKey("77"));
        assertTrue(handled.isEmpty());
    }

    @Test
    void keepsTheOrderOfOnePersonWhileOthersGoAhead() throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        work = event -> {
            if ("A0".equals(event.getPayload())) await(go);
        };
        worker.start();
        for (int i = 0; i < 20; i++) send("A", "A" + i);
        send("B", "B");
        until(() -> handled.contains("B"));
        assertEquals(1, handled.size());
        go.countDown();
        until(() -> handled.size() == 21);
        assertEquals(IntStream.range(0, 20).mapToObj(i -> "A" + i).toList(), handled.stream().filter(text -> text.startsWith("A")).toList());
    }

    @Test
    void worksRightHereWhenRedisIsDown() throws Exception {
        doThrow(new IllegalStateException("Redis 没了")).when(queue).add(any(), any(), any());
        when(queue.hold()).thenThrow(new IllegalStateException("Redis 没了"));
        worker.start();
        long start = System.nanoTime();
        for (int i = 0; i < 5; i++) send("A", "A" + i);
        assertTrue(System.nanoTime() - start < 1_000_000_000L);
        until(() -> handled.size() == 5);
        assertEquals(List.of("A0", "A1", "A2", "A3", "A4"), List.copyOf(handled));
    }

    @Test
    void doesNotRepeatWhenItCouldOnlyNotBeCrossedOff() throws Exception {
        AtomicInteger refusals = new AtomicInteger(1);
        doAnswer(call -> {
            if (refusals.getAndDecrement() > 0) throw new IllegalStateException("没划掉");
            EventQueue.Entry entry = call.getArgument(0);
            pending.remove(entry.id());
            done.add(entry.id());
            return null;
        }).when(queue).done(any());
        worker.start();
        send("1", "a");
        until(() -> handled.size() == 1 && pending.size() == 1);
        // 换别人管了一会儿，又轮到自己，会把没划掉的重新领一遍
        mine = false;
        Thread.sleep(100);
        mine = true;
        for (int i = 0; i < 400 && done.isEmpty(); i++) Thread.sleep(10);
        assertEquals(1, done.size());
        assertEquals(1, handled.size());
    }

    @Test
    void picksUpWhatTheLastOneLeft() throws Exception {
        Event<String> event = new Event<>();
        event.setEventId("x");
        event.setPayload("left");
        pending.put("5", new EventQueue.Entry("mail", "5", "1", json.writeValueAsString(event)));
        worker.start();
        until(() -> done.contains("5"));
        assertEquals(List.of("left"), List.copyOf(handled));
    }

    @Test
    void leavesUnfinishedWorkInTheQueueWhenStopping() throws Exception {
        worker.pauses = List.of(Duration.ofSeconds(30));
        work = event -> {
            throw new IllegalStateException("还不行");
        };
        worker.start();
        send("1", "a");
        until(() -> pending.size() == 1);
        Thread.sleep(50);
        long start = System.nanoTime();
        worker.stop();
        assertTrue(System.nanoTime() - start < 2_000_000_000L);
        assertEquals(1, pending.size());
        assertTrue(done.isEmpty() && buried.isEmpty());
        verify(queue).letGo();
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
