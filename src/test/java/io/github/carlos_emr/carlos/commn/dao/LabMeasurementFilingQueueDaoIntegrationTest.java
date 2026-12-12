/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import io.github.carlos_emr.carlos.temporal.TemporalRehearsal;
import org.mockito.Mockito;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.PendingLabMeasurementFiling;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Integration tests for {@link LabMeasurementFilingQueueDao} covering the durable queue table
 * introduced by {@code V1.0.59.62__queue_lab_measurement_filing.sql} (#6391/#6422).
 *
 * <p>Exercises native {@code INSERT ... ON DUPLICATE KEY UPDATE}, rollback restoration of completed
 * rows, missing-report pruning, deferral windows, and {@code MANDATORY} transaction enforcement on
 * both H2 and physical MariaDB Flyway schemas.</p>
 *
 * @since 2026-12-03
 */
@Tag("integration")
@Tag("dao")
@Tag("lab")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class LabMeasurementFilingQueueDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private LabMeasurementFilingQueueDao queueDao;

    @Autowired
    private Hl7TextMessageDao messageDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final java.util.List<Integer> createdLabIds = new java.util.ArrayList<>();

    @AfterEach
    void cleanUpCommittedRows() {
        if (createdLabIds.isEmpty()) {
            return;
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            entityManager.createQuery("delete from PendingLabMeasurementFiling p where p.labNo in :labs")
                    .setParameter("labs", createdLabIds)
                    .executeUpdate();
            entityManager.createQuery("delete from Hl7TextInfo h where h.labNumber in :labs")
                    .setParameter("labs", createdLabIds)
                    .executeUpdate();
            entityManager.createQuery("delete from Hl7TextMessage m where m.id in :labs")
                    .setParameter("labs", createdLabIds)
                    .executeUpdate();
        });
        createdLabIds.clear();
    }

    private int createCommittedLabMessage() {
        Integer labId = new TransactionTemplate(transactionManager).execute(status -> {
            Hl7TextMessage message = new Hl7TextMessage();
            message.setFileUploadCheckId(0);
            message.setBase64EncodedeMessage("TVNIfF5+XCZ8RkFLRQ==");
            message.setType("HL7");
            message.setServiceName("FAKE-QUEUE-TEST");
            messageDao.persist(message);
            entityManager.flush();
            return message.getId();
        });
        assertThat(labId).isNotNull().isPositive();
        createdLabIds.add(labId);
        return labId;
    }

    private void createCommittedLabInfo(int labId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            Hl7TextInfo info = new Hl7TextInfo();
            info.setLabNumber(labId);
            info.setAccessionNumber("ACC-Q-" + labId);
            info.setFirstName("FAKE");
            info.setLastName("QUEUE");
            info.setObrDate("2026-12-03 10:00:00");
            info.setReportStatus("F");
            info.setFinalResultCount(0);
            hibernateTemplate.save(info);
            hibernateTemplate.flush();
        });
    }

    @Test
    void shouldUpsertPatientAndResetDeferral_whenReenqueueingExistingLab() {
        int labId = createCommittedLabMessage();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant retryAt = now.plusSeconds(300);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            queueDao.enqueue(labId, 1001);
            assertThat(queueDao.deferAfterFailure(labId, 1001, now, retryAt)).isTrue();
            // Wrong patient must not defer the existing queue entry.
            assertThat(queueDao.deferAfterFailure(labId, 9999, now.plusSeconds(400), retryAt.plusSeconds(400)))
                    .isFalse();
        });

        List<PendingLabMeasurementFiling> deferredBeforeRetry = queueDao.pendingAfter(labId - 1, retryAt.minusSeconds(1), 20);
        assertThat(deferredBeforeRetry).extracting(PendingLabMeasurementFiling::getId).doesNotContain(labId);

        List<PendingLabMeasurementFiling> dueAtOriginalRetry = queueDao.pendingAfter(labId - 1, retryAt, 20);
        assertThat(dueAtOriginalRetry).extracting(PendingLabMeasurementFiling::getId).contains(labId);

        // Re-enqueueing with a new patient match updates patient_no and clears next_attempt_at.
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> queueDao.enqueue(labId, 2002));

        List<PendingLabMeasurementFiling> due = queueDao.pendingAfter(labId - 1, now, 20);
        assertThat(due).filteredOn(entry -> labId == entry.getId())
                .singleElement()
                .extracting(PendingLabMeasurementFiling::getPatient)
                .isEqualTo(2002);
    }

    @Test
    void shouldStoreZeroSentinelForNullPatient_andCompleteOnlyMatchingPatient() {
        int labId = createCommittedLabMessage();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> queueDao.enqueue(labId, null));

        PendingLabMeasurementFiling loaded = queueDao.find(labId);
        assertThat(loaded).isNotNull();
        assertThat(loaded.getPatient()).isNull();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(queueDao.complete(labId, 555)).isFalse();
            assertThat(queueDao.complete(labId, null)).isTrue();
            assertThat(queueDao.complete(labId, null)).isFalse();
        });

        assertThat(queueDao.find(labId)).isNull();
    }

    @Test
    void shouldRestoreCompletedEntry_whenFilingTransactionRollsBack() {
        int labId = createCommittedLabMessage();

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> queueDao.enqueue(labId, 3003));

        assertThatThrownBy(() -> new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(queueDao.complete(labId, 3003)).isTrue();
            throw new IllegalStateException("simulated filing failure");
        })).isInstanceOf(IllegalStateException.class);

        PendingLabMeasurementFiling restored = queueDao.find(labId);
        assertThat(restored).isNotNull();
        assertThat(restored.getPatient()).isEqualTo(3003);
    }

    @Test
    void shouldDiscardPendingRow_onlyWhenReportInfoIsMissing() {
        int withInfo = createCommittedLabMessage();
        int withoutInfo = createCommittedLabMessage();
        createCommittedLabInfo(withInfo);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            queueDao.enqueue(withInfo, 4001);
            queueDao.enqueue(withoutInfo, 4002);

            assertThat(queueDao.discardIfReportInfoMissing(withInfo, 4001)).isFalse();
            assertThat(queueDao.discardIfReportInfoMissing(withoutInfo, 9999)).isFalse();
            assertThat(queueDao.discardIfReportInfoMissing(withoutInfo, 4002)).isTrue();
        });

        assertThat(queueDao.find(withInfo)).isNotNull();
        assertThat(queueDao.find(withoutInfo)).isNull();
    }

    @Test
    void shouldPageDueEntriesInOrder_andReportHighestQueuedLabNo() {
        int first = createCommittedLabMessage();
        int second = createCommittedLabMessage();
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            queueDao.enqueue(first, 5001);
            queueDao.enqueue(second, 5002);
        });

        assertThat(queueDao.highestQueuedLabNo()).isGreaterThanOrEqualTo(second);
        List<PendingLabMeasurementFiling> page = queueDao.pendingAfter(first - 1, now, 100);
        assertThat(page).extracting(PendingLabMeasurementFiling::getId)
                .containsSubsequence(first, second);
    }

    @Test
    void shouldRejectQueueMutations_whenNoTransactionIsActive() {
        assertThatThrownBy(() -> queueDao.enqueue(1, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> queueDao.complete(1, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> queueDao.discardIfReportInfoMissing(1, 1))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThatThrownBy(() -> queueDao.deferAfterFailure(1, 1, Instant.now(), Instant.now().plusSeconds(60)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void shouldBorrowTheExistingTransactionalConnectionForRehearsalEvidence() throws Exception {
        var settings = Mockito.mock(TemporalRehearsal.class);
        var used = new java.util.concurrent.atomic.AtomicReference<java.sql.Connection>();
        Mockito.doAnswer(invocation -> {
            used.set(invocation.getArgument(0));
            return null;
        }).when(settings).requireDatabase(Mockito.any());
        try (var configuration = Mockito.mockStatic(TemporalRehearsal.class)) {
            configuration.when(TemporalRehearsal::configured).thenReturn(settings);
            assertThatThrownBy(() -> queueDao.rehearsal(dao -> true))
                    .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                var session = entityManager.unwrap(org.hibernate.Session.class);
                var connection = session.doReturningWork(lease -> lease);
                boolean sameLease = queueDao.rehearsal(dao -> used.get() == connection && !connection.getAutoCommit());
                assertThat(sameLease).isTrue();
                status.setRollbackOnly();
            });
        }
    }
}
