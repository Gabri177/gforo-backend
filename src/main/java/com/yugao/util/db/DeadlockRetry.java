package com.yugao.util.db;

import org.springframework.dao.PessimisticLockingFailureException;

import java.util.function.Supplier;

/** 两个事务互相等锁时，数据库会取消其中一个。被取消的什么都没改，重来一次就好。 */
public final class DeadlockRetry {

    private static final int ATTEMPTS = 4;

    private DeadlockRetry() {
    }

    /** 要包在事务外面，每次重来都是新的事务 */
    public static <T> T call(Supplier<T> action) {
        for (int attempt = 1; ; attempt++) {
            try {
                return action.get();
            } catch (PessimisticLockingFailureException e) {
                if (attempt == ATTEMPTS)
                    throw e;
            }
        }
    }

    public static void run(Runnable action) {
        call(() -> {
            action.run();
            return null;
        });
    }
}
