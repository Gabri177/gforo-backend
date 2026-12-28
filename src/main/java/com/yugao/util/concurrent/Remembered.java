package com.yugao.util.concurrent;

import java.time.Duration;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 记一小会儿的结果，用在算起来慢、晚几秒也没关系的数上。
 * 到时间了只由一个人去算，别的人先用上一次的，不会一起挤着算。
 * key 变了（比如多了一个板块）就等新的，不用旧的。
 */
public final class Remembered<K, V> {

    private record Known<K, V>(K key, V value, long at) {}

    private final long keep;
    private final ReentrantLock counting = new ReentrantLock();
    private volatile Known<K, V> last;

    public Remembered(Duration keep) {
        this.keep = keep.toNanos();
    }

    public V get(K key, Supplier<V> count) {
        Known<K, V> now = last;
        if (fresh(now, key)) return now.value();
        if (now != null && now.key().equals(key)) {
            if (!counting.tryLock()) return now.value();
        } else {
            counting.lock();
        }
        try {
            if (!fresh(last, key)) last = new Known<>(key, count.get(), System.nanoTime());
            return last.value();
        } finally {
            counting.unlock();
        }
    }

    private boolean fresh(Known<K, V> known, K key) {
        return known != null && known.key().equals(key) && System.nanoTime() - known.at() < keep;
    }
}
