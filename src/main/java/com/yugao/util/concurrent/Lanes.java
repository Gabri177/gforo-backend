package com.yugao.util.concurrent;

import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadFactory;

/**
 * 同一条道上的事按顺序一件一件办，不同的道同时办。
 * 用的是虚拟线程，没事的时候不占东西，道再多也不怕。
 */
@Slf4j
public final class Lanes {

    /** 有记录就是有人在办，队列里是排在后面的 */
    private final ConcurrentHashMap<Object, Queue<Runnable>> lanes = new ConcurrentHashMap<>();
    private final ThreadFactory threads;

    public Lanes(String name) {
        this.threads = Thread.ofVirtual().name(name + "-", 0).factory();
    }

    public void run(Object lane, Runnable task) {
        offer(lane, task, Integer.MAX_VALUE);
    }

    /** 这条道上已经排了 max 件时不收，返回 false。 */
    public boolean offer(Object lane, Runnable task, int max) {
        boolean[] accepted = {true};
        lanes.compute(lane, (key, waiting) -> {
            if (waiting == null) {
                threads.newThread(() -> work(lane, task)).start();
                return new ArrayDeque<>(2);
            }
            if (waiting.size() >= max) accepted[0] = false;
            else waiting.add(task);
            return waiting;
        });
        return accepted[0];
    }

    private void work(Object lane, Runnable first) {
        Runnable[] next = {first};
        while (next[0] != null) {
            try {
                next[0].run();
            } catch (Throwable e) {
                log.error("后台的事出错了", e);
            }
            lanes.compute(lane, (key, waiting) -> {
                next[0] = waiting == null ? null : waiting.poll();
                return next[0] == null ? null : waiting;
            });
        }
    }

    public boolean idle() {
        return lanes.isEmpty();
    }

    /** 等手上的都办完，最多等这么久，返回有没有办完。 */
    public boolean await(Duration most) throws InterruptedException {
        long end = System.nanoTime() + most.toNanos();
        while (!idle() && System.nanoTime() < end) Thread.sleep(20);
        return idle();
    }
}
