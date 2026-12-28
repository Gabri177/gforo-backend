package com.yugao.util.common;

import java.time.Duration;
import java.util.function.Supplier;

/** 对所有人都一样、算起来费劲、晚一点知道也没关系的东西：算一次，用一会儿。同时来问的人等同一次结果。 */
public final class Memo<T> {

    private record Kept<T>(T value, long until) {}

    private final long keepNanos;
    private final Supplier<T> source;
    private volatile Kept<T> kept;

    public Memo(Duration keep, Supplier<T> source) {
        this.keepNanos = keep.toNanos();
        this.source = source;
    }

    public T get() {
        Kept<T> now = kept;
        if (fresh(now))
            return now.value();
        synchronized (this) {
            if (!fresh(kept))
                kept = new Kept<>(source.get(), System.nanoTime() + keepNanos);
            return kept.value();
        }
    }

    private static boolean fresh(Kept<?> kept) {
        return kept != null && kept.until() - System.nanoTime() > 0;
    }
}
