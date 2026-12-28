package com.yugao.util.concurrent;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class RememberedTest {

    private final AtomicInteger counted = new AtomicInteger();

    @Test
    void countsOnceUntilItGetsOldOrTheQuestionChanges() throws Exception {
        Remembered<String, Integer> known = new Remembered<>(Duration.ofMillis(200));
        assertEquals(1, known.get("a", counted::incrementAndGet));
        assertEquals(1, known.get("a", counted::incrementAndGet));
        assertEquals(2, known.get("b", counted::incrementAndGet));
        Thread.sleep(250);
        assertEquals(3, known.get("b", counted::incrementAndGet));
    }

    @Test
    void othersUseTheOldOneWhileSomeoneCounts() throws Exception {
        Remembered<String, Integer> known = new Remembered<>(Duration.ofMillis(1));
        known.get("a", counted::incrementAndGet);
        Thread.sleep(5);
        CountDownLatch counting = new CountDownLatch(1), go = new CountDownLatch(1);
        Thread slow = Thread.ofVirtual().start(() -> known.get("a", () -> {
            counting.countDown();
            try { go.await(); } catch (InterruptedException ignored) { }
            return 9;
        }));
        counting.await();
        assertEquals(1, known.get("a", counted::incrementAndGet));
        go.countDown();
        slow.join();
    }

    @Test
    void aFailureIsNotRemembered() {
        Remembered<String, Integer> known = new Remembered<>(Duration.ofMinutes(1));
        assertThrows(IllegalStateException.class, () -> known.get("a", () -> { throw new IllegalStateException(); }));
        assertEquals(1, known.get("a", counted::incrementAndGet));
    }
}
