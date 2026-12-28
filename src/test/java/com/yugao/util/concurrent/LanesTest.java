package com.yugao.util.concurrent;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

class LanesTest {

    private final Lanes lanes = new Lanes("test");

    @Test
    void oneLaneInOrderManyLanesAtOnce() throws Exception {
        CountDownLatch blocked = new CountDownLatch(1);
        ConcurrentLinkedQueue<Integer> slow = new ConcurrentLinkedQueue<>();
        CountDownLatch other = new CountDownLatch(1);
        lanes.run("a", () -> { try { blocked.await(); } catch (InterruptedException ignored) { } });
        IntStream.range(0, 200).forEach(i -> lanes.run("a", () -> slow.add(i)));
        lanes.run("b", other::countDown);
        other.await();
        assertTrue(slow.isEmpty());
        blocked.countDown();
        assertTrue(lanes.await(Duration.ofSeconds(3)));
        assertEquals(IntStream.range(0, 200).boxed().toList(), List.copyOf(slow));
    }

    @Test
    void goesOnAfterAnErrorAndLeavesNothingBehind() throws Exception {
        CountDownLatch next = new CountDownLatch(1);
        lanes.run("a", () -> { throw new IllegalStateException("这是测试故意报的错"); });
        lanes.run("a", next::countDown);
        next.await();
        assertTrue(lanes.await(Duration.ofSeconds(3)));
        assertTrue(lanes.idle());
    }

    @Test
    void refusesWhenTooManyAreWaiting() throws Exception {
        CountDownLatch blocked = new CountDownLatch(1);
        lanes.run("a", () -> { try { blocked.await(); } catch (InterruptedException ignored) { } });
        assertTrue(lanes.offer("a", () -> {}, 2));
        assertTrue(lanes.offer("a", () -> {}, 2));
        assertFalse(lanes.offer("a", () -> {}, 2));
        assertTrue(lanes.offer("b", () -> {}, 2));
        blocked.countDown();
        assertTrue(lanes.await(Duration.ofSeconds(3)));
    }
}
