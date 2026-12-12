/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.managers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Date;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Commits a dated reading through the Spring-managed (transaction-proxied)
 * {@link MeasurementManagerImpl#addMeasurementUnlessStored}, then repeats it in a new transaction:
 * the retry must find the committed row rather than only the first call's uncommitted state.
 */
@Tag("integration")
@Tag("manager")
@Tag("dao")
@Tag("create")
@DisplayName("MeasurementManagerImpl retry across committed transactions")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MeasurementManagerRetryCommitIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";

    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private MeasurementsDeletedDao measurementsDeletedDao;
    @Autowired
    private MeasurementsExtDao measurementsExtDao;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private PlatformTransactionManager transactions;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Integer patient;

    @AfterEach
    void removeCommittedRows() {
        if (patient == null) {
            return;
        }
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entityManager.createQuery("delete from OscarLog l where l.demographicId = :patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from MeasurementsDeleted m where m.demographicNo = :patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from Measurement m where m.demographicId = :patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from Demographic d where d.demographicNo = :patient")
                    .setParameter("patient", patient).executeUpdate();
        });
    }

    @Test
    @DisplayName("should return the committed reading without inserting when the retry runs in a new transaction")
    void shouldReturnCommittedReading_whenRetriedInNewTransaction() {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        patient = createPatient(transaction);
        MeasurementManager manager = transactionalManager();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        Date observed = new Date(1_770_000_000_000L);

        // No surrounding transaction: each call commits through the manager's own @Transactional.
        Measurement first = manager.addMeasurementUnlessStored(caller, reading(observed));
        Measurement retry = manager.addMeasurementUnlessStored(caller, reading(observed));

        assertThat(first.getId()).isNotNull();
        assertThat(retry.getId()).isEqualTo(first.getId());
        List<Measurement> stored = transaction.execute(status ->
                measurementDao.findByType(patient, List.of("ECGT")));
        assertThat(stored).singleElement().extracting(Measurement::getId).isEqualTo(first.getId());
    }

    @Test
    @DisplayName("should leave no measurement committed when its patient audit fails")
    void shouldRollBackUndatedReading_whenAuditWriteFails() {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        patient = createPatient(transaction);
        MeasurementManager manager = transactionalManager();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        try (var audit = org.mockito.Mockito.mockStatic(LogAction.class)) {
            audit.when(() -> LogAction.addLogStrict(org.mockito.ArgumentMatchers.eq(caller),
                    org.mockito.ArgumentMatchers.eq("MeasurementManager.addMeasurement"),
                    org.mockito.ArgumentMatchers.eq("measurement"), org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.eq(patient.toString()), org.mockito.ArgumentMatchers.anyString()))
                    .thenThrow(new IllegalStateException("synthetic audit failure"));
            Measurement measurement = reading(new Date());
            assertThatThrownBy(() -> manager.addMeasurement(caller, measurement))
                    .isInstanceOf(IllegalStateException.class).hasMessage("synthetic audit failure");
        }
        List<Measurement> stored = transaction.execute(status ->
                measurementDao.findByType(patient, List.of("ECGT")));
        assertThat(stored).isEmpty();
    }

    @Test
    void shouldRejectOriginalCreate_whenCorrectionCommitsBeforeItsRetry() {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        patient = createPatient(transaction);
        MeasurementManager manager = transactionalManager();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        Date observed = new Date(1_770_000_000_000L);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        var original = manager.addMeasurementUnlessStored(caller, reading(observed));
        var replacement = reading(observed);
        replacement.setDataField("FAKE revised");
        var revised = manager.correctMeasurement(caller, patient, original.getId(), ignored -> replacement);
        assertThatThrownBy(() -> manager.addMeasurementUnlessStored(caller, reading(observed)))
                .isInstanceOf(MeasurementManager.ArchivedReadingConflict.class);
        List<Measurement> active = transaction.execute(status -> measurementDao.findByType(patient, List.of("ECGT")));
        assertThat(active).extracting(Measurement::getId).containsExactly(revised.getId());
    }

    @Test
    void shouldRestoreOriginalAndRemoveReplacement_whenCorrectionAuditFails() {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        patient = createPatient(transaction);
        MeasurementManager manager = transactionalManager();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        Measurement original = manager.addMeasurement(caller, reading(new Date()));
        Measurement replacement = reading(new Date());
        replacement.setDataField("FAKE corrected report");
        try (var audit = org.mockito.Mockito.mockStatic(LogAction.class)) {
            audit.when(() -> LogAction.addLogStrict(org.mockito.ArgumentMatchers.eq(caller),
                    org.mockito.ArgumentMatchers.eq("MeasurementManager.correctMeasurement"),
                    org.mockito.ArgumentMatchers.eq("measurement"), org.mockito.ArgumentMatchers.anyString(),
                    org.mockito.ArgumentMatchers.eq(patient.toString()), org.mockito.ArgumentMatchers.anyString()))
                    .thenThrow(new IllegalStateException("synthetic correction audit failure"));
            assertThatThrownBy(() -> manager.correctMeasurement(caller, patient, original.getId(), ignored -> replacement))
                    .isInstanceOf(IllegalStateException.class).hasMessage("synthetic correction audit failure");
        }
        assertThat(replacement.getId()).isNotNull();
        transaction.executeWithoutResult(status -> {
            assertThat(measurementDao.findByType(patient, List.of("ECGT")))
                    .extracting(Measurement::getId).containsExactly(original.getId());
            assertThat(measurementDao.isArchived(patient, original.getId())).isFalse();
        });
    }

    @Test
    void shouldCommitOnlyOneReplacement_whenTwoCorrectionsRace() throws Exception {
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        patient = createPatient(transaction);
        MeasurementManager manager = transactionalManager();
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        int id = manager.addMeasurement(caller, reading(new Date())).getId();
        var ready = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<String> correct = () -> {
            ready.await(10, java.util.concurrent.TimeUnit.SECONDS);
            try {
                manager.correctMeasurement(caller, patient, id, ignored -> reading(new Date()));
                return "CORRECTED";
            } catch (MeasurementManager.CorrectionConflict refused) {
                return "ARCHIVED";
            }
        };
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = workers.submit(correct);
            var second = workers.submit(correct);
            assertThat(List.of(first.get(20, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(20, java.util.concurrent.TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("CORRECTED", "ARCHIVED");
        }
        transaction.executeWithoutResult(status -> {
            assertThat(measurementDao.findByType(patient, List.of("ECGT"))).hasSize(1);
            assertThat(measurementDao.isArchived(patient, id)).isTrue();
        });
    }

    private Integer createPatient(TransactionTemplate transaction) {
        return transaction.execute(status -> {
            Demographic demographic = new Demographic();
            demographic.setFirstName("FAKE-Retry");
            demographic.setLastName("FAKE-MeasurementCommit");
            demographic.setSex("U");
            demographic.setProviderNo(PROVIDER_NO);
            entityManager.persist(demographic);
            entityManager.flush();
            return demographic.getDemographicNo();
        });
    }

    /** The real manager behind the context's transaction proxy, wired to the context's DAOs. */
    private MeasurementManager transactionalManager() {
        MeasurementManagerImpl target = new MeasurementManagerImpl();
        ReflectionTestUtils.setField(target, "measurementDao", measurementDao);
        ReflectionTestUtils.setField(target, "measurementsDeletedDao", measurementsDeletedDao);
        ReflectionTestUtils.setField(target, "measurementsExtDao", measurementsExtDao);
        ReflectionTestUtils.setField(target, "demographicDao", demographicDao);
        Object managed = applicationContext.getAutowireCapableBeanFactory()
                .initializeBean(target, "measurementManagerRetryCommitTarget");
        assertThat(AopUtils.isAopProxy(managed)).as("transaction proxy").isTrue();
        return (MeasurementManager) managed;
    }

    private Measurement reading(Date observed) {
        Measurement measurement = new Measurement();
        measurement.setDemographicId(patient);
        measurement.setType("ECGT");
        measurement.setDataField("FAKE normal sinus rhythm");
        measurement.setMeasuringInstruction("");
        measurement.setComments("");
        measurement.setProviderNo(PROVIDER_NO);
        measurement.setDateObserved(new Date(observed.getTime()));
        return measurement;
    }
}
