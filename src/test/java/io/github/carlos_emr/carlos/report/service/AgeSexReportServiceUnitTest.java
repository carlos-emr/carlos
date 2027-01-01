/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.report.service;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.commn.dao.ReportAgeSexDao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying {@link AgeSexReportService#rebuild()} serializes concurrent rebuilds across
 * the full transaction boundary.
 *
 * @since 2026-12-31
 */
@Tag("unit")
@Tag("report")
class AgeSexReportServiceUnitTest {

    @Test
    void shouldSerializeConcurrentRebuilds_acrossTransactionCommit() throws Exception {
        ReportAgeSexDao dao = mock(ReportAgeSexDao.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        AtomicInteger activeTransactions = new AtomicInteger();
        AtomicInteger maxConcurrentTransactions = new AtomicInteger();
        AtomicInteger callNumber = new AtomicInteger();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch allowFirstCommit = new CountDownLatch(1);
        AtomicBoolean firstCommitted = new AtomicBoolean();
        AtomicBoolean secondStartedBeforeFirstCommit = new AtomicBoolean();

        when(txManager.getTransaction(any())).thenAnswer(_ -> {
            int call = callNumber.incrementAndGet();
            if (call == 2 && !firstCommitted.get()) {
                secondStartedBeforeFirstCommit.set(true);
            }
            int active = activeTransactions.incrementAndGet();
            maxConcurrentTransactions.accumulateAndGet(active, Math::max);
            return new SimpleTransactionStatus();
        });
        doAnswer(_ -> {
            if (callNumber.get() == 1) {
                firstEntered.countDown();
                assertThat(allowFirstCommit.await(5, TimeUnit.SECONDS)).isTrue();
            }
            return null;
        }).when(dao).rebuild(any(LocalDate.class));
        doAnswer(_ -> {
            if (callNumber.get() == 1) {
                firstCommitted.set(true);
            }
            activeTransactions.decrementAndGet();
            return null;
        }).when(txManager).commit(any(TransactionStatus.class));

        AgeSexReportService service = new AgeSexReportService(dao, txManager);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<?> first = pool.submit(service::rebuild);
            assertThat(firstEntered.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> second = pool.submit(service::rebuild);
            // Allow the second thread to reach the lock and block before releasing the first commit.
            assertThat(second.isDone()).isFalse();
            allowFirstCommit.countDown();

            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
        }

        assertThat(secondStartedBeforeFirstCommit).isFalse();
        assertThat(maxConcurrentTransactions).hasValue(1);
        verify(dao, times(2)).rebuild(any(LocalDate.class));
        verify(txManager, times(2)).commit(any(TransactionStatus.class));
    }

    @Test
    void shouldRollbackAndReleaseLock_whenRebuildFails() {
        ReportAgeSexDao dao = mock(ReportAgeSexDao.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
        doThrow(new IllegalStateException("synthetic copy failure"))
                .doNothing()
                .when(dao).rebuild(any(LocalDate.class));

        AgeSexReportService service = new AgeSexReportService(dao, txManager);

        assertThatThrownBy(service::rebuild)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("synthetic copy failure");
        assertThatCode(service::rebuild).doesNotThrowAnyException();

        verify(txManager).rollback(any(TransactionStatus.class));
        verify(txManager).commit(any(TransactionStatus.class));
    }

    @Test
    void shouldHoldLockUntilOuterTransactionCompletes_whenAlreadyInTransaction() throws Exception {
        ReportAgeSexDao dao = mock(ReportAgeSexDao.class);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
        AgeSexReportService service = new AgeSexReportService(dao, txManager);

        CountDownLatch secondEntered = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newSingleThreadExecutor()) {
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                service.rebuild();
                Future<?> second = pool.submit(() -> {
                    secondEntered.countDown();
                    service.rebuild();
                });
                assertThat(secondEntered.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(second.isDone()).isFalse();

                List<TransactionSynchronization> syncs =
                        List.copyOf(TransactionSynchronizationManager.getSynchronizations());
                assertThat(syncs).hasSize(1);
                for (TransactionSynchronization sync : syncs) {
                    sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
                }

                second.get(5, TimeUnit.SECONDS);
                verify(dao, times(2)).rebuild(any(LocalDate.class));
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
        }
    }
}
