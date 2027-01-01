/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS EMR contributors.
 */
package io.github.carlos_emr.carlos.documentManager;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Makes a change in a transaction of its own that reads what others have committed while it waited for a lock, and tells
 * a change that was refused from one nobody knows the end of. A page may offer the first one again, but not the second:
 * it may be stored.
 *
 * @since 2026-12-31
 */
@Component
public class ConfirmedTransaction {

    /** The transaction ended without an answer whether the change is stored. */
    public static class UnconfirmedException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        UnconfirmedException(RuntimeException failure) {
            super("The change could not be confirmed", failure);
        }
    }

    private static final int NOT_BEGUN = -1;

    private final TransactionTemplate transaction;

    public ConfirmedTransaction(PlatformTransactionManager transactionManager) {
        transaction = new TransactionTemplate(transactionManager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    /**
     * @throws UnconfirmedException if the change may be stored; any other failure is the one of the change itself, and
     *         nothing of it is stored
     */
    public <T> T execute(Supplier<T> change) {
        AtomicInteger end = new AtomicInteger(NOT_BEGUN);
        try {
            return transaction.execute(status -> {
                end.set(TransactionSynchronization.STATUS_UNKNOWN);
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int result) {
                        end.set(result);
                    }
                });
                return change.get();
            });
        } catch (RuntimeException failure) {
            if (end.get() == NOT_BEGUN || end.get() == TransactionSynchronization.STATUS_ROLLED_BACK) {
                throw failure;
            }
            throw new UnconfirmedException(failure);
        }
    }
}
