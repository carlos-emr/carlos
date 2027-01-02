/**
 * Copyright (c) 2027 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;

/**
 * Verifies transaction boundaries for {@link EncounterDraftService#storeFirstHistory} and
 * {@link NoteLockLeaseService} acquire/renew operations, including stripe-before-transaction ordering.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("fast")
@Tag("casemgmt")
@DisplayName("EncounterDraftService and NoteLockLeaseService transactions")
class EncounterDraftServiceUnitTest {

    @Test
    @DisplayName("should commit note history and note link in a single transaction")
    void shouldCommitFirstHistoryAndNoteLink_inSingleTransaction() {
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        CaseManagementManager manager = mock(CaseManagementManager.class);
        CasemgmtNoteLockDao lockDao = mock(CasemgmtNoteLockDao.class);
        NoteLockLeaseService leaseService = new NoteLockLeaseService(lockDao, transactions);
        EncounterDraftService service = new EncounterDraftService(
                mock(SecurityInfoManager.class), manager, lockDao, leaseService, transactions);

        CaseManagementNote note = new CaseManagementNote();
        note.setId(501L);
        note.setNote("FAKE legacy note text");
        AtomicBoolean saveSawTransaction = new AtomicBoolean();
        AtomicBoolean linkSawTransaction = new AtomicBoolean();
        doAnswer(call -> {
            saveSawTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        }).when(manager).saveNoteSimple(note);
        doAnswer(call -> {
            linkSawTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return null;
        }).when(manager).addNewNoteLink(501L);

        service.storeFirstHistory(note);

        assertThat(note.getHistory()).isEqualTo("FAKE legacy note text");
        assertThat(saveSawTransaction).isTrue();
        assertThat(linkSawTransaction).isTrue();
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    @DisplayName("should roll back the single transaction when adding the note link fails")
    void shouldRollBackFirstHistoryTransaction_whenAddNewNoteLinkFails() {
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        CaseManagementManager manager = mock(CaseManagementManager.class);
        CasemgmtNoteLockDao lockDao = mock(CasemgmtNoteLockDao.class);
        NoteLockLeaseService leaseService = new NoteLockLeaseService(lockDao, transactions);
        EncounterDraftService service = new EncounterDraftService(
                mock(SecurityInfoManager.class), manager, lockDao, leaseService, transactions);

        CaseManagementNote note = new CaseManagementNote();
        note.setId(502L);
        note.setNote("FAKE note text");
        doThrow(new IllegalStateException("Synthetic link write failure"))
                .when(manager).addNewNoteLink(502L);

        assertThatThrownBy(() -> service.storeFirstHistory(note))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Synthetic link write failure");

        verify(manager).saveNoteSimple(note);
        verify(manager).addNewNoteLink(502L);
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isZero();
        assertThat(transactions.rollbacks).isEqualTo(1);
    }

    @Test
    @DisplayName("should skip opening a transaction when note lock renewal is not due")
    void shouldSkipTransaction_whenNoteLockRenewalIsNotDue() {
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        CasemgmtNoteLockDao lockDao = mock(CasemgmtNoteLockDao.class);
        NoteLockLeaseService leaseService = new NoteLockLeaseService(lockDao, transactions);

        long now = 1_800_000_000_000L;
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setProviderNo("999998");
        lock.setSessionId("fake-session");
        lock.setLockAcquired(new Date(now - 1_000L));

        assertThat(leaseService.renew(lock, now)).isTrue();

        assertThat(transactions.begun).isZero();
        verify(lockDao, never()).renewForSession(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should renew an owned note lock inside a transaction when renewal is due")
    void shouldRenewNoteLock_inTransactionWhenDue() {
        RecordingTransactionManager transactions = new RecordingTransactionManager();
        CasemgmtNoteLockDao lockDao = mock(CasemgmtNoteLockDao.class);
        NoteLockLeaseService leaseService = new NoteLockLeaseService(lockDao, transactions);

        long now = 1_800_000_000_000L;
        CasemgmtNoteLock lock = new CasemgmtNoteLock();
        lock.setId(10L);
        lock.setProviderNo("999998");
        lock.setSessionId("fake-session");
        lock.setLockAcquired(new Date(now - 120_000L));
        AtomicBoolean daoSawTransaction = new AtomicBoolean();
        when(lockDao.renewForSession(10L, "999998", "fake-session", new Date(now))).thenAnswer(call -> {
            daoSawTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
            return 1;
        });

        assertThat(leaseService.renew(lock, now)).isTrue();

        assertThat(daoSawTransaction).isTrue();
        assertThat(lock.getLockAcquired()).isEqualTo(new Date(now));
        assertThat(transactions.begun).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
        assertThat(transactions.rollbacks).isZero();
    }

    @Test
    @DisplayName("should commit acquire transaction before releasing the per-patient stripe lock")
    void shouldCommitAcquireTransaction_beforeReleasingPatientStripe() throws Exception {
        CountDownLatch firstCommitStarted = new CountDownLatch(1);
        CountDownLatch allowFirstCommitToFinish = new CountDownLatch(1);
        CountDownLatch secondLookupEntered = new CountDownLatch(1);
        AtomicBoolean firstCommitFinished = new AtomicBoolean();
        AtomicBoolean secondSawCommittedFirst = new AtomicBoolean();

        AbstractPlatformTransactionManager txManager = new AbstractPlatformTransactionManager() {
            private final ThreadLocal<Boolean> active = new ThreadLocal<>();

            @Override
            protected Object doGetTransaction() {
                return active.get() != null ? active.get() : Boolean.FALSE;
            }

            @Override
            protected void doBegin(Object transaction, TransactionDefinition definition) {
                active.set(Boolean.TRUE);
            }

            @Override
            protected void doCommit(DefaultTransactionStatus status) {
                if ("first".equals(Thread.currentThread().getName())) {
                    firstCommitStarted.countDown();
                    try {
                        if (!allowFirstCommitToFinish.await(5, TimeUnit.SECONDS)) {
                            throw new AssertionError("first commit release timed out");
                        }
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError("interrupted waiting to finish first commit", interrupted);
                    }
                    firstCommitFinished.set(true);
                }
            }

            @Override
            protected void doRollback(DefaultTransactionStatus status) {
            }

            @Override
            protected void doCleanupAfterCompletion(Object transaction) {
                active.remove();
            }
        };

        CasemgmtNoteLockDao lockDao = mock(CasemgmtNoteLockDao.class);
        when(lockDao.findByNoteDemo(777, 42L)).thenAnswer(call -> {
            if ("second".equals(Thread.currentThread().getName())) {
                secondSawCommittedFirst.set(firstCommitFinished.get());
                secondLookupEntered.countDown();
            }
            return null;
        });
        NoteLockLeaseService leaseService = new NoteLockLeaseService(lockDao, txManager);

        ExecutorService pool = Executors.newFixedThreadPool(2, runnable -> {
            Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            return thread;
        });
        try {
            Future<CasemgmtNoteLock> first = pool.submit(() -> {
                Thread.currentThread().setName("first");
                return leaseService.acquire(42L, 777, "999998", "192.0.2.1", "sess-1", 10_000L, 300_000L);
            });
            assertThat(firstCommitStarted.await(5, TimeUnit.SECONDS)).isTrue();

            Future<CasemgmtNoteLock> second = pool.submit(() -> {
                Thread.currentThread().setName("second");
                return leaseService.acquire(42L, 777, "999999", "192.0.2.2", "sess-2", 10_000L, 300_000L);
            });
            // While thread 1 is paused inside commit, thread 2 must remain blocked on the patient stripe.
            assertThat(secondLookupEntered.await(150, TimeUnit.MILLISECONDS)).isFalse();

            allowFirstCommitToFinish.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isNotNull();
            assertThat(second.get(5, TimeUnit.SECONDS)).isNotNull();
            assertThat(secondSawCommittedFirst).isTrue();
        } finally {
            allowFirstCommitToFinish.countDown();
            pool.shutdownNow();
        }
    }
}
