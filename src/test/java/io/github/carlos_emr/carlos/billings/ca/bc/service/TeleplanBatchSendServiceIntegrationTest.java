/*
 * Copyright (c) 2026 CARLOS Contributors.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.data.TeleplanUnconfirmedSendDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import javax.sql.DataSource;
import org.apache.commons.dbcp2.BasicDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Two Sends of one Teleplan batch upload it once (issue #7011), against a real database and real commits.
 *
 * <p>The first Send holds the batch's row while its upload is on its way. A second Send of the same batch meanwhile is
 * refused at once and uploads nothing, also when the first upload's outcome is unknown and the batch stays unsent.
 * Before the fix both read the batch as unsent and both uploaded it.</p>
 *
 * <p>An upload is recorded and committed before it starts, so its warning outlives a restart of CARLOS during the
 * upload and a failed commit after Teleplan accepted it.</p>
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("billing")
@DisplayName("TeleplanBatchSendService against the database")
class TeleplanBatchSendServiceIntegrationTest extends CarlosTestBase {

    @Autowired private ApplicationContext applicationContext;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager entityManager;

    private static final AtomicInteger senders = new AtomicInteger();

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a second Send of a batch while the first is uploading is refused at once and uploads nothing")
    void shouldUploadOnce_whenTwoSendsOfOneBatchOverlap() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try {
            SendResult first = secondSendWhileFirstUploads(sender, id, firstUploads, reply("SUCCESS"), secondUploads);

            assertThat(first.outcome()).isEqualTo(Outcome.SENT);
            assertThat(firstUploads).hasValue(1);
            assertThat(secondUploads).hasValue(0);
            BillActivity stored = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(stored.getStatus()).isEqualTo("S");
            assertThat(stored.getSentDate()).isNotNull();
            // A Send after the first has finished finds the batch sent.
            assertThat(sender.sendOnce(id, null, () -> {
                secondUploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.ALREADY_SENT);
            assertThat(secondUploads).hasValue(0);
        } finally {
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a second Send made while an upload of unknown outcome is on its way does not upload the batch again")
    void shouldNotUploadAgain_whenASecondSendOverlapsAnUploadOfUnknownOutcome() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try {
            // Teleplan gives no readable reply to the first upload, so the batch stays unsent. A second Send queued
            // behind it would then have read the batch as unsent and uploaded the claims again.
            SendResult first = secondSendWhileFirstUploads(sender, id, firstUploads, null, secondUploads);

            assertThat(first.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(firstUploads).hasValue(1);
            assertThat(secondUploads).hasValue(0);
            assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus()).isEqualTo("A");
        } finally {
            delete(tx, id);
        }
    }

    /**
     * Starts a first Send of the batch whose upload waits for Teleplan, so it holds the batch's row; makes a second
     * Send of the batch meanwhile and asserts it is refused at once; then lets Teleplan answer {@code answer} and
     * returns the first Send's result.
     *
     * <p>A lock wait is made to outlast the test first (H2 otherwise gives up after one second), so a second Send
     * that queued behind the first cannot pass for one that was refused.</p>
     */
    private SendResult secondSendWhileFirstUploads(TeleplanBatchSendService sender, int id, AtomicInteger firstUploads,
            TeleplanResponse answer, AtomicInteger secondUploads) throws Exception {
        var uploading = new CountDownLatch(1);
        var teleplanAnswers = new CountDownLatch(1);
        try (var _ = lockWaitOutlastingTheTest(); var threads = Executors.newFixedThreadPool(2)) {
            var first = threads.submit(() -> sender.sendOnce(id, null, () -> {
                firstUploads.incrementAndGet();
                uploading.countDown();
                await(teleplanAnswers);
                return answer;
            }));
            try {
                await(uploading);
                // A page opened now shows the batch as being sent, not as an upload of unknown outcome.
                assertThat(sender.batchesBeingSent()).contains(id);
                var second = threads.submit(() -> sender.sendOnce(id, null, () -> {
                    secondUploads.incrementAndGet();
                    return reply("SUCCESS");
                }));
                try {
                    second.get(5, TimeUnit.SECONDS);
                    throw new AssertionError("a second Send of a batch another Send holds was not refused");
                } catch (TimeoutException waited) {
                    throw new AssertionError("the second Send waited for the first instead of being refused", waited);
                } catch (ExecutionException refused) {
                    // Refused as busy, so the page tells the user to wait for the other Send; any other failure
                    // would tell them nothing was sent and the batch can be sent again.
                    assertThat(refused.getCause()).isInstanceOf(TeleplanBatchSendService.BatchBusyException.class);
                }
            } finally {
                teleplanAnswers.countDown();
            }
            SendResult result = first.get(10, TimeUnit.SECONDS);
            // Taken off when the first Send's transaction ended, whatever its outcome.
            assertThat(sender.batchesBeingSent()).doesNotContain(id);
            return result;
        }
    }

    /**
     * Makes H2 wait 30 seconds for a row lock until closed; MariaDB already waits 50 seconds by default.
     *
     * <p>H2 otherwise gives up after one second. Its default applies to sessions opened after it is set, and the
     * test context pools its sessions, so the pool's idle sessions are replaced on the way in and again on the way
     * out.</p>
     */
    private AutoCloseable lockWaitOutlastingTheTest() throws Exception {
        String previous = "1000";
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            if (!connection.getMetaData().getDatabaseProductName().contains("H2")) {
                return () -> { };
            }
            try (ResultSet setting = statement.executeQuery(
                    "SELECT SETTING_VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE SETTING_NAME = 'DEFAULT_LOCK_TIMEOUT'")) {
                if (setting.next()) {
                    previous = String.valueOf(Integer.parseInt(setting.getString(1)));
                }
            }
            statement.execute("SET DEFAULT_LOCK_TIMEOUT 30000");
        }
        renewPooledSessions();
        String restore = "SET DEFAULT_LOCK_TIMEOUT " + previous;
        return () -> {
            try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
                statement.execute(restore);
            }
            renewPooledSessions();
        };
    }

    /** Closes the pool's idle sessions, so the next ones open with the database's current default lock wait. */
    private void renewPooledSessions() throws Exception {
        if (!(dataSource instanceof BasicDataSource pool)) {
            return;
        }
        List<Connection> idle = new ArrayList<>();
        try {
            for (int i = pool.getNumIdle(); i > 0; i--) {
                idle.add(pool.getConnection());
            }
        } finally {
            for (Connection connection : idle) {
                pool.invalidateConnection(connection);
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a batch whose upload outcome is unknown is committed unsent and is sent again only from its warning")
    void shouldLeaveTheBatchUnsent_whenTheUploadOutcomeIsUnknown() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        try {
            assertThat(sender.sendOnce(id, null, () -> null).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            TeleplanBatchSendService.UnconfirmedSend unconfirmed = sender.unconfirmedSends().get(id);
            assertThat(unconfirmed).isNotNull();

            // A Send from a page that did not show the warning (another window, a reload) uploads nothing.
            var uploads = new java.util.concurrent.atomic.AtomicInteger();
            assertThat(sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(uploads).hasValue(0);

            // Send again for the upload the page warned about; Teleplan's refusal keeps the warning.
            assertThat(sender.sendOnce(id, unconfirmed.attempt(), () -> reply("FAILURE")).outcome())
                    .isEqualTo(Outcome.REFUSED_BY_TELEPLAN);
            assertThat(sender.unconfirmedSends()).containsEntry(id, unconfirmed);
            BillActivity unsent = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(unsent.getStatus()).isEqualTo("A");
            assertThat(unsent.getSentDate()).isNull();

            assertThat(sender.sendOnce(id, unconfirmed.attempt(), () -> reply("SUCCESS")).outcome())
                    .isEqualTo(Outcome.SENT);
            assertThat(sender.unconfirmedSends()).doesNotContainKey(id);
            assertThat(sender.sendOnce(id, null, () -> reply("SUCCESS")).outcome()).isEqualTo(Outcome.ALREADY_SENT);
            assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus()).isEqualTo("S");
        } finally {
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("an upload cut off by a restart of CARLOS still blocks a plain Send of the batch afterwards")
    void shouldRefuseAPlainSend_afterCarlosStopsDuringTheUpload() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var uploads = new AtomicInteger();
        try {
            // An Error is not an upload failure the send settles: the transaction rolls back with nothing settled,
            // as when CARLOS stops while the upload is on its way.
            assertThatThrownBy(() -> newSender().sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                throw new AssertionError("synthetic: CARLOS stops during the upload");
            })).isInstanceOf(AssertionError.class);

            // A new service, as after the restart, with nothing kept in memory.
            var restarted = newSender();
            TeleplanBatchSendService.UnconfirmedSend unconfirmed = restarted.unconfirmedSends().get(id);
            assertThat(unconfirmed).isNotNull();
            assertThat(restarted.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(uploads).hasValue(1);
            assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus()).isEqualTo("A");

            // Send again from the warning, once MSP has said the claims did not arrive.
            assertThat(restarted.sendOnce(id, unconfirmed.attempt(), () -> reply("SUCCESS")).outcome())
                    .isEqualTo(Outcome.SENT);
            assertThat(restarted.unconfirmedSends()).doesNotContainKey(id);
        } finally {
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("when the commit fails after Teleplan accepted the batch, the next Send is refused without a gap")
    void shouldRefuseTheNextSend_whenTheCommitFailsAfterTeleplanAcceptedTheBatch() throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var uploads = new AtomicInteger();
        try {
            assertThatThrownBy(() -> sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        throw new IllegalStateException("synthetic commit failure");
                    }
                });
                return reply("SUCCESS");
            })).isInstanceOf(IllegalStateException.class);

            // Straight after the failure, before anyone records anything, the batch's lock is free and it reads
            // unsent: a Send that took the lock in that moment used to upload the claims again.
            BillActivity unsent = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(unsent.getStatus()).isEqualTo("A");
            assertThat(unsent.getSentDate()).isNull();
            assertThat(sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(uploads).hasValue(1);
            assertThat(sender.unconfirmedSends()).containsKey(id);
        } finally {
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a Send made while a commit fails, and one made the moment it has rolled back, upload nothing")
    void shouldRefuseSendsMadeDuringAndRightAfterTheRollback_whenTheCommitFailsAfterTeleplanAcceptedTheBatch()
            throws Exception {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var uploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        var duringCommit = new AtomicReference<Object>();
        var afterRollback = new AtomicReference<Object>();
        try (var _ = lockWaitOutlastingTheTest(); var threads = Executors.newSingleThreadExecutor()) {
            Callable<SendResult> secondSend = () -> sender.sendOnce(id, null, () -> {
                secondUploads.incrementAndGet();
                return reply("SUCCESS");
            });
            assertThatThrownBy(() -> sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        // The failing commit still holds the batch: a Send now is refused at once.
                        duringCommit.set(outcomeOf(threads.submit(secondSend)));
                        throw new IllegalStateException("synthetic commit failure");
                    }

                    @Override
                    public void afterCompletion(int status) {
                        // Rolled back, the batch's lock released, and this Send's caller not yet told: the moment
                        // a Send used to find the batch unsent with nothing recorded and upload it again.
                        afterRollback.set(status == STATUS_ROLLED_BACK
                                ? outcomeOf(threads.submit(secondSend)) : "not rolled back: " + status);
                    }
                });
                return reply("SUCCESS");
            })).isInstanceOf(IllegalStateException.class);
        } finally {
            try {
                assertThat(duringCommit.get()).as("a Send while the commit fails")
                        .isInstanceOf(RuntimeException.class);
                assertThat(afterRollback.get()).as("a Send right after the rollback")
                        .isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
                assertThat(uploads).hasValue(1);
                assertThat(secondUploads).hasValue(0);
                assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus())
                        .isEqualTo("A");
            } finally {
                delete(tx, id);
            }
        }
    }

    /** The second Send's outcome, or what it threw; waits at most ten seconds, so a Send that waits shows. */
    private static Object outcomeOf(Future<SendResult> send) {
        try {
            return send.get(10, TimeUnit.SECONDS).outcome();
        } catch (ExecutionException thrown) {
            return thrown.getCause();
        } catch (TimeoutException | InterruptedException waited) {
            if (waited instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return waited;
        }
    }

    /**
     * The send service with its records, built for the test (the test context does not scan BC billing's data
     * package) and proxied as in CARLOS, so each send runs in its own transaction and each record commits in its own.
     */
    private TeleplanBatchSendService newSender() {
        var factory = applicationContext.getAutowireCapableBeanFactory();
        var sender = new TeleplanBatchSendService(factory.createBean(TeleplanUnconfirmedSendDao.class));
        factory.autowireBean(sender);
        return (TeleplanBatchSendService) factory.initializeBean(sender,
                "teleplanBatchSendServiceUnderTest" + senders.incrementAndGet());
    }

    private int insertUnsentBatch(TransactionTemplate tx) {
        return tx.execute(status -> {
            BillActivity batch = new BillActivity();
            batch.setMonthCode("L");
            batch.setBatchCount(1);
            batch.setOhipFilename("H0000001_000000_001");
            batch.setHtmlFilename("H0000001_000000_001.html");
            batch.setProviderOhipNo("00001");
            batch.setGroupNo("0000");
            batch.setCreator("999998");
            batch.setUpdateDateTime(new Date());
            batch.setStatus("A");
            batch.setTotal("0.00");
            entityManager.persist(batch);
            return batch.getId();
        });
    }

    private void delete(TransactionTemplate tx, int id) {
        var records = applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        tx.executeWithoutResult(status -> {
            records.delete(records.findByBatch(id).stream().map(TeleplanUnconfirmedSendDao.Row::id).toList());
            BillActivity batch = entityManager.find(BillActivity.class, id);
            if (batch != null) {
                entityManager.remove(batch);
            }
        });
    }

    private static TeleplanResponse reply(String result) {
        TeleplanResponse response = mock(TeleplanResponse.class);
        when(response.getResult()).thenReturn(result);
        return response;
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError(interrupted);
        }
    }
}
