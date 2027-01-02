/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillActivity;
import io.github.carlos_emr.carlos.billings.ca.bc.Teleplan.TeleplanResponse;
import io.github.carlos_emr.carlos.billings.ca.bc.data.TeleplanUnconfirmedSendDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.Outcome;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.SendResult;
import io.github.carlos_emr.carlos.billings.ca.bc.service.TeleplanBatchSendService.UnconfirmedSend;
import io.github.carlos_emr.carlos.commn.model.Property;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import javax.sql.DataSource;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.hibernate.Timeouts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Two Sends of one Teleplan batch upload it once (issue #7011), against a real database and real commits.
 *
 * <p>While an upload is on its way, the batch rows are unlocked and the Send has no active transaction (#7129).
 * The committed upload records refuse a second Send at once, even if the first upload's outcome turns out to be
 * unknown and the batch stays unsent.</p>
 *
 * <p>An upload is recorded and committed before it starts, so its warning outlives a restart of CARLOS during the
 * upload and a failed commit after Teleplan accepted it. Until it is marked ended, or fifteen minutes have passed, no
 * Send of the batch is accepted, Send again included.</p>
 *
 * <p>A group export writes one claim file for several batches. A Send of any of them claims them all: it is refused
 * while another Send of the file uploads, and an accepted upload marks them all sent.</p>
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
    @DisplayName("neither Send overload uploads inside a caller's transaction")
    void shouldRejectSend_whenCallerHasATransaction() {
        // CarlosTestBase supplies the caller's transaction.
        var sender = newSender();
        TeleplanBatchSendService.BatchUpload upload = () -> {
            throw new AssertionError("unexpected upload");
        };
        assertThatThrownBy(() -> sender.sendOnce(1, null, upload))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> sender.sendOnce(1, null, upload, attempt -> { }))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a second Send of a batch while the first is uploading is refused at once and uploads nothing")
    void shouldUploadOnce_whenTwoSendsOfOneBatchOverlap() {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try {
            SendResult first = secondSendWhileFirstUploads(sender, id, id, firstUploads, reply("SUCCESS"),
                    secondUploads);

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
    void shouldNotUploadAgain_whenASecondSendOverlapsAnUploadOfUnknownOutcome() {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try {
            // Teleplan gives no readable reply to the first upload, so the batch stays unsent.
            SendResult first = secondSendWhileFirstUploads(sender, id, id, firstUploads, null, secondUploads);

            assertThat(first.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(firstUploads).hasValue(1);
            assertThat(secondUploads).hasValue(0);
            assertThat(tx.execute(status -> entityManager.find(BillActivity.class, id)).getStatus()).isEqualTo("A");
        } finally {
            delete(tx, id);
        }
    }

    /**
     * While the first upload waits for a reply, a separate transaction can lock every batch in the file. A second
     * Send then sees the committed claim and reports the upload in progress. Both use the Send page's overload.
     */
    private SendResult secondSendWhileFirstUploads(TeleplanBatchSendService sender, int id, int secondId,
            AtomicInteger firstUploads, TeleplanResponse answer, AtomicInteger secondUploads) {
        try (var threads = Executors.newSingleThreadExecutor()) {
            return sender.sendOnce(id, null, () -> {
                firstUploads.incrementAndGet();
                assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                assertThat(TransactionSynchronizationManager.hasResource(dataSource)).isFalse();
                var second = threads.submit(() -> {
                    new TransactionTemplate(transactions).executeWithoutResult(status -> {
                        for (int batchId : id == secondId ? List.of(id) : List.of(id, secondId)) {
                            assertThat(entityManager.find(BillActivity.class, batchId,
                                    LockModeType.PESSIMISTIC_WRITE, Timeouts.NO_WAIT)).isNotNull();
                        }
                    });
                    return sender.sendOnce(secondId, null, () -> {
                        secondUploads.incrementAndGet();
                        return reply("SUCCESS");
                    }, attempt -> { });
                });
                assertThat(outcomeOf(second)).isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
                return answer;
            }, attempt -> { });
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
        if (!(dataSource instanceof CarlosDataSource pool)) {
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
            // An Error skips settlement, as when CARLOS stops while the upload is on its way.
            var sender = newSender();
            assertThatThrownBy(() -> sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                throw new AssertionError("synthetic: CARLOS stops during the upload");
            })).isInstanceOf(AssertionError.class);

            // A new service, as after the restart, with nothing kept in memory. The upload was never marked ended,
            // so for now it may still be on its way: no Send of the batch is accepted, Send again included.
            var restarted = newSender();
            UnconfirmedSend unconfirmed = restarted.unconfirmedSends().get(id);
            assertThat(unconfirmed).isNotNull();
            assertThat(unconfirmed.ended()).isFalse();
            assertThat(restarted.sendOnce(id, unconfirmed.attempt(), () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.UPLOAD_IN_PROGRESS);

            // Fifteen minutes on, the upload is taken to have ended: the page warns and only Send again uploads.
            startedAgo(tx, id, TeleplanBatchSendService.ENDED_AFTER);
            unconfirmed = restarted.unconfirmedSends().get(id);
            assertThat(unconfirmed.ended()).isTrue();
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
    @DisplayName("a late success cannot mark the batch sent or clear a newer upload's warning")
    void shouldPreserveTheNewerWarning_whenAnExpiredUploadReturnsLate() {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var sender = newSender();
        var newer = new AtomicReference<UnconfirmedSend>();
        try {
            SendResult late = sender.sendOnce(id, null, () -> {
                startedAgo(tx, id, TeleplanBatchSendService.ENDED_AFTER);
                long expired = sender.unconfirmedSends().get(id).attempt();
                assertThat(sender.sendOnce(id, expired, () -> null).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
                newer.set(sender.unconfirmedSends().get(id));
                assertThat(newer.get().attempt()).isNotEqualTo(expired);
                return reply("SUCCESS");
            });

            assertThat(late.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(stored(tx, id).getStatus()).isEqualTo("A");
            assertThat(sender.unconfirmedSends()).containsEntry(id, newer.get());
        } finally {
            delete(tx, id);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a failed claim commit neither reports an upload number nor calls Teleplan")
    void shouldNotUpload_whenTheClaimCommitFails() {
        var tx = new TransactionTemplate(transactions);
        int id = insertUnsentBatch(tx);
        var nextCommit = new AtomicReference<TransactionSynchronization>();
        var sender = newSenderObservingCommit(nextCommit);
        try {
            nextCommit.set(failingCommit());
            assertThatThrownBy(() -> sender.sendOnce(id, null, () -> {
                throw new AssertionError("unexpected upload");
            }, attempt -> {
                throw new AssertionError("uncommitted claim reported");
            })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic commit failure");

            assertThat(sender.unconfirmedSends()).doesNotContainKey(id);
            assertThat(stored(tx, id).getStatus()).isEqualTo("A");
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
        var nextCommit = new AtomicReference<TransactionSynchronization>();
        var sender = newSenderObservingCommit(nextCommit);
        var uploads = new AtomicInteger();
        try {
            assertThatThrownBy(() -> sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                nextCommit.set(failingCommit());
                return reply("SUCCESS");
            })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic commit failure");

            // Straight after the failure, before anyone records anything, the batch's lock is free and it reads
            // unsent: a Send that took the lock in that moment used to upload the claims again.
            BillActivity unsent = tx.execute(status -> entityManager.find(BillActivity.class, id));
            assertThat(unsent.getStatus()).isEqualTo("A");
            assertThat(unsent.getSentDate()).isNull();
            assertThat(sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
            assertThat(uploads).hasValue(1);
            assertThat(sender.unconfirmedSends().get(id).ended()).isFalse();

            // The controller marks the failed Send's upload ended: then the page offers Send again for it.
            sender.settleFailedSend(id, sender.unconfirmedSends().get(id).attempt(), true);
            UnconfirmedSend unconfirmed = sender.unconfirmedSends().get(id);
            assertThat(unconfirmed.ended()).isTrue();
            assertThat(sender.sendOnce(id, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(uploads).hasValue(1);
            assertThat(sender.sendOnce(id, unconfirmed.attempt(), () -> reply("SUCCESS")).outcome())
                    .isEqualTo(Outcome.SENT);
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
        var nextCommit = new AtomicReference<TransactionSynchronization>();
        var sender = newSenderObservingCommit(nextCommit);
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
                nextCommit.set(new TransactionSynchronization() {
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
            })).isInstanceOf(IllegalStateException.class).hasMessage("synthetic commit failure");
        } finally {
            try {
                // During settlement the row lock still refuses another Send as busy.
                assertThat(duringCommit.get()).as("a Send while the commit fails")
                        .isInstanceOf(TeleplanBatchSendService.BatchBusyException.class);
                assertThat(afterRollback.get()).as("a Send right after the rollback")
                        .isEqualTo(Outcome.UPLOAD_IN_PROGRESS);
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

    private static TransactionSynchronization failingCommit() {
        return new TransactionSynchronization() {
            @Override
            public void beforeCommit(boolean readOnly) {
                throw new IllegalStateException("synthetic commit failure");
            }
        };
    }

    /** Upload runs outside a transaction, so register a failure only when the next real transaction commits. */
    private TeleplanBatchSendService newSenderObservingCommit(AtomicReference<TransactionSynchronization> nextCommit) {
        var observed = mock(PlatformTransactionManager.class, delegatesTo(transactions));
        doAnswer(call -> {
            TransactionSynchronization failure = nextCommit.getAndSet(null);
            if (failure != null) {
                TransactionSynchronizationManager.registerSynchronization(failure);
            }
            transactions.commit(call.getArgument(0));
            return null;
        }).when(observed).commit(any());
        return newSender(observed);
    }

    private TeleplanBatchSendService newSender() {
        return newSender(transactions);
    }

    /** Build and proxy the service as in CARLOS. The test context does not scan BC billing's data package. */
    private TeleplanBatchSendService newSender(PlatformTransactionManager manager) {
        var factory = applicationContext.getAutowireCapableBeanFactory();
        var sender = new TeleplanBatchSendService(factory.createBean(TeleplanUnconfirmedSendDao.class),
                applicationContext.getBean(BillActivityDao.class), manager);
        factory.autowireBean(sender);
        return (TeleplanBatchSendService) factory.initializeBean(sender,
                "teleplanBatchSendServiceUnderTest" + senders.incrementAndGet());
    }

    private int insertUnsentBatch(TransactionTemplate tx) {
        return insertBatch(tx, "H0000001_000000_001", "A", new Date());
    }

    private int insertBatch(TransactionTemplate tx, String claimFile, String status, Date written) {
        return tx.execute(state -> {
            BillActivity batch = new BillActivity();
            batch.setMonthCode("L");
            batch.setBatchCount(1);
            batch.setOhipFilename(claimFile);
            batch.setHtmlFilename(claimFile + ".html");
            batch.setProviderOhipNo("00001");
            batch.setGroupNo("0000");
            batch.setCreator("999998");
            batch.setUpdateDateTime(written);
            batch.setStatus(status);
            batch.setTotal("0.00");
            entityManager.persist(batch);
            return batch.getId();
        });
    }

    /** Moves the start of the batch's recorded uploads {@code ago} into the past, as if that much time had gone by. */
    private void startedAgo(TransactionTemplate tx, int id, Duration ago) {
        tx.executeWithoutResult(status -> {
            for (Property property : entityManager.createQuery("select p from Property p where p.name = :name",
                    Property.class).setParameter("name", "teleplan.unconfirmedSend." + id).getResultList()) {
                String attempt = property.getValue().substring(0, property.getValue().indexOf('@'));
                property.setValue(attempt + "@" + Instant.now().minus(ago).toEpochMilli());
            }
        });
    }

    private void delete(TransactionTemplate tx, int... ids) {
        var records = applicationContext.getAutowireCapableBeanFactory().createBean(TeleplanUnconfirmedSendDao.class);
        tx.executeWithoutResult(status -> {
            for (int id : ids) {
                records.delete(records.findByBatch(id).stream().map(TeleplanUnconfirmedSendDao.Row::id).toList());
                BillActivity batch = entityManager.find(BillActivity.class, id);
                if (batch != null) {
                    entityManager.remove(batch);
                }
            }
        });
    }

    private BillActivity stored(TransactionTemplate tx, int id) {
        return tx.execute(status -> entityManager.find(BillActivity.class, id));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("an accepted upload of a group's claim file marks every batch of that export sent, and no other")
    void shouldMarkEveryBatchOfTheExportSent_whenTheSharedClaimFileIsAccepted() {
        var tx = new TransactionTemplate(transactions);
        String file = "H0000001_000000_701";
        Date now = new Date();
        int first = insertBatch(tx, file, "A", now);
        int second = insertBatch(tx, file, "A", new Date(now.getTime() + 2_000L));
        int third = insertBatch(tx, file, "A", new Date(now.getTime() - 2_000L));
        // The same name a year earlier (legacy names omit the year), a deleted batch, and another file.
        int lastYear = insertBatch(tx, file, "A", new Date(now.getTime() - Duration.ofDays(365).toMillis()));
        int deleted = insertBatch(tx, file, "D", now);
        int otherFile = insertBatch(tx, "H0000001_000000_702", "A", now);
        var uploads = new AtomicInteger();
        try {
            assertThat(applicationContext.getBean(BillActivityDao.class)
                    .findSameExportClaimFileIds(stored(tx, second))).containsExactly(first, third);

            assertThat(newSender().sendOnce(second, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.SENT);

            assertThat(uploads).hasValue(1);
            Date sentDate = stored(tx, second).getSentDate();
            assertThat(sentDate).isNotNull();
            for (int id : new int[] {first, second, third}) {
                assertThat(stored(tx, id)).satisfies(batch -> {
                    assertThat(batch.getStatus()).isEqualTo("S");
                    assertThat(batch.getSentDate()).isEqualTo(sentDate);
                });
            }
            assertThat(stored(tx, lastYear).getStatus()).isEqualTo("A");
            assertThat(stored(tx, deleted).getStatus()).isEqualTo("D");
            assertThat(stored(tx, otherFile).getStatus()).isEqualTo("A");
            // Sending another batch of the export now finds the file sent.
            assertThat(newSender().sendOnce(first, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.ALREADY_SENT);
            assertThat(uploads).hasValue(1);
        } finally {
            delete(tx, first, second, third, lastYear, deleted, otherFile);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a Send of another batch naming the claim file while it uploads is refused at once")
    void shouldRefuseASendOfAnotherBatch_whileTheSharedClaimFileUploads() {
        var tx = new TransactionTemplate(transactions);
        String file = "H0000001_000000_703";
        Date now = new Date();
        int first = insertBatch(tx, file, "A", now);
        int second = insertBatch(tx, file, "A", now);
        var firstUploads = new AtomicInteger();
        var secondUploads = new AtomicInteger();
        try {
            // The second Send names a different batch of the same file.
            SendResult result = secondSendWhileFirstUploads(newSender(), first, second, firstUploads, null,
                    secondUploads);

            assertThat(result.outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);
            assertThat(firstUploads).hasValue(1);
            assertThat(secondUploads).hasValue(0);
            assertThat(stored(tx, second).getStatus()).isEqualTo("A");
        } finally {
            delete(tx, first, second);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("an unconfirmed upload of a group's claim file warns beside each batch and is sent again only once")
    void shouldWarnBesideEachBatchAndSendAgainOnce_whenTheSharedClaimFilesOutcomeIsUnknown() {
        var tx = new TransactionTemplate(transactions);
        String file = "H0000001_000000_704";
        Date now = new Date();
        int first = insertBatch(tx, file, "A", now);
        int second = insertBatch(tx, file, "A", now);
        var sender = newSender();
        var uploads = new AtomicInteger();
        try {
            assertThat(sender.sendOnce(first, null, () -> {
                uploads.incrementAndGet();
                return null;
            }).outcome()).isEqualTo(Outcome.OUTCOME_UNKNOWN);

            Map<Integer, UnconfirmedSend> warnings = sender.unconfirmedSends();
            assertThat(warnings.get(first)).isNotNull().isEqualTo(warnings.get(second));
            assertThat(warnings.get(second).ended()).isTrue();

            // The other batch's plain Send uploads nothing; its Send again uploads the file once and settles both.
            assertThat(sender.sendOnce(second, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.EARLIER_SEND_UNCONFIRMED);
            assertThat(sender.sendOnce(second, warnings.get(second).attempt(), () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.SENT);

            assertThat(uploads).hasValue(2);
            assertThat(stored(tx, first).getStatus()).isEqualTo("S");
            assertThat(stored(tx, second).getStatus()).isEqualTo("S");
            assertThat(sender.unconfirmedSends()).doesNotContainKeys(first, second);
        } finally {
            delete(tx, first, second);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("a batch whose claim file went with another batch of its export is found sent, not uploaded again")
    void shouldFindTheBatchSent_whenAnotherBatchOfItsExportWasSent() {
        var tx = new TransactionTemplate(transactions);
        String file = "H0000001_000000_705";
        Date now = new Date();
        int sent = insertBatch(tx, file, "A", now);
        int unsent = insertBatch(tx, file, "A", now);
        Date sentBefore = new Date(now.getTime() - 60_000L);
        tx.executeWithoutResult(status -> {
            BillActivity batch = entityManager.find(BillActivity.class, sent);
            batch.setStatus("S");
            batch.setSentDate(sentBefore);
        });
        var uploads = new AtomicInteger();
        try {
            assertThat(newSender().sendOnce(unsent, null, () -> {
                uploads.incrementAndGet();
                return reply("SUCCESS");
            }).outcome()).isEqualTo(Outcome.ALREADY_SENT);

            assertThat(uploads).hasValue(0);
            assertThat(stored(tx, unsent).getStatus()).isEqualTo("S");
            assertThat(stored(tx, unsent).getSentDate()).isCloseTo(sentBefore, 1_000L);
        } finally {
            delete(tx, sent, unsent);
        }
    }

    private static TeleplanResponse reply(String result) {
        TeleplanResponse response = mock(TeleplanResponse.class);
        when(response.getResult()).thenReturn(result);
        return response;
    }
}
