/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.EmailAttachment;
import io.github.carlos_emr.carlos.commn.model.EmailLog;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("EmailLogDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
class EmailLogDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private EmailLogDao emailLogDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should check 1,000 distinct email targets in two scalar reads without loading attachments")
    void shouldReadOnlyExistingIds_whenEmailTargetsSpanBatches() {
        List<String> statements = new ArrayList<>();
        StatementInspector inspector = sql -> {
            statements.add(sql.toLowerCase(Locale.ROOT));
            return sql;
        };
        try (Session session = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).withOptions()
                .statementInspector(inspector).openSession()) {
            EmailLogDaoImpl dao = new EmailLogDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            session.beginTransaction();
            try {
                int first = persistEmailWithAttachment(session, 1);
                int last = persistEmailWithAttachment(session, 2);
                EmailLog deleted = new EmailLog();
                deleted.setStatus(EmailLog.EmailStatus.SUCCESS);
                session.persist(deleted);
                session.remove(deleted);
                session.flush();
                session.clear();
                statements.clear();

                assertThat(dao.findExistingIds(null)).isEmpty();
                assertThat(dao.findExistingIds(List.of())).isEmpty();
                assertThat(statements).isEmpty();

                List<Integer> ids = new ArrayList<>();
                ids.add(first);
                ids.add(deleted.getId());
                IntStream.range(-997, 0).forEach(ids::add);
                ids.add(last);
                ids.add(first);
                ids.add(null);
                assertThat(dao.findExistingIds(ids)).containsExactlyInAnyOrder(first, last);
                assertThat(statements).hasSize(2).allSatisfy(sql ->
                        assertThat(sql).contains("from emaillog").doesNotContain("body", "attachment", "join"));
                assertThat(session.getStatistics().getEntityCount()).isZero();
            } finally {
                session.getTransaction().rollback();
            }
        }
    }

    private static int persistEmailWithAttachment(Session session, int documentId) {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.SUCCESS);
        log.setBody("Synthetic " + documentId);
        session.persist(log);
        String name = "synthetic-" + documentId + ".pdf";
        session.persist(new EmailAttachment(log, name, name, DocumentType.DOC, documentId));
        return log.getId();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldCompareCurrentRecipients_underTheOutboxLock(boolean changed) {
        var patient = new io.github.carlos_emr.carlos.commn.model.Demographic();
        patient.setFirstName("Synthetic");
        patient.setLastName("Patient");
        patient.setSex("F");
        patient.setPrefName("");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setEmail("first@example.com;second@example.com");
        entityManager.persist(patient);
        entityManager.flush();
        EmailLog log = new EmailLog();
        log.setDemographic(patient);
        log.setToEmail(new String[]{"first@example.com"});
        log.setStatus(EmailLog.EmailStatus.UNCONFIRMED);
        if (changed) {
            entityManager.createQuery("update Demographic d set d.email = :email where d.demographicNo = :patient")
                    .setParameter("email", "second@example.com")
                    .setParameter("patient", patient.getDemographicNo()).executeUpdate();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> emailLogDao.persistForCurrentRecipients(log))
                    .isInstanceOf(EmailLogDao.RecipientsChangedException.class);
            assertThat(log.getId()).isNull();
        } else {
            emailLogDao.persistForCurrentRecipients(log);
            assertThat(log.getId()).isNotNull();
        }
    }

    @Test
    @DisplayName("should reload a stored status even when the persistence context holds the previous status")
    void shouldReloadStatus_whenPersistenceContextIsStale() {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.FAILED);
        entityManager.persist(log);
        entityManager.flush();
        entityManager.createQuery("UPDATE EmailLog e SET e.status = :status WHERE e.id = :id")
                .setParameter("status", EmailLog.EmailStatus.RESOLVED).setParameter("id", log.getId()).executeUpdate();
        assertThat(log.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);

        assertThat(emailLogDao.findFresh(log.getId()).getStatus()).isEqualTo(EmailLog.EmailStatus.RESOLVED);
        assertThat(emailLogDao.findFresh(-1)).isNull();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should reload fresh status with one single-table locking read and without locking demographic")
    void shouldReloadFreshRow_viaSingleTableLockingReadWithoutUnlockedRefresh() {
        var newTransaction = new TransactionTemplate(transactionManager);
        newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setPrefName("");
        patient.setLastName("FAKE-FreshRead");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setEmail("fake.fresh@example.com");
        EmailLog seeded = new EmailLog();
        seeded.setDemographic(patient);
        seeded.setToEmail(new String[] {"fake.fresh@example.com"});
        seeded.setStatus(EmailLog.EmailStatus.FAILED);
        newTransaction.executeWithoutResult(status -> {
            entityManager.persist(patient);
            entityManager.persist(seeded);
        });

        List<String> statements = new ArrayList<>();
        StatementInspector inspector = sql -> {
            statements.add(sql);
            return sql;
        };
        try (Session session = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).withOptions()
                .statementInspector(inspector).openSession()) {
            EmailLogDaoImpl dao = new EmailLogDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            session.beginTransaction();
            EmailLog stale = session.find(EmailLog.class, seeded.getId());
            assertThat(stale.getStatus()).isEqualTo(EmailLog.EmailStatus.FAILED);
            session.createMutationQuery("UPDATE EmailLog e SET e.status = :status WHERE e.id = :id")
                    .setParameter("status", EmailLog.EmailStatus.RESOLVED)
                    .setParameter("id", seeded.getId())
                    .executeUpdate();
            statements.clear();

            EmailLog reloaded = dao.findFresh(seeded.getId());

            assertThat(reloaded).isNotNull();
            assertThat(reloaded.getStatus()).isEqualTo(EmailLog.EmailStatus.RESOLVED);
            session.getTransaction().rollback();
        } finally {
            newTransaction.executeWithoutResult(status -> {
                entityManager.remove(entityManager.find(EmailLog.class, seeded.getId()));
                entityManager.remove(entityManager.find(Demographic.class, patient.getDemographicNo()));
            });
        }

        List<String> emailLogSelects = statements.stream()
                .map(sql -> sql.toLowerCase(Locale.ROOT))
                .filter(sql -> sql.contains("from emaillog"))
                .toList();
        assertThat(emailLogSelects).hasSize(1);
        assertThat(emailLogSelects.get(0)).doesNotContain("join");
        assertThat(emailLogSelects.get(0))
                .matches(sql -> sql.contains("for update") || sql.contains("for share") || sql.contains("lock in share mode"));
        assertThat(statements.stream()
                .map(sql -> sql.toLowerCase(Locale.ROOT))
                .filter(sql -> sql.contains("from demographic")))
                .noneMatch(sql -> sql.contains("for update") || sql.contains("for share") || sql.contains("lock in share mode"));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should lock only demographic without joining provider or demographic_merged when persisting outbox entry")
    void shouldLockOnlyDemographicTable_whenPersistingForCurrentRecipients() {
        var newTransaction = new TransactionTemplate(transactionManager);
        newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setPrefName("");
        patient.setLastName("FAKE-OutboxLock");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        patient.setEmail("fake.outbox@example.com");
        newTransaction.executeWithoutResult(status -> entityManager.persist(patient));

        List<String> statements = new ArrayList<>();
        StatementInspector inspector = sql -> {
            statements.add(sql);
            return sql;
        };
        try (Session session = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).withOptions()
                .statementInspector(inspector).openSession()) {
            EmailLogDaoImpl dao = new EmailLogDaoImpl();
            ReflectionTestUtils.setField(dao, "entityManager", session);
            session.beginTransaction();
            EmailLog log = new EmailLog();
            log.setDemographic(patient);
            log.setToEmail(new String[] {"fake.outbox@example.com"});
            log.setStatus(EmailLog.EmailStatus.UNCONFIRMED);

            dao.persistForCurrentRecipients(log);

            assertThat(log.getId()).isNotNull();
            session.getTransaction().rollback();
        } finally {
            newTransaction.executeWithoutResult(status ->
                    entityManager.remove(entityManager.find(Demographic.class, patient.getDemographicNo())));
        }

        List<String> lockingReads = statements.stream()
                .map(sql -> sql.toLowerCase(Locale.ROOT))
                .filter(sql -> sql.contains("for update"))
                .toList();
        assertThat(lockingReads).hasSize(1);
        assertThat(lockingReads.get(0))
                .contains("from demographic")
                .doesNotContain("join")
                .doesNotContain("provider")
                .doesNotContain("demographic_merged");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should return the stored email while another user's save holds the patient's row")
    void shouldReturnStoredEmail_whileThePatientRowIsLocked() throws Exception {
        var newTransaction = new TransactionTemplate(transactionManager);
        newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        var patient = new Demographic();
        patient.setFirstName("FAKE");
        patient.setPrefName("");
        patient.setLastName("FAKE-Locked");
        patient.setSex("F");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("01");
        EmailLog log = new EmailLog();
        log.setDemographic(patient);
        log.setStatus(EmailLog.EmailStatus.RESOLVED);
        newTransaction.executeWithoutResult(status -> {
            entityManager.persist(patient);
            entityManager.persist(log);
        });
        try (var reader = Executors.newSingleThreadExecutor()) {
            newTransaction.executeWithoutResult(status -> {
                entityManager.createQuery("UPDATE Demographic d SET d.lastName = 'FAKE-Saving' WHERE d.demographicNo = :id")
                        .setParameter("id", patient.getDemographicNo()).executeUpdate();
                assertThat(reader.submit(() -> emailLogDao.findFresh(log.getId())))
                        .succeedsWithin(Duration.ofSeconds(30))
                        .extracting(EmailLog::getStatus).isEqualTo(EmailLog.EmailStatus.RESOLVED);
            });
        } finally {
            newTransaction.executeWithoutResult(status -> {
                entityManager.remove(entityManager.find(EmailLog.class, log.getId()));
                entityManager.remove(entityManager.find(Demographic.class, patient.getDemographicNo()));
            });
        }
    }

    @Test
    @DisplayName("should preserve the stored send time when resolution receives an older snapshot")
    void shouldPreserveStoredSendTime_whenResolutionSnapshotIsStale() {
        Date originalTime = new Date(1760000000000L);
        Date latestTime = new Date(originalTime.getTime() + 60000);
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.FAILED);
        log.setTimestamp(originalTime);
        log.setErrorMessage("FAKE delivery failure");
        entityManager.persist(log);
        entityManager.flush();
        // A transport failure records its time after the resolver loaded the log.
        entityManager.createQuery("UPDATE EmailLog e SET e.timestamp = :ts WHERE e.id = :id")
                .setParameter("ts", latestTime).setParameter("id", log.getId()).executeUpdate();

        assertThat(emailLogDao.updateEmailStatus(log.getId(), EmailLog.EmailStatus.RESOLVED, null, originalTime))
                .isEqualTo(1);
        entityManager.clear();

        EmailLog stored = entityManager.find(EmailLog.class, log.getId());
        assertThat(stored.getStatus()).isEqualTo(EmailLog.EmailStatus.RESOLVED);
        assertThat(stored.getErrorMessage()).isNull();
        assertThat(stored.getTimestamp().getTime()).isEqualTo(latestTime.getTime());
    }

    @ParameterizedTest
    @EnumSource(EmailLog.EmailStatus.class)
    @DisplayName("should resolve only failed rows and unconfirmed rows that have waited, preserving their send time")
    void shouldResolveOnlyReviewableRows_preservingSendTime(EmailLog.EmailStatus initialStatus) {
        boolean reviewable = initialStatus == EmailLog.EmailStatus.FAILED
                || initialStatus == EmailLog.EmailStatus.UNCONFIRMED;
        EmailLog log = new EmailLog();
        log.setStatus(initialStatus);
        log.setErrorMessage("FAKE original message");
        Date timestamp = new Date(1760000000000L);
        log.setTimestamp(timestamp);
        entityManager.persist(log);
        entityManager.flush();
        entityManager.clear();

        int updated = emailLogDao.updateEmailStatus(log.getId(), EmailLog.EmailStatus.RESOLVED, null, timestamp);
        entityManager.clear();

        EmailLog stored = entityManager.find(EmailLog.class, log.getId());
        assertThat(updated).isEqualTo(reviewable ? 1 : 0);
        assertThat(stored.getStatus()).isEqualTo(reviewable ? EmailLog.EmailStatus.RESOLVED : initialStatus);
        assertThat(stored.getErrorMessage()).isEqualTo(reviewable ? null : "FAKE original message");
        assertThat(stored.getTimestamp().getTime()).isEqualTo(timestamp.getTime());
    }

    @ParameterizedTest(name = "{0} minutes old")
    @CsvSource({"14, 0", "16, 1"})
    @DisplayName("should not resolve an unconfirmed row that may still be on its way to the mail server")
    void shouldResolveUnconfirmedRow_onlyAfterFifteenMinutes(int minutes, int expected) {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.UNCONFIRMED);
        log.setTimestamp(new Date(System.currentTimeMillis() - minutes * 60_000L));
        entityManager.persist(log);
        entityManager.flush();

        assertThat(emailLogDao.updateEmailStatus(log.getId(), EmailLog.EmailStatus.RESOLVED, null, null))
                .isEqualTo(expected);
        entityManager.clear();
        assertThat(entityManager.find(EmailLog.class, log.getId()).getStatus()).isEqualTo(
                expected == 1 ? EmailLog.EmailStatus.RESOLVED : EmailLog.EmailStatus.UNCONFIRMED);
    }

    @ParameterizedTest
    @EnumSource(value = EmailLog.EmailStatus.class, names = {"SUCCESS", "FAILED"})
    @DisplayName("should record the supplied send time for actual transport outcomes")
    void shouldRecordSendTime_whenTransportOutcomeChanges(EmailLog.EmailStatus status) {
        EmailLog log = new EmailLog();
        log.setStatus(EmailLog.EmailStatus.FAILED);
        log.setTimestamp(new Date(1760000000000L));
        entityManager.persist(log);
        entityManager.flush();
        Date latestTime = new Date(1760000060000L);

        assertThat(emailLogDao.updateEmailStatus(log.getId(), status, "FAKE transport result", latestTime)).isEqualTo(1);
        entityManager.clear();

        EmailLog stored = entityManager.find(EmailLog.class, log.getId());
        assertThat(stored.getStatus()).isEqualTo(status);
        assertThat(stored.getTimestamp().getTime()).isEqualTo(latestTime.getTime());
    }

    @Test
    @DisplayName("should include logs with null optional associations")
    void shouldIncludeLogs_whenOptionalAssociationsAreNull() {
        Date timestamp = new Date();
        EmailLog log = new EmailLog();
        log.setFromEmail("smoke.sender@example.org");
        log.setToEmail(new String[] {"smoke.recipient@example.org"});
        log.setSubject("Null association regression");
        log.setBody("Body");
        log.setStatus(EmailLog.EmailStatus.SUCCESS);
        log.setTimestamp(timestamp);

        entityManager.persist(log);
        entityManager.flush();
        entityManager.clear();

        List<EmailLog> result = emailLogDao.getEmailStatusByDateDemographicSenderStatus(
                timestamp, timestamp, null, "smoke.sender@example.org", EmailLog.EmailStatus.SUCCESS);

        assertThat(result).extracting(EmailLog::getId).contains(log.getId());

        List<EmailLog> demographicFiltered = emailLogDao.getEmailStatusByDateDemographicSenderStatus(
                timestamp, timestamp, 999999, "smoke.sender@example.org", EmailLog.EmailStatus.SUCCESS);

        assertThat(demographicFiltered).extracting(EmailLog::getId).doesNotContain(log.getId());
    }

    @Test
    @DisplayName("should list the emails of every sender in every state when neither is chosen")
    void shouldFindEveryEmail_withoutAChosenSenderAndState() {
        EmailLog log = new EmailLog();
        log.setFromEmail("smoke.sender@example.org");
        log.setStatus(EmailLog.EmailStatus.FAILED);
        log.setTimestamp(new Date());
        entityManager.persist(log);
        entityManager.flush();

        assertThat(emailLogDao.getEmailStatusByDateDemographicSenderStatus(
                log.getTimestamp(), log.getTimestamp(), null, "", null))
                .extracting(EmailLog::getId).contains(log.getId());
    }
}
