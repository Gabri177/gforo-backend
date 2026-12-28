package com.yugao.util.concurrent;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AfterCommitTest {

    private final List<String> did = new ArrayList<>();
    private final TransactionTemplate transaction = new TransactionTemplate(new AbstractPlatformTransactionManager() {
        @Override protected Object doGetTransaction() { return new Object(); }
        @Override protected void doBegin(Object transaction, TransactionDefinition definition) { }
        @Override protected void doCommit(DefaultTransactionStatus status) { did.add("commit"); }
        @Override protected void doRollback(DefaultTransactionStatus status) { did.add("rollback"); }
    });

    @Test
    void waitsForTheCommit() {
        transaction.executeWithoutResult(status -> {
            AfterCommit.run(() -> did.add("tell"));
            did.add("write");
        });
        assertEquals(List.of("write", "commit", "tell"), did);
    }

    @Test
    void saysNothingWhenItWasRolledBack() {
        assertThrows(IllegalStateException.class, () -> transaction.executeWithoutResult(status -> {
            AfterCommit.run(() -> did.add("tell"));
            throw new IllegalStateException();
        }));
        assertEquals(List.of("rollback"), did);
    }

    @Test
    void runsAtOnceOutsideATransactionAndWhenAlreadyCommitted() {
        AfterCommit.run(() -> did.add("now"));
        transaction.executeWithoutResult(status -> AfterCommit.run(() -> AfterCommit.run(() -> did.add("inner"))));
        assertEquals(List.of("now", "commit", "inner"), did);
    }
}
