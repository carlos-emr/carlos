/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * DAO and physical-MariaDB-qualified integration coverage for {@link MeasurementDao#findForDeduplication}
 * and {@link MeasurementManagerImpl#addMeasurementUnlessStored}.
 *
 * <p>Named {@code *DaoIntegrationTest} and extending {@link CarlosTestBase} ({@code @Tag("spring-context")})
 * so CI runs this suite on both H2 and physical MariaDB 11.8 ({@code utf8mb4_general_ci},
 * {@code REPEATABLE READ}).</p>
 *
 * @since 2026-11-28
 */
@DisplayName("Measurement deduplication DAO & MariaDB concurrency integration tests")
@Tag("integration")
@Tag("dao")
@Tag("measurement")
@Tag("create")
@Isolated
class MeasurementDeduplicationDaoIntegrationTest extends CarlosTestBase {

    private static final String SHARED_PROVIDER_NO = "999997";
    private static final long OBSERVED_MILLIS = 1_770_000_000_000L;

    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private OscarLogDao oscarLogDao;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private TransactionTemplate transactionTemplate;
    private Object priorOscarLogDao;
    private boolean isH2Database;
    private boolean insertedSharedProvider;
    private Integer patientANo;
    private Integer patientBNo;

    @BeforeEach
    void setUpCommittedPatientsSharingProvider() throws Exception {
        priorOscarLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", oscarLogDao);
        isH2Database = applyH2LockTimeoutAcrossPool(dataSource, 10_000);
        transactionTemplate = new TransactionTemplate(transactionManager);
        transactionTemplate.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        transactionTemplate.executeWithoutResult(status -> {
            JdbcTemplate jdbc = new JdbcTemplate(dataSource);
            Integer existingProviders = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM provider WHERE provider_no = ?",
                    Integer.class,
                    SHARED_PROVIDER_NO);
            if (existingProviders == null || existingProviders == 0) {
                jdbc.update(
                        "INSERT INTO provider (provider_no, last_name, first_name, provider_type, specialty, sex, status, lastUpdateDate)"
                                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                        SHARED_PROVIDER_NO,
                        "FAKE-SharedMrp",
                        "FAKE-Doctor",
                        "doctor",
                        "",
                        "U",
                        "1",
                        new Timestamp(OBSERVED_MILLIS));
                insertedSharedProvider = true;
            }
            patientANo = persistPatient("FAKE-DedupA");
            patientBNo = persistPatient("FAKE-DedupB");
        });
    }

    @AfterEach
    void cleanUpCommittedFixtures() throws Exception {
        try {
            if (transactionTemplate != null) {
                transactionTemplate.executeWithoutResult(status -> {
                    JdbcTemplate jdbc = new JdbcTemplate(dataSource);
                    for (Integer demoNo : new Integer[] { patientANo, patientBNo }) {
                        if (demoNo != null) {
                            jdbc.update("DELETE FROM measurements WHERE demographicNo = ?", demoNo);
                            jdbc.update("DELETE FROM log WHERE demographic_no = ?", demoNo);
                            jdbc.update("DELETE FROM demographic WHERE demographic_no = ?", demoNo);
                        }
                    }
                    if (insertedSharedProvider) {
                        jdbc.update("DELETE FROM provider WHERE provider_no = ?", SHARED_PROVIDER_NO);
                    }
                });
            }
        } finally {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", priorOscarLogDao);
            if (isH2Database) {
                applyH2LockTimeoutAcrossPool(dataSource, 2_000);
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should serialize a lab ownership change with the retry that matched the reading")
    void shouldBlockReassignment_untilTheMatchingRetryCommits() throws Exception {
        Measurement chartA = newReading(patientANo, "BP", "120/80", "sitting position", "rematch", new Date(OBSERVED_MILLIS));
        transactionTemplate.executeWithoutResult(status -> measurementDao.persist(chartA));
        CountDownLatch matched = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<?> reading = executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                assertThat(measurementDao.findForDeduplication(chartA)).extracting(Measurement::getId)
                        .containsExactly(chartA.getId());
                matched.countDown();
                try {
                    assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(error);
                }
            }));
            assertThat(matched.await(10, TimeUnit.SECONDS)).isTrue();
            // A Future timeout alone does not establish that the database saw the UPDATE.
            // Bound the wait on the second connection and require a database lock timeout.
            try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
                String timeout = isH2Database ? "SET LOCK_TIMEOUT " : "SET SESSION innodb_lock_wait_timeout = ";
                int previous;
                try (var result = statement.executeQuery(isH2Database
                        ? "CALL LOCK_TIMEOUT()" : "SELECT @@session.innodb_lock_wait_timeout")) {
                    assertThat(result.next()).isTrue();
                    previous = result.getInt(1);
                }
                try (var move = connection.prepareStatement("UPDATE measurements SET demographicNo = ? WHERE id = ?")) {
                    statement.execute(timeout + (isH2Database ? 500 : 1));
                    move.setInt(1, patientBNo);
                    move.setInt(2, chartA.getId());
                    assertThatThrownBy(move::executeUpdate).isInstanceOfSatisfying(java.sql.SQLException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo(isH2Database ? 50200 : 1205));
                } finally {
                    statement.execute(timeout + previous);
                }
            } finally {
                release.countDown();
            }
            reading.get(10, TimeUnit.SECONDS);
            assertThat(new JdbcTemplate(dataSource).update(
                    "UPDATE measurements SET demographicNo = ? WHERE id = ?", patientBNo, chartA.getId())).isEqualTo(1);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should reject REPEATABLE_READ, READ_UNCOMMITTED, and read-only outer transactions without mutating caller entity")
    void shouldRejectRepeatableReadAndOrderAscending_inFindForDeduplication() {
        Date observed = new Date(OBSERVED_MILLIS);
        List<Integer> insertedIds = transactionTemplate.execute(status -> {
            Measurement first = newReading(patientANo, "BP", "120/80", "sitting position", "dup-order", observed);
            Measurement second = newReading(patientANo, "BP", "120/80", "sitting position", "dup-order", observed);
            measurementDao.persist(first);
            measurementDao.persist(second);
            entityManager.flush();
            return List.of(first.getId(), second.getId());
        });

        List<Measurement> ordered = transactionTemplate.execute(status -> measurementDao.findForDeduplication(
                newReading(patientANo, "BP", "120/80", "sitting position", "dup-order", observed)));
        assertThat(ordered).extracting(Measurement::getId).containsExactlyElementsOf(insertedIds);

        MeasurementManager manager = transactionalManager(measurementDao, demographicDao);

        for (int badIsolation : new int[] {
                org.springframework.transaction.TransactionDefinition.ISOLATION_REPEATABLE_READ,
                org.springframework.transaction.TransactionDefinition.ISOLATION_READ_UNCOMMITTED }) {
            TransactionTemplate badTx = new TransactionTemplate(transactionManager);
            badTx.setIsolationLevel(badIsolation);

            Measurement lookupProbe = newReading(patientANo, "BP", "120/80", "sitting position", "dup-order", observed);
            assertThatThrownBy(() -> badTx.execute(status -> measurementDao.findForDeduplication(lookupProbe)))
                    .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class)
                    .hasMessageContaining("READ_COMMITTED");

            Measurement unmutated = newReading(patientANo, "BP", "120/80", null, "dup-order", new Date(OBSERVED_MILLIS + 456L));
            unmutated.setProviderNo(null);
            var caller = loggedInProvider();
            assertThatThrownBy(() -> badTx.execute(status -> manager.addMeasurementUnlessStored(caller, unmutated)))
                    .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class)
                    .hasMessageContaining("READ_COMMITTED");
            assertThat(unmutated.getProviderNo()).isNull();
            assertThat(unmutated.getMeasuringInstruction()).isNull();
            assertThat(unmutated.getDateObserved().getTime()).isEqualTo(OBSERVED_MILLIS + 456L);
        }

        TransactionTemplate readOnlyTx = new TransactionTemplate(transactionManager);
        readOnlyTx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        readOnlyTx.setReadOnly(true);
        var readOnlyCaller = loggedInProvider();
        Measurement readOnlyProbe = newReading(patientANo, "BP", "120/80", "sitting position", "dup-order", observed);
        assertThatThrownBy(() -> readOnlyTx.execute(
                status -> manager.addMeasurementUnlessStored(readOnlyCaller, readOnlyProbe)))
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class)
                .hasMessageContaining("read-write");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should emit explicit IS NULL predicates in findForDeduplication rather than matching non-null rows")
    void shouldMatchOnlyNullOptionalColumns_whenCandidateCommentsOrDateObservedAreNull() {
        Date observed = new Date(OBSERVED_MILLIS);
        Integer nullRowId = transactionTemplate.execute(status -> {
            Measurement withValues = newReading(patientANo, "BP", "120/80", "sitting position", "noted", observed);
            Measurement withNulls = newReading(patientANo, "BP", "120/80", "sitting position", null, null);
            measurementDao.persist(withValues);
            measurementDao.persist(withNulls);
            entityManager.flush();
            return withNulls.getId();
        });

        List<Measurement> matchedNulls = transactionTemplate.execute(status -> {
            Measurement probe = newReading(patientANo, "BP", "120/80", "sitting position", null, null);
            return measurementDao.findForDeduplication(probe);
        });

        assertThat(matchedNulls)
                .extracting(Measurement::getId)
                .containsExactly(nullRowId);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should distinguish case and trailing spaces under utf8mb4_general_ci while deduplicating exact retries")
    void shouldDistinguishCaseAndTrailingSpaces_whileDeduplicatingExactRetry() {
        MeasurementManager manager = transactionalManager(measurementDao, demographicDao);
        Date observed = new Date(OBSERVED_MILLIS);

        Measurement lower = manager.addMeasurementUnlessStored(
                loggedInProvider(), newReading(patientANo, "BP", "122/80", "sitting position", "dose 1 mg", observed));
        Measurement mixedCase = manager.addMeasurementUnlessStored(
                loggedInProvider(), newReading(patientANo, "BP", "122/80", "sitting position", "dose 1 Mg", observed));
        Measurement trailingSpace = manager.addMeasurementUnlessStored(
                loggedInProvider(), newReading(patientANo, "BP", "122/80", "sitting position", "dose 1 mg ", observed));
        Measurement retryLower = manager.addMeasurementUnlessStored(
                loggedInProvider(), newReading(patientANo, "BP", "122/80", "sitting position", "dose 1 mg", observed));

        assertThat(List.of(lower.getId(), mixedCase.getId(), trailingSpace.getId()))
                .doesNotHaveDuplicates();
        assertThat(retryLower.getId()).isEqualTo(lower.getId());

        List<Measurement> stored = transactionTemplate.execute(
                status -> measurementDao.findByType(patientANo, List.of("BP")));
        assertThat(stored)
                .extracting(Measurement::getComments)
                .containsExactlyInAnyOrder("dose 1 mg", "dose 1 Mg", "dose 1 mg ");
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should not block writes for another patient sharing the same MRP provider while patient A lock is held")
    void shouldAllowConcurrentWriteForDifferentPatient_whenBothShareSameMrpProvider() throws Exception {
        CountDownLatch patientAHoldingLock = new CountDownLatch(1);
        CountDownLatch releasePatientA = new CountDownLatch(1);
        AtomicInteger lookupCalls = new AtomicInteger();

        MeasurementDao coordinatedMeasurementDao = (MeasurementDao) Proxy.newProxyInstance(
                MeasurementDao.class.getClassLoader(),
                new Class<?>[] { MeasurementDao.class },
                (proxy, method, args) -> {
                    if ("findForDeduplication".equals(method.getName()) && args != null && args.length == 1
                            && lookupCalls.incrementAndGet() == 1) {
                        patientAHoldingLock.countDown();
                        if (!releasePatientA.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException("Timed out waiting to release patient A worker");
                        }
                    }
                    return invokeTarget(measurementDao, method, args);
                });

        MeasurementManager manager = transactionalManager(coordinatedMeasurementDao, demographicDao);
        Date observed = new Date(OBSERVED_MILLIS);

        try (var executor = Executors.newFixedThreadPool(2)) {
            try {
                Future<Measurement> firstPatientWrite = executor.submit(() -> manager.addMeasurementUnlessStored(
                        loggedInProvider(),
                        newReading(patientANo, "BP", "122/80", "sitting position", "patient A", observed)));
                assertThat(patientAHoldingLock.await(10, TimeUnit.SECONDS)).isTrue();

                // If demographic locking joined and X-locked the shared MRP provider row, patient B would block here.
                Future<Measurement> secondPatientWrite = executor.submit(() -> manager.addMeasurementUnlessStored(
                        loggedInProvider(),
                        newReading(patientBNo, "BP", "118/76", "sitting position", "patient B", observed)));
                Measurement savedPatientB = secondPatientWrite.get(3, TimeUnit.SECONDS);
                assertThat(savedPatientB.getId()).isNotNull();
                assertThat(firstPatientWrite.isDone()).isFalse();

                releasePatientA.countDown();
                Measurement savedPatientA = firstPatientWrite.get(10, TimeUnit.SECONDS);
                assertThat(savedPatientA.getId()).isNotNull();
            } finally {
                releasePatientA.countDown();
            }
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should see row committed after outer READ_COMMITTED transaction already executed an earlier query")
    void shouldDeduplicateAgainstRowCommittedConcurrently_whenOuterTransactionAlreadyExecutedQuery() throws Exception {
        MeasurementManager manager = transactionalManager(measurementDao, demographicDao);
        Date observed = new Date(OBSERVED_MILLIS);
        CountDownLatch firstQueryRan = new CountDownLatch(1);
        CountDownLatch concurrentCommitted = new CountDownLatch(1);
        TransactionTemplate readCommittedTx = new TransactionTemplate(transactionManager);
        readCommittedTx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<Measurement> outerTxResult = executor.submit(() -> readCommittedTx.execute(status -> {
                // Execute an initial SELECT in the transaction before T2 inserts and commits.
                assertThat(measurementDao.findByType(patientANo, List.of("BP"))).isEmpty();
                firstQueryRan.countDown();
                try {
                    if (!concurrentCommitted.await(10, TimeUnit.SECONDS)) {
                        throw new IllegalStateException("Timed out waiting for concurrent commit");
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return manager.addMeasurementUnlessStored(
                        loggedInProvider(),
                        newReading(patientANo, "BP", "125/82", "sitting position", "outer-snapshot", observed));
            }));

            Future<Measurement> concurrentCommitResult = executor.submit(() -> {
                assertThat(firstQueryRan.await(10, TimeUnit.SECONDS)).isTrue();
                Measurement committed = manager.addMeasurementUnlessStored(
                        loggedInProvider(),
                        newReading(patientANo, "BP", "125/82", "sitting position", "outer-snapshot", observed));
                concurrentCommitted.countDown();
                return committed;
            });

            Measurement first = concurrentCommitResult.get(10, TimeUnit.SECONDS);
            Measurement second = outerTxResult.get(10, TimeUnit.SECONDS);

            assertThat(second.getId()).isEqualTo(first.getId());
        }

        List<Measurement> stored = transactionTemplate.execute(
                status -> measurementDao.findByType(patientANo, List.of("BP")));
        assertThat(stored).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should roll back persisted measurement when audit log persistence throws")
    void shouldRollBackPersistedMeasurement_whenAuditLogPersistenceFails() {
        MeasurementManager manager = transactionalManager(measurementDao, demographicDao);
        Date observed = new Date(OBSERVED_MILLIS);
        Object previousLogDao = ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        OscarLogDao failingLogDao = (OscarLogDao) Proxy.newProxyInstance(
                OscarLogDao.class.getClassLoader(),
                new Class<?>[] { OscarLogDao.class },
                (proxy, method, args) -> {
                    if ("persist".equals(method.getName())) {
                        throw new IllegalStateException("Simulated audit log persistence failure");
                    }
                    throw new UnsupportedOperationException(method.getName());
                });

        ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", failingLogDao);
        try {
            var directCaller = loggedInProvider();
            Measurement directReading = newReading(patientANo, "BP", "130/84", "sitting position", "direct-add", observed);
            assertThatThrownBy(() -> manager.addMeasurement(directCaller, directReading))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Simulated audit log persistence failure");

            var idempotentCaller = loggedInProvider();
            Measurement idempotentReading = newReading(patientANo, "BP", "130/84", "sitting position", "idempotent-add", observed);
            assertThatThrownBy(() -> manager.addMeasurementUnlessStored(idempotentCaller, idempotentReading))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("Simulated audit log persistence failure");
        } finally {
            ReflectionTestUtils.setField(LogAction.class, "oscarLogDao", previousLogDao);
        }

        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM measurements WHERE demographicNo = ?",
                Integer.class,
                patientANo)).isZero();
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should reload reassigned L1-cached rows and omit concurrently vanished or re-reassigned rows without rollback")
    void shouldReloadStaleCacheAndOmitVanishedOrReassignedRows_inFindForDeduplication() {
        Date observed = new Date(OBSERVED_MILLIS);
        Integer rowId = transactionTemplate.execute(status -> {
            Measurement initial = newReading(patientANo, "BP", "124/82", "sitting position", "stale-l1", observed);
            measurementDao.persist(initial);
            entityManager.flush();
            return initial.getId();
        });

        // Case 1: L1 cache holds row under patientA, concurrent tx reassigns row to patientB -> detach+find reloads patientB.
        TransactionTemplate independentTx = new TransactionTemplate(transactionManager);
        independentTx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        independentTx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);

        Measurement reloaded = transactionTemplate.execute(status -> {
            Measurement cachedOld = entityManager.find(Measurement.class, rowId);
            assertThat(cachedOld.getDemographicId()).isEqualTo(patientANo);
            independentTx.executeWithoutResult(inner -> new JdbcTemplate(dataSource).update(
                    "UPDATE measurements SET demographicNo = ? WHERE id = ?", patientBNo, rowId));

            List<Measurement> found = measurementDao.findForDeduplication(
                    newReading(patientBNo, "BP", "124/82", "sitting position", "stale-l1", observed));
            assertThat(found).hasSize(1);
            assertThat(status.isRollbackOnly()).isFalse();
            return found.get(0);
        });
        assertThat(reloaded.getId()).isEqualTo(rowId);
        assertThat(reloaded.getDemographicId()).isEqualTo(patientBNo);

        // Case 2: Exercise MeasurementDaoImpl.findForDeduplication directly when a stale L1-cached row
        // either was reassigned again to another patient (reassignedRowId -> patientA != patientB) or
        // vanished completely before reload (deletedRowId -> null), verifying both omit the row and keep tx healthy.
        Integer reassignedRowId = transactionTemplate.execute(status -> {
            Measurement third = newReading(patientANo, "BP", "124/82", "sitting position", "reassigned-away", observed);
            measurementDao.persist(third);
            entityManager.flush();
            return third.getId();
        });
        independentTx.executeWithoutResult(inner -> new JdbcTemplate(dataSource).update(
                "DELETE FROM measurements WHERE id = ?", rowId));

        transactionTemplate.executeWithoutResult(status -> {
            Measurement vanishedStale = new Measurement(rowId);
            vanishedStale.setDemographicId(patientANo);
            Measurement reassignedStale = new Measurement(reassignedRowId);
            reassignedStale.setDemographicId(patientANo);

            @SuppressWarnings("unchecked")
            jakarta.persistence.TypedQuery<Measurement> queryProxy = (jakarta.persistence.TypedQuery<Measurement>) Proxy.newProxyInstance(
                    jakarta.persistence.TypedQuery.class.getClassLoader(),
                    new Class<?>[] { jakarta.persistence.TypedQuery.class },
                    (qp, qm, qargs) -> switch (qm.getName()) {
                        case "setParameter", "setLockMode" -> qp;
                        case "getResultList" -> List.of(vanishedStale, reassignedStale);
                        default -> throw new UnsupportedOperationException(qm.getName());
                    });
            EntityManager emProxy = (EntityManager) Proxy.newProxyInstance(
                    EntityManager.class.getClassLoader(),
                    new Class<?>[] { EntityManager.class },
                    (ep, em, eargs) -> "createQuery".equals(em.getName())
                            ? queryProxy
                            : invokeTarget(entityManager, em, eargs));
            MeasurementDaoImpl rawDao = new MeasurementDaoImpl();
            ReflectionTestUtils.setField(rawDao, "entityManager", emProxy);

            List<Measurement> verified = rawDao.findForDeduplication(
                    newReading(patientBNo, "BP", "124/82", "sitting position", "stale-l1", observed));
            assertThat(verified).isEmpty();
            assertThat(status.isRollbackOnly()).isFalse();
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should resolve database TimeZone outside transactions, via hibernate.jdbc.time_zone, and through non-unwrappable guarded JDBC proxies")
    void shouldResolveDatabaseTimeZone_acrossNonTransactionalHibernateAndGuardedConnections() throws Exception {
        // 0. Calling assertDeduplicationTransactionIsolation with no active transaction must fail closed:
        assertThatThrownBy(measurementDao::assertDeduplicationTransactionIsolation)
                .isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);

        // 1. Non-transactional probe path (Propagation.NOT_SUPPORTED -> factory.createEntityManager()):
        java.util.TimeZone nonTxZone = measurementDao.getDatabaseTimeZone();
        assertThat(nonTxZone).isNotNull();

        // 2. Active transaction path:
        java.util.TimeZone txZone = transactionTemplate.execute(status -> measurementDao.getDatabaseTimeZone());
        assertThat(txZone).isEqualTo(nonTxZone);

        // 3. hibernate.jdbc.time_zone configured as TimeZone, ZoneId, and String on EntityManagerFactory:
        for (Object rawTz : List.of(
                java.util.TimeZone.getTimeZone("Asia/Tokyo"),
                java.time.ZoneId.of("Europe/London"),
                "Australia/Sydney")) {
            jakarta.persistence.EntityManagerFactory emfProxy = (jakarta.persistence.EntityManagerFactory) Proxy.newProxyInstance(
                    jakarta.persistence.EntityManagerFactory.class.getClassLoader(),
                    new Class<?>[] { jakarta.persistence.EntityManagerFactory.class },
                    (p, m, a) -> "getProperties".equals(m.getName())
                            ? java.util.Map.of("hibernate.jdbc.time_zone", rawTz)
                            : null);
            EntityManager emWithFactory = (EntityManager) Proxy.newProxyInstance(
                    EntityManager.class.getClassLoader(),
                    new Class<?>[] { EntityManager.class },
                    (p, m, a) -> "getEntityManagerFactory".equals(m.getName()) ? emfProxy : null);
            MeasurementDaoImpl configuredDao = new MeasurementDaoImpl();
            ReflectionTestUtils.setField(configuredDao, "entityManager", emWithFactory);
            assertThat(configuredDao.getDatabaseTimeZone().toZoneId())
                    .isEqualTo(MeasurementDaoImpl.configuredHibernateTimeZone(
                            java.util.Map.of("hibernate.jdbc.time_zone", rawTz)).toZoneId());
        }
        assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(java.util.Map.of("hibernate.jdbc.time_zone", "Asia/Tokyo")))
                .isEqualTo(java.util.TimeZone.getTimeZone("Asia/Tokyo"));
        assertThat(MeasurementDaoImpl.configuredHibernateTimeZone(java.util.Map.of("hibernate.jdbc.time_zone", java.time.ZoneId.of("Europe/London"))))
                .isEqualTo(java.util.TimeZone.getTimeZone(java.time.ZoneId.of("Europe/London")));

        // 4. Pin JVM default timezone to UTC so all guarded-proxy fallback checks against America/Vancouver,
        //    +02:00, Etc/GMT+5, and America/Halifax are strictly non-vacuous on every runner timezone:
        java.util.TimeZone savedDefault = java.util.TimeZone.getDefault();
        try {
            java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("UTC"));

            // 4a. Guarded URLs generated by real Connector/J DatabaseMetaData.getURL() (Configuration.buildUrl):
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(nativeMariaDbMetaDataUrl(
                    "jdbc:mariadb://127.0.0.1:3306/carlos?user=carlos%prod&connectionTimeZone=+02:00&preserveInstants=true"), null)))
                    .isEqualTo(java.util.TimeZone.getTimeZone(java.time.ZoneId.of("+02:00").normalized()));
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(nativeMariaDbMetaDataUrl(
                    "jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=Etc/GMT+5&preserveInstants=true"), null)))
                    .isEqualTo(java.util.TimeZone.getTimeZone(java.time.ZoneId.of("Etc/GMT+5").normalized()));
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(compatibilityMetaDataUrl(
                    "jdbc:mysql://127.0.0.1:3306/carlos?serverTimezone=America%2FVancouver"), null)))
                    .isEqualTo(java.util.TimeZone.getTimeZone("America/Vancouver"));
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(compatibilityMetaDataUrl(
                    "jdbc:mysql://[::1]:3306/carlos?serverTimezone=America%2FVancouver"), null)))
                    .isEqualTo(java.util.TimeZone.getTimeZone("America/Vancouver"));
            for (String ipv6Url : List.of(
                    "jdbc:mariadb://[::1]:3306/carlos?connectionTimeZone=America/Toronto&preserveInstants=true",
                    "jdbc:mariadb://[::1]:3307/carlos?connectionTimeZone=America/Toronto&preserveInstants=true",
                    "jdbc:mariadb://[2001:db8::1]:3306/carlos?connectionTimeZone=America/Toronto&preserveInstants=true",
                    "jdbc:mariadb://address=(host=::1)(port=3306)/carlos?connectionTimeZone=America/Toronto&preserveInstants=true",
                    "jdbc:mariadb:sequential://[::1]:3306,[2001:db8::2]:3307/carlos?connectionTimeZone=America/Toronto&preserveInstants=true")) {
                String unbracketedMetaUrl = nativeMariaDbMetaDataUrl(ipv6Url);
                assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(unbracketedMetaUrl, null)))
                        .as("ipv6 metaUrl=%s", unbracketedMetaUrl)
                        .isEqualTo(java.util.TimeZone.getTimeZone("America/Toronto"));
            }
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(
                    "jdbc:mysql://127.0.0.1:3306/carlos?serverTimezone=America%2FVancouver", null)))
                    .isEqualTo(java.util.TimeZone.getTimeZone("America/Vancouver"));

            // 4b. preserveInstants=false (which Connector/J omits from DatabaseMetaData.getURL()), native MariaDB URLs
            //     omitting preserveInstants, omitted connectionTimeZone, LOCAL, and timezone=auto all use TimeZone.getDefault() (UTC):
            String compatPreserveFalseUrl = compatibilityMetaDataUrl(
                    "jdbc:mysql://127.0.0.1:3306/carlos?serverTimezone=America%2FVancouver&preserveInstants=false");
            assertThat(compatPreserveFalseUrl).doesNotContain("preserveInstants");
            for (String localUrl : List.of(
                    compatPreserveFalseUrl,
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=America/Vancouver&preserveInstants=false"),
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=America/Vancouver"),
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=SERVER"),
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?user=carlos%prod&preserveInstants=true"),
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=LOCAL&preserveInstants=true"),
                    nativeMariaDbMetaDataUrl("jdbc:mariadb://127.0.0.1:3306/carlos?timezone=auto&preserveInstants=true"),
                    "jdbc:mysql://127.0.0.1:3306/carlos?serverTimezone=America%2FVancouver&preserveInstants=false")) {
                assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(localUrl, null)))
                        .as("url=%s", localUrl)
                        .isEqualTo(java.util.TimeZone.getTimeZone("UTC"));
            }

            // 4c. connectionTimeZone=SERVER with preserveInstants=true queries SELECT @@session.time_zone, @@system_time_zone:
            assertThat(MeasurementDaoImpl.resolveJdbcTimeZone(guardedConnectionWithUrl(nativeMariaDbMetaDataUrl(
                    "jdbc:mariadb://127.0.0.1:3306/carlos?connectionTimeZone=SERVER&preserveInstants=true"), "America/Halifax")))
                    .isEqualTo(java.util.TimeZone.getTimeZone("America/Halifax"));
        } finally {
            java.util.TimeZone.setDefault(savedDefault);
        }
    }

    private static String compatibilityMetaDataUrl(String configuredUrl) throws java.sql.SQLException {
        var settings = io.github.carlos_emr.carlos.utility.MariaDbJdbcCompatibility.settings(
                configuredUrl, new java.util.Properties());
        var conf = org.mariadb.jdbc.Configuration.parse(settings.url(), settings.properties());
        return new org.mariadb.jdbc.DatabaseMetaData(null, conf).getURL();
    }

    private static String nativeMariaDbMetaDataUrl(String nativeUrl) throws java.sql.SQLException {
        return new org.mariadb.jdbc.DatabaseMetaData(null, org.mariadb.jdbc.Configuration.parse(nativeUrl)).getURL();
    }

    private static java.sql.Connection guardedConnectionWithUrl(String url, String serverSystemZone) {
        java.sql.DatabaseMetaData meta = (java.sql.DatabaseMetaData) Proxy.newProxyInstance(
                java.sql.DatabaseMetaData.class.getClassLoader(),
                new Class<?>[] { java.sql.DatabaseMetaData.class },
                (p, method, args) -> "getURL".equals(method.getName()) ? url : null);
        return (java.sql.Connection) Proxy.newProxyInstance(
                java.sql.Connection.class.getClassLoader(),
                new Class<?>[] { java.sql.Connection.class },
                (p, method, args) -> switch (method.getName()) {
                    case "isWrapperFor" -> Boolean.FALSE;
                    case "getMetaData" -> meta;
                    case "prepareStatement" -> {
                        if (serverSystemZone == null) {
                            throw new UnsupportedOperationException("Unexpected SQL query for URL " + url);
                        }
                        boolean[] rowRead = { false };
                        java.sql.ResultSet rs = (java.sql.ResultSet) Proxy.newProxyInstance(
                                java.sql.ResultSet.class.getClassLoader(),
                                new Class<?>[] { java.sql.ResultSet.class },
                                (rp, rm, ra) -> switch (rm.getName()) {
                                    case "next" -> {
                                        if (rowRead[0]) yield Boolean.FALSE;
                                        rowRead[0] = true;
                                        yield Boolean.TRUE;
                                    }
                                    case "getString" -> ((Integer) ra[0]) == 1 ? "SYSTEM" : serverSystemZone;
                                    case "close" -> null;
                                    default -> null;
                                });
                        yield Proxy.newProxyInstance(
                                java.sql.PreparedStatement.class.getClassLoader(),
                                new Class<?>[] { java.sql.PreparedStatement.class },
                                (sp, sm, sa) -> switch (sm.getName()) {
                                    case "executeQuery" -> rs;
                                    case "close" -> null;
                                    default -> null;
                                });
                    }
                    default -> throw new UnsupportedOperationException(method.getName());
                });
    }

    private static boolean applyH2LockTimeoutAcrossPool(DataSource ds, int timeoutMs) throws Exception {
        List<java.sql.Connection> borrowed = new java.util.ArrayList<>();
        try {
            java.sql.Connection first = ds.getConnection();
            borrowed.add(first);
            if (!"H2".equalsIgnoreCase(first.getMetaData().getDatabaseProductName())) {
                return false;
            }
            for (int i = 1; i < 5; i++) {
                borrowed.add(ds.getConnection());
            }
            try (var st = first.createStatement()) {
                st.execute("SET DEFAULT_LOCK_TIMEOUT " + timeoutMs);
            }
            for (java.sql.Connection conn : borrowed) {
                try (var st = conn.createStatement()) {
                    st.execute("SET LOCK_TIMEOUT " + timeoutMs);
                }
            }
            return true;
        } finally {
            for (java.sql.Connection conn : borrowed) {
                try {
                    conn.close();
                } catch (Exception _) {
                    // Best-effort pool return during setup/teardown.
                }
            }
        }
    }

    private Integer persistPatient(String firstName) {
        Demographic demographic = new Demographic();
        demographic.setFirstName(firstName);
        demographic.setLastName("FAKE-Dedup6177");
        demographic.setPrefName("");
        demographic.setSex("U");
        demographic.setProviderNo(SHARED_PROVIDER_NO);
        entityManager.persist(demographic);
        entityManager.flush();
        return demographic.getDemographicNo();
    }

    private MeasurementManager transactionalManager(
            MeasurementDao targetMeasurementDao, DemographicDao targetDemographicDao) {
        MeasurementManagerImpl target = new MeasurementManagerImpl();
        ReflectionTestUtils.setField(target, "measurementDao", targetMeasurementDao);
        ReflectionTestUtils.setField(target, "demographicDao", targetDemographicDao);

        TransactionInterceptor txAdvice = new TransactionInterceptor(
                transactionManager, new AnnotationTransactionAttributeSource());
        ProxyFactory proxyFactory = new ProxyFactory(target);
        proxyFactory.setInterfaces(MeasurementManager.class);
        proxyFactory.addAdvice(txAdvice);
        MeasurementManager proxy = (MeasurementManager) proxyFactory.getProxy();
        assertThat(AopUtils.isAopProxy(proxy)).isTrue();
        return proxy;
    }

    private static Object invokeTarget(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getTargetException();
        }
    }

    private static LoggedInInfo loggedInProvider() {
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo(SHARED_PROVIDER_NO);
        Security security = new Security();
        security.setSecurityNo(999997);
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(security);
        info.setIp("127.0.0.1");
        return info;
    }

    private static Measurement newReading(
            Integer demographicNo,
            String type,
            String dataField,
            String instruction,
            String comments,
            Date dateObserved) {
        Measurement reading = new Measurement();
        reading.setDemographicId(demographicNo);
        reading.setProviderNo(SHARED_PROVIDER_NO);
        reading.setType(type);
        reading.setDataField(dataField);
        reading.setMeasuringInstruction(instruction);
        reading.setComments(comments);
        reading.setDateObserved(dateObserved);
        reading.setCreateDate(new Date(OBSERVED_MILLIS));
        return reading;
    }
}
