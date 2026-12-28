package com.yugao.util.concurrent;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 等数据库真的存好了再做，比如通知别人来看。没存成就不做。
 * 不在事务里时马上做。这里别再往数据库里写东西，要写就交给 {@link com.yugao.event.EventProducer}。
 */
public final class AfterCommit {

    private static final ThreadLocal<Boolean> COMMITTED = new ThreadLocal<>();

    private AfterCommit() {}

    public static void run(Runnable task) {
        // 已经存好了，正在做后面的事：这时再登记就没人管了，直接做
        if (COMMITTED.get() != null || !TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            task.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                COMMITTED.set(true);
                try {
                    task.run();
                } finally {
                    COMMITTED.remove();
                }
            }
        });
    }
}
