package com.yugao.service.business.connect;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ClientPagesTest {

    private static final ClientPages.Page PAGE = new ClientPages.Page("x", List.of("https://x.example/back"), Duration.ofHours(1));

    private static String id(int number) {
        return "https://x.example/" + number;
    }

    /** 说明一个字一个字地来，对方不停，我们也要停 */
    @Test
    void aPageThatNeverEndsIsGivenUp() {
        AtomicInteger stopped = new AtomicInteger(), asked = new AtomicInteger();
        ClientPages pages = new ClientPages(new ObjectMapper(), Duration.ofMillis(150)) {
            @Override
            Page fetch(String id) {
                asked.incrementAndGet();
                try {
                    Thread.sleep(60_000);
                } catch (InterruptedException e) {
                    stopped.incrementAndGet();
                }
                return PAGE;
            }
        };
        assertTimeout(Duration.ofSeconds(5), () -> assertNull(pages.read(id(1))));
        assertNull(pages.read(id(1)));
        assertEquals(1, asked.get(), "刚失败过的不马上再去");
        for (int i = 0; i < 50 && stopped.get() == 0; i++)
            assertDoesNotThrow(() -> Thread.sleep(20));
        assertEquals(1, stopped.get(), "那边的线程也停了");
    }

    /** 满了马上说忙，不排队；读完的让出位置。忙不算失败，下次还能去 */
    @Test
    void onlySoManyAtOnce() throws Exception {
        CountDownLatch go = new CountDownLatch(1), all = new CountDownLatch(ClientPages.AT_ONCE);
        ClientPages pages = new ClientPages(new ObjectMapper(), Duration.ofSeconds(5)) {
            @Override
            Page fetch(String id) throws InterruptedException {
                all.countDown();
                go.await();
                return PAGE;
            }
        };
        List<Thread> readers = java.util.stream.IntStream.range(0, ClientPages.AT_ONCE).mapToObj(i -> Thread.startVirtualThread(() -> pages.read(id(i)))).toList();
        all.await();
        assertThrows(ClientPages.Busy.class, () -> pages.read(id(99)));
        go.countDown();
        for (Thread reader : readers)
            reader.join();
        for (int i = 0; i < 50; i++)
            try {
                assertEquals(PAGE, pages.read(id(99)));
                return;
            } catch (ClientPages.Busy e) {
                Thread.sleep(20);
            }
        fail("the places were not given back");
    }

    @Test
    void anOddAddressIsNotAskedAtAll() {
        ClientPages pages = new ClientPages(new ObjectMapper(), Duration.ofSeconds(1)) {
            @Override
            Page fetch(String id) {
                throw new AssertionError(id);
            }
        };
        for (String odd : new String[]{"https://x.example", "https://x.example:8443/a", "https://a@x.example/a", "https://x.example/a/../b", "https://x.example/a#b", "https://bad host/a"})
            assertNull(pages.read(odd), odd);
    }
}
