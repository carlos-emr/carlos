/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.hibernate.Session;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogActionTestHooks;
import io.github.carlos_emr.carlos.managers.MeasurementManager;
import io.github.carlos_emr.carlos.managers.MeasurementManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.rest.to.MeasurementResponse;
import io.github.carlos_emr.carlos.webserv.rest.to.model.EmbeddedMeasurementTo1;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.ws.rs.BadRequestException;

/**
 * Read-after-write for {@code POST /measurements/{demographicNo}/new} against the database (#6136).
 *
 * <p>The measurement type and validation rule are the BP row as the ON and BC seeds configure it
 * ({@code BP} / {@code sitting position} / rule "Blood Pressure"). The DAOs and the measurement
 * manager are the real ones, so the write is persisted and read back through
 * {@code POST /measurements/{demographicNo}}. Only the caller's identity, the access checks and the
 * CDS projection guard are stubbed; those are covered by the endpoint and OAuth interceptor tests.</p>
 */
@Tag("integration")
@Tag("measurement")
@Tag("create")
@Tag("read")
@DisplayName("MeasurementService write then read against the database")
@Transactional
@Isolated("Temporarily binds LogAction to this Spring test context")
class MeasurementServiceWriteReadIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";

    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private MeasurementTypeDao measurementTypeDao;
    @Autowired
    private ValidationsDao validationsDao;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final ObjectMapper mapper = new ObjectMapper();
    private MeasurementService service;
    private int patient;

    private OscarLogDao previousAuditDao;
    private final Validations bloodPressure = new Validations();
    private final MeasurementType bp = new MeasurementType();

    @BeforeEach
    void bindAuditDao() {
        previousAuditDao = (OscarLogDao) ReflectionTestUtils.getField(LogAction.class, "oscarLogDao");
        LogActionTestHooks.useOscarLogDao(getBean(OscarLogDao.class));
    }

    @AfterEach
    void restoreAuditDao() {
        LogActionTestHooks.useOscarLogDao(previousAuditDao);
    }

    private void prepareReading(String type) {
        bloodPressure.setName("Blood Pressure");
        bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
        validationsDao.persist(bloodPressure);

        if ("BP".equals(type)) {
            // Only the rollback-only tests replace the seed rows.
            for (MeasurementType existing : measurementTypeDao.findByType(type)) {
                measurementTypeDao.remove(existing.getId());
            }
        }
        bp.setType(type);
        bp.setTypeDisplayName("BP");
        bp.setTypeDescription("Blood Pressure");
        bp.setMeasuringInstruction("sitting position");
        bp.setValidation(String.valueOf(bloodPressure.getId()));
        measurementTypeDao.persist(bp);

        Demographic demographic = new Demographic();
        demographic.setFirstName("FAKE-Reading");
        demographic.setLastName("FAKE-Measurement6136");
        demographic.setSex("U");
        demographic.setPrefName("");
        demographic.setProviderNo(PROVIDER_NO);
        entityManager.persist(demographic);
        entityManager.flush();
        patient = demographic.getDemographicNo();

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), anyString(), anyString()))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(patient))).thenReturn(true);
        MeasurementManagerImpl manager = new MeasurementManagerImpl();
        ReflectionTestUtils.setField(manager, "measurementDao", measurementDao);
        ReflectionTestUtils.setField(manager, "demographicDao", demographicDao);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        service = new MeasurementService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return caller;
            }
        };
        service.setSecurityInfoManager(security);
        // Apply the production @Transactional advice to the manager, including on the retry thread.
        var beans = applicationContext.getAutowireCapableBeanFactory();
        service.setMeasurementManager((MeasurementManager) beans.initializeBean(manager, "measurementWriteManager"));
        service.setDemographicDao(demographicDao);
        service.setMeasurementTypeDao(measurementTypeDao);
        service.setValidationsDao(validationsDao);
        service.setCdsLegacyProjectionService(mock(CdsLegacyProjectionService.class));
    }

    @Test
    @DisplayName("should persist a seeded-rule blood pressure and return it from the measurement read")
    void shouldReadBackMeasurement_whenRecordedThroughWriteEndpoint() throws Exception {
        prepareReading("BP");
        long observed = 1_770_000_000_000L;
        EmbeddedMeasurementTo1 written = service.addMeasurement((ObjectNode) mapper.readTree(
                "{\"type\":\"BP\",\"dataField\":\"122/80\",\"measuringInstruction\":\"sitting position\","
                        + "\"comments\":\"FAKE reading\",\"dateObserved\":" + observed + "}"), patient);

        assertThat(written.getId()).isNotNull();
        entityManager.flush();
        entityManager.clear();

        MeasurementResponse read = service.getMeasurements(
                (ObjectNode) mapper.readTree("{\"types\":[\"BP\"]}"), patient);
        List<Measurement> readings = read.getMeasurements().values().stream().flatMap(List::stream).toList();
        assertThat(readings).singleElement().satisfies(reading -> {
            assertThat(reading.getId()).isEqualTo(written.getId());
            assertThat(reading.getDemographicId()).isEqualTo(patient);
            assertThat(reading.getType()).isEqualTo("BP");
            assertThat(reading.getMeasuringInstruction()).isEqualTo("sitting position");
            assertThat(reading.getDataField()).isEqualTo("122/80");
            assertThat(reading.getComments()).isEqualTo("FAKE reading");
            assertThat(reading.getProviderNo()).isEqualTo(PROVIDER_NO);
            assertThat(reading.getDateObserved().getTime()).isEqualTo(observed);
        });
    }

    @Test
    @DisplayName("should store a retried dated reading once")
    void shouldStoreOnce_whenDatedRequestIsRepeated() throws Exception {
        prepareReading("BP");
        String body = "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\","
                + "\"dateObserved\":1770000000000}";
        EmbeddedMeasurementTo1 first = service.addMeasurement((ObjectNode) mapper.readTree(body), patient);
        entityManager.flush();
        EmbeddedMeasurementTo1 retry = service.addMeasurement((ObjectNode) mapper.readTree(body), patient);

        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(measurementDao.findByType(patient, List.of("BP"))).hasSize(1);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("an overlapping retry waits for the same patient and reads the committed measurement")
    void shouldStoreOneReading_whenDatedRequestsOverlap() throws Exception {
        // Use our own type so that committing fixtures never replaces a clinic's seeded BP rule.
        String type = "Q739";
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> prepareReading(type));
        ObjectNode body = mapper.createObjectNode().put("type", type).put("dataField", "118/76")
                .put("measuringInstruction", "sitting position").put("dateObserved", 1_770_000_000_456L);
        record Attempts(EmbeddedMeasurementTo1 first, Future<EmbeddedMeasurementTo1> retry) { }
        try (var executor = Executors.newSingleThreadExecutor()) {
            Attempts attempts = tx.execute(status -> {
                EmbeddedMeasurementTo1 first = service.addMeasurement(body.deepCopy(), patient);
                entityManager.flush();
                Future<EmbeddedMeasurementTo1> retry = executor.submit(() -> service.addMeasurement(body.deepCopy(), patient));
                awaitPatientLock(retry);
                return new Attempts(first, retry);
            });
            EmbeddedMeasurementTo1 retried = attempts.retry().get(15, TimeUnit.SECONDS);
            assertThat(retried.getId()).isNotNull().isEqualTo(attempts.first().getId());
            List<Measurement> rows = tx.execute(status -> measurementDao.findByType(patient, List.of(type)));
            assertThat(rows).extracting(Measurement::getId).containsExactly(retried.getId());
        } finally {
            tx.executeWithoutResult(status -> {
                entityManager.createQuery("delete from OscarLog l where l.demographicId=:patient and l.content='measurement'")
                        .setParameter("patient", patient).executeUpdate();
                entityManager.createQuery("delete from Measurement m where m.demographicId=:patient")
                        .setParameter("patient", patient).executeUpdate();
                entityManager.remove(entityManager.find(Demographic.class, patient));
                measurementTypeDao.remove(bp.getId());
                validationsDao.remove(bloodPressure.getId());
            });
        }
    }

    /** Observe a wait blocked by this connection, so a slow worker alone cannot pass the test. */
    private void awaitPatientLock(Future<?> retry) {
        boolean h2 = entityManager.unwrap(Session.class).doReturningWork(
                connection -> "H2".equals(connection.getMetaData().getDatabaseProductName()));
        String probe = h2
                ? "select count(*) from information_schema.sessions where blocker_id = session_id()"
                : "select count(*) from information_schema.innodb_lock_waits w join information_schema.innodb_trx t "
                        + "on w.blocking_trx_id = t.trx_id where t.trx_mysql_thread_id = connection_id()";
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!retry.isDone() && System.nanoTime() < deadline) {
            Number blocked = (Number) entityManager.createNativeQuery(probe).getSingleResult();
            if (blocked.longValue() > 0) return;
            // InnoDB caches lock metadata for 100 ms. H2 has a much shorter lock timeout.
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(h2 ? 10 : 200));
        }
        if (retry.state() == Future.State.FAILED) throw new AssertionError("Retry failed", retry.exceptionNow());
        throw new AssertionError("The retry did not wait for the first measurement transaction");
    }

    @Test
    @DisplayName("should refuse a value the seeded blood pressure rule rejects and store nothing")
    void shouldStoreNothing_whenValueViolatesSeededRule() throws Exception {
        prepareReading("BP");
        ObjectNode body = (ObjectNode) mapper.readTree(
                "{\"type\":\"BP\",\"dataField\":\"high\",\"measuringInstruction\":\"sitting position\"}");

        BadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(body, patient),
                BadRequestException.class);

        assertThat(refused).isNotNull();
        assertThat(refused.getResponse().getEntity())
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("code", "VALUE_REJECTED");
        assertThat(measurementDao.findByType(patient, List.of("BP"))).isEmpty();
    }
}
