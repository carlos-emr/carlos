/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv.rest;

import static io.github.carlos_emr.carlos.test.MeasurementLockWait.awaitBlockedWrite;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import io.github.carlos_emr.carlos.commn.dao.MeasurementsDeletedDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsDeleted;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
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
import io.github.carlos_emr.carlos.webserv.rest.util.RestBadRequestException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestNotFoundException;
import io.github.carlos_emr.carlos.webserv.rest.util.RestHttpException;

/**
 * Creation and immutable correction of patient measurements against the database (#6136).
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
@Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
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
    @Autowired
    private javax.sql.DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final ObjectMapper mapper = new ObjectMapper();
    private MeasurementService service;
    private MeasurementManagerImpl targetManager;
    private int patient;
    private SecurityInfoManager security;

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

        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), anyString(), anyString()))
                .thenReturn(true);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), eq("d"),
                org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(patient))).thenReturn(true);
        MeasurementManagerImpl manager = new MeasurementManagerImpl();
        ReflectionTestUtils.setField(manager, "measurementDao", measurementDao);
        ReflectionTestUtils.setField(manager, "securityInfoManager", security);
        manager.setDemographicDao(demographicDao);
        manager.setTransactionManager(transactionManager);
        ReflectionTestUtils.setField(manager, "measurementsDeletedDao", getBean(MeasurementsDeletedDao.class));
        ReflectionTestUtils.setField(manager, "measurementsExtDao", getBean(MeasurementsExtDao.class));
        targetManager = org.mockito.Mockito.spy(manager);
        LoggedInInfo caller = mock(LoggedInInfo.class);
        when(caller.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);

        service = new MeasurementService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return caller;
            }
        };
        service.setSecurityInfoManager(security);
        service.setTransactionManager(transactionManager);
        // Apply the production @Transactional advice to the manager, including on the retry thread.
        var beans = applicationContext.getAutowireCapableBeanFactory();
        service.setMeasurementManager((MeasurementManager) beans.initializeBean(targetManager, "measurementWriteManager"));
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
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.executeWithoutResult(status -> prepareReading(type));
        ObjectNode body = mapper.createObjectNode().put("type", type).put("dataField", "118/76")
                .put("measuringInstruction", "sitting position").put("dateObserved", 1_770_000_000_456L);
        record Attempts(EmbeddedMeasurementTo1 first, Future<EmbeddedMeasurementTo1> retry) { }
        try (var executor = Executors.newSingleThreadExecutor()) {
            Attempts attempts = tx.execute(status -> {
                EmbeddedMeasurementTo1 first = service.addMeasurement(body.deepCopy(), patient);
                entityManager.flush();
                Future<EmbeddedMeasurementTo1> retry = executor.submit(() -> service.addMeasurement(body.deepCopy(), patient));
                awaitBlockedWrite(entityManager, retry);
                return new Attempts(first, retry);
            });
            EmbeddedMeasurementTo1 retried = attempts.retry().get(15, TimeUnit.SECONDS);
            assertThat(retried.getId()).isNotNull().isEqualTo(attempts.first().getId());
            List<Measurement> rows = tx.execute(status -> measurementDao.findByType(patient, List.of(type)));
            assertThat(rows).extracting(Measurement::getId).containsExactly(retried.getId());
        } finally {
            cleanup(tx);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldWaitForUncommittedReading_whenSoapAdvancesPastItsEntrySecond() throws Exception {
        var tx = new TransactionTemplate(transactionManager);
        tx.setIsolationLevel(org.springframework.transaction.TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.executeWithoutResult(status -> prepareReading("Q743"));
        long entered = 1_790_000_000_000L;
        var clock = new java.util.concurrent.atomic.AtomicLong(entered + 2000L);
        ReflectionTestUtils.setField(targetManager, "currentTimeMillis",
                (java.util.function.LongSupplier) clock::get);
        LoggedInInfo caller = service.getLoggedInInfo();
        var after = new java.util.Date(entered - 1000L);
        java.util.function.Function<List<Measurement>, List<Measurement>> visible =
                rows -> rows.stream().filter(row -> Integer.valueOf(patient).equals(row.getDemographicId())).toList();
        try (var executor = Executors.newSingleThreadExecutor()) {
            // A later timestamp is already visible while an earlier entry is still uncommitted.
            service.currentTimeMillis = () -> entered + 1000L;
            int fast = createReading("Q743");
            service.currentTimeMillis = () -> entered;
            record Poll(int slow, Future<List<Measurement>> rows) { }
            Poll pending = tx.execute(status -> {
                int slow = service.addMeasurement(mapper.createObjectNode().put("type", "Q743")
                        .put("dataField", "118/76").put("measuringInstruction", "sitting position"), patient).getId();
                entityManager.flush();
                var poll = executor.submit(() -> targetManager.getCreatedAfterDateForSync(caller, after, 10, visible));
                awaitBlockedWrite(entityManager, poll);
                return new Poll(slow, poll);
            });
            assertThat(pending.rows().get(15, TimeUnit.SECONDS)).extracting(Measurement::getId)
                    .containsExactly(pending.slow(), fast);
            clock.set(entered + 1500L);
            assertThat(targetManager.getCreatedAfterDateForSync(caller, after, 10, visible))
                    .extracting(Measurement::getId).containsExactly(pending.slow());
        } finally {
            cleanup(tx);
        }
    }

    private void cleanup(TransactionTemplate tx) {
        tx.executeWithoutResult(status -> {
            entityManager.createQuery("delete from MeasurementsExt e where e.measurementId in ("
                            + "select m.id from Measurement m where m.demographicId=:patient) "
                            + "or e.measurementId in ("
                            + "select d.originalId from MeasurementsDeleted d where d.demographicNo=:patient)")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from MeasurementsDeleted d where d.demographicNo=:patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from OscarLog l where l.demographicId=:patient and l.content='measurement'")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.createQuery("delete from Measurement m where m.demographicId=:patient")
                    .setParameter("patient", patient).executeUpdate();
            entityManager.remove(entityManager.find(Demographic.class, patient));
            measurementTypeDao.remove(bp.getId());
            validationsDao.remove(bloodPressure.getId());
        });
    }

    private int createReading(String type) {
        return service.addMeasurement(mapper.createObjectNode().put("type", type).put("dataField", "122/80")
                .put("measuringInstruction", "sitting position").put("comments", "FAKE original")
                .put("dateObserved", 1_770_000_000_000L), patient).getId();
    }

    private ObjectNode correction(int id) {
        return mapper.createObjectNode().put("id", id).put("dataField", "123/81");
    }

    private List<MeasurementsDeleted> archived(int id) {
        return entityManager.createQuery("select d from MeasurementsDeleted d where d.originalId=:id "
                        + "and d.demographicNo=:patient", MeasurementsDeleted.class)
                .setParameter("id", id).setParameter("patient", patient).getResultList();
    }

    @Test
    void shouldPreserveUnknownObservationDate_whenCorrectingAnUndatedReading() {
        prepareReading("BP");
        Measurement original = new Measurement();
        original.setDemographicId(patient);
        original.setProviderNo(PROVIDER_NO);
        original.setType("BP");
        original.setMeasuringInstruction("sitting position");
        original.setDataField("122/80");
        measurementDao.persist(original);
        entityManager.flush();
        entityManager.clear();

        long correctedAt = 1_770_000_000_456L;
        service.currentTimeMillis = () -> correctedAt;
        var replacement = service.correctMeasurement(correction(original.getId()), patient).measurement();
        entityManager.flush();
        entityManager.clear();

        assertThat(replacement.getDateObserved()).isNull();
        assertThat(replacement.getCreateDate().getTime()).isEqualTo(1_770_000_000_000L);
        assertThat(measurementDao.find(replacement.getId()).getDateObserved()).isNull();
        assertThat(archived(original.getId())).singleElement().satisfies(row -> assertThat(row.getDateObserved()).isNull());
    }

    @Test
    @DisplayName("A correction preserves the original in the archive and audits both ids once")
    void shouldArchiveAndAuditOriginal_whenCorrected() {
        prepareReading("BP");
        int id = createReading("BP");
        var result = service.correctMeasurement(correction(id), patient);
        int replacement = result.measurement().getId();
        assertThat(result.archivedId()).isEqualTo(id);
        assertThat(replacement).isNotEqualTo(id);
        entityManager.flush();
        entityManager.clear();
        assertThat(measurementDao.find(id)).isNull();
        assertThat(archived(id)).singleElement().satisfies(row -> {
            assertThat(row.getDataField()).isEqualTo("122/80");
            assertThat(row.getComments()).isEqualTo("FAKE original");
            assertThat(row.getProviderNo()).isEqualTo(PROVIDER_NO);
        });
        assertThat(measurementDao.findByType(patient, List.of("BP"))).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(replacement);
            assertThat(row.getDataField()).isEqualTo("123/81");
            assertThat(row.getMeasuringInstruction()).isEqualTo("sitting position");
            assertThat(row.getDateObserved().getTime()).isEqualTo(1_770_000_000_000L);
            assertThat(row.getComments()).isEqualTo("FAKE original");
        });
        assertThat(entityManager.createQuery("select l from OscarLog l where l.demographicId=:patient "
                        + "and l.action='MeasurementManager.correctMeasurement'", OscarLog.class)
                .setParameter("patient", patient).getResultList()).singleElement().satisfies(log -> {
            assertThat(log.getContentId()).isEqualTo(String.valueOf(replacement));
            assertThat(log.getData()).isEqualTo("originalId=" + id + ", replacementId=" + replacement);
        });
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldKeepOnlyReplacementActive_whenOriginalDatedPostIsRetriedAfterCorrection() {
        String type = "Q742";
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> prepareReading(type));
        try {
            int id = createReading(type);
            var replacement = service.correctMeasurement(correction(id), patient).measurement();
            var conflict = catchThrowableOfType(() -> createReading(type), RestHttpException.class);
            assertThat(conflict.getStatus()).isEqualTo(409);
            tx.executeWithoutResult(status -> {
                assertThat(archived(id)).extracting(MeasurementsDeleted::getDataField).containsExactly("122/80");
                assertThat(measurementDao.findByType(patient, List.of(type))).singleElement().satisfies(active -> {
                    assertThat(active.getId()).isEqualTo(replacement.getId());
                    assertThat(active.getDataField()).isEqualTo("123/81");
                });
            });
        } finally {
            cleanup(tx);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should retain archived DST overlap offset and allow a distinct reading in the repeated hour")
    void shouldPreserveOverlapOffsetAndAllowLaterHour_whenOverlapReadingCorrected() {
        String type = "Q743";
        java.util.TimeZone previousZone = java.util.TimeZone.getDefault();
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("America/Toronto"));
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> prepareReading(type));
        org.mockito.Mockito.doReturn(java.util.TimeZone.getTimeZone("America/Toronto"))
                .when(targetManager).getDatabaseTimeZone();
        try {
            long edtOverlap = java.time.ZonedDateTime.of(
                    2025, 11, 2, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withEarlierOffsetAtOverlap().toInstant().toEpochMilli();
            long estOverlap = java.time.ZonedDateTime.of(
                    2025, 11, 2, 1, 30, 0, 0, java.time.ZoneId.of("America/Toronto"))
                    .withLaterOffsetAtOverlap().toInstant().toEpochMilli();

            ObjectNode edtBody = mapper.createObjectNode().put("type", type).put("dataField", "122/80")
                    .put("measuringInstruction", "sitting position").put("comments", "FAKE overlap")
                    .put("dateObserved", edtOverlap);
            int originalId = service.addMeasurement(edtBody, patient).getId();

            var replacement = service.correctMeasurement(correction(originalId), patient).measurement();
            assertThat(replacement.getDateObserved().getTime()).isEqualTo(edtOverlap);

            // Retrying the archived 01:30 EDT reading still conflicts with 409 MEASUREMENT_ARCHIVED.
            var conflict = catchThrowableOfType(() -> service.addMeasurement(edtBody, patient),
                    RestHttpException.class);
            assertThat(conflict).isNotNull();
            assertThat(conflict.getStatus()).isEqualTo(409);

            // Recording an otherwise identical reading an hour later at 01:30 EST succeeds.
            ObjectNode estBody = edtBody.deepCopy().put("dateObserved", estOverlap);
            var laterHour = service.addMeasurement(estBody, patient);
            assertThat(laterHour.getId()).isNotIn(originalId, replacement.getId());
            assertThat(laterHour.getDateObserved().getTime()).isEqualTo(estOverlap);

            MeasurementsExtDao extDao = getBean(MeasurementsExtDao.class);
            tx.executeWithoutResult(status -> {
                assertThat(extDao.findByMeasurementIdsAndKey(List.of(originalId), "carlos.obsOffset"))
                        .singleElement().extracting(e -> e.getVal()).isEqualTo("-04:00");
                assertThat(extDao.findByMeasurementIdsAndKey(List.of(replacement.getId()), "carlos.obsOffset"))
                        .singleElement().extracting(e -> e.getVal()).isEqualTo("-04:00");
                assertThat(extDao.findByMeasurementIdsAndKey(List.of(laterHour.getId()), "carlos.obsOffset"))
                        .singleElement().extracting(e -> e.getVal()).isEqualTo("-05:00");
            });

            var readBack = service.getMeasurements(
                    mapper.createObjectNode().set("types", mapper.createArrayNode().add(type)), patient);
            assertThat(readBack.getMeasurements().get(type))
                    .extracting(m -> m.getDateObserved().getTime())
                    .containsExactly(estOverlap, edtOverlap);
        } finally {
            try {
                cleanup(tx);
            } finally {
                java.util.TimeZone.setDefault(previousZone);
            }
        }
    }

    @Test
    void shouldAcceptDistinctComments_whenArchivedReadingHasSameValueAndTime() {
        prepareReading("BP");
        int id = createReading("BP");
        service.correctMeasurement(correction(id), patient);
        var distinct = service.addMeasurement(mapper.createObjectNode().put("type", "BP").put("dataField", "122/80")
                .put("measuringInstruction", "sitting position").put("comments", "FAKE ORIGINAL")
                .put("dateObserved", 1_770_000_000_000L), patient);
        assertThat(distinct.getId()).isNotEqualTo(id);
        assertThat(measurementDao.findByType(patient, List.of("BP"))).hasSize(2);
    }

    @Test
    void shouldPreserveOriginal_whenReplacementInvalid() {
        prepareReading("BP");
        int id = createReading("BP");
        assertThat(catchThrowableOfType(() -> service.correctMeasurement(correction(id).put("dataField", "high"),
                patient), RestBadRequestException.class)).isNotNull();
        assertUnchanged("BP", id);
    }

    private void assertUnchanged(String type, int id) {
        entityManager.flush();
        entityManager.clear();
        assertThat(archived(id)).isEmpty();
        assertThat(measurementDao.findByType(patient, List.of(type))).singleElement().satisfies(row -> {
            assertThat(row.getId()).isEqualTo(id);
            assertThat(row.getDataField()).isEqualTo("122/80");
        });
    }

    @Test
    void shouldHideReadingsForOtherPatients_whenCorrecting() {
        prepareReading("BP");
        int id = createReading("BP");
        int owner = patient;
        // A different, accessible chart must not reveal the original or its archive.
        Demographic other = new Demographic();
        other.setFirstName("FAKE");
        other.setLastName("FAKE-Other");
        other.setSex("U");
        other.setPrefName("");
        other.setProviderNo(PROVIDER_NO);
        entityManager.persist(other);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(other.getDemographicNo())))
                .thenReturn(true);
        assertThat(catchThrowableOfType(() -> service.correctMeasurement(correction(id), other.getDemographicNo()),
                RestNotFoundException.class)).isNotNull();
        assertUnchanged("BP", id);
        service.correctMeasurement(correction(id), owner);
        assertThat(catchThrowableOfType(() -> service.correctMeasurement(correction(id), other.getDemographicNo()),
                RestNotFoundException.class)).isNotNull();
    }

    @Test
    void shouldPreserveLabProvenance_whenExtensionsPresent() {
        prepareReading("BP");
        int id = createReading("BP");
        var extension = new MeasurementsExt();
        extension.setMeasurementId(id);
        extension.setKeyVal("lab_no");
        extension.setVal("FAKE");
        entityManager.persist(extension);
        var conflict = catchThrowableOfType(() -> service.correctMeasurement(correction(id), patient),
                RestHttpException.class);
        assertThat(conflict.getStatus()).isEqualTo(409);
        assertUnchanged("BP", id);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldRollbackCorrection_whenAuditFails() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> prepareReading("Q740"));
        try {
            int id = createReading("Q740");
            OscarLogDao failed = mock(OscarLogDao.class);
            doThrow(new IllegalStateException("Audit unavailable")).when(failed).persist(any(OscarLog.class));
            LogActionTestHooks.useOscarLogDao(failed);
            var failure = catchThrowableOfType(() -> service.correctMeasurement(correction(id), patient),
                    IllegalStateException.class);
            assertThat(failure).hasMessage("Audit unavailable");
            tx.executeWithoutResult(status -> assertUnchanged("Q740", id));
        } finally {
            cleanup(tx);
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldReplaceOnlyOnce_whenCorrectionsOverlap() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> prepareReading("Q741"));
        try (var executor = Executors.newSingleThreadExecutor()) {
            int id = createReading("Q741");
            Future<RestHttpException> retry = tx.execute(status -> {
                service.correctMeasurement(correction(id), patient);
                entityManager.flush();
                var second = executor.submit(() -> catchThrowableOfType(
                        () -> service.correctMeasurement(correction(id), patient), RestHttpException.class));
                awaitBlockedWrite(entityManager, second);
                return second;
            });
            assertThat(retry.get(15, TimeUnit.SECONDS).getStatus()).isEqualTo(409);
            tx.executeWithoutResult(status -> {
                assertThat(archived(id)).hasSize(1);
                assertThat(measurementDao.findByType(patient, List.of("Q741"))).extracting(Measurement::getDataField)
                        .containsExactly("123/81");
            });
        } finally {
            cleanup(tx);
        }
    }

    @Test
    @DisplayName("should refuse a value the seeded blood pressure rule rejects and store nothing")
    void shouldStoreNothing_whenValueViolatesSeededRule() throws Exception {
        prepareReading("BP");
        ObjectNode body = (ObjectNode) mapper.readTree(
                "{\"type\":\"BP\",\"dataField\":\"high\",\"measuringInstruction\":\"sitting position\"}");

        RestBadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(body, patient),
                RestBadRequestException.class);

        assertThat(refused).isNotNull();
        assertThat(refused.getResponse().getBody())
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("code", "VALUE_REJECTED");
        assertThat(measurementDao.findByType(patient, List.of("BP"))).isEmpty();
    }

    @Test
    @DisplayName("should persist and read back a 4,000-character free-text measurement and refuse 4,001 characters")
    void shouldPersist4000CharFreeText_whenTypeHasNoValidationRule() throws Exception {
        prepareReading("BP");
        // The installed schema stores an empty string for no rule. setValidation("") turns it
        // into null, which the Flyway NOT NULL constraint rejects before the API is exercised.
        entityManager.createNativeQuery("""
                INSERT INTO measurementType
                    (type, typeDisplayName, typeDescription, measuringInstruction, validation, createDate)
                VALUES ('ECGT', 'ECG Report', 'OCR ECG report text', '', '', CURRENT_TIMESTAMP)
                """).executeUpdate();

        String report = "FAKE sinus rhythm\n" + "R".repeat(4_000 - "FAKE sinus rhythm\n".length());
        assertThat(report).hasSize(4_000);
        ObjectNode validBody = mapper.createObjectNode();
        validBody.put("type", "ECGT");
        validBody.put("dataField", report);
        validBody.put("dateObserved", 1_770_000_000_000L);

        EmbeddedMeasurementTo1 written = service.addMeasurement(validBody, patient);
        entityManager.flush();
        entityManager.clear();

        MeasurementResponse read = service.getMeasurements(
                (ObjectNode) mapper.readTree("{\"types\":[\"ECGT\"]}"), patient);
        List<Measurement> readings = read.getMeasurements().values().stream().flatMap(List::stream).toList();
        assertThat(readings).singleElement().satisfies(reading -> {
            assertThat(reading.getId()).isEqualTo(written.getId());
            assertThat(reading.getDataField()).isEqualTo(report);
        });

        // A reading at the same dateObserved differing only in letter case must be stored separately.
        ObjectNode caseVariant = mapper.createObjectNode();
        caseVariant.put("type", "ECGT");
        caseVariant.put("dataField", report.toLowerCase(java.util.Locale.ROOT));
        caseVariant.put("dateObserved", 1_770_000_000_000L);
        EmbeddedMeasurementTo1 second = service.addMeasurement(caseVariant, patient);
        assertThat(second.getId()).isNotEqualTo(written.getId());

        ObjectNode bp = mapper.createObjectNode().put("type", "BP").put("dataField", "123/80")
                .put("measuringInstruction", "sitting position");
        assertThat(catchThrowableOfType(() -> service.correctMeasurement(bp, patient, written.getId()),
                RestBadRequestException.class)).isNotNull();
        String revised = report.replace("sinus", "sinUs");
        var corrected = service.correctMeasurement(validBody.deepCopy().put("dataField", revised),
                patient, written.getId());
        entityManager.flush();
        entityManager.clear();
        assertThat(measurementDao.find(corrected.measurement().getId()).getDataField()).isEqualTo(revised);
        assertThat(entityManager.createQuery("select m.dataField from MeasurementsDeleted m "
                        + "where m.originalId = :id", String.class)
                .setParameter("id", written.getId()).getResultList()).containsExactly(report);

        ObjectNode tooLong = mapper.createObjectNode();
        tooLong.put("type", "ECGT");
        tooLong.put("dataField", report + "x");
        RestBadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(tooLong, patient),
                RestBadRequestException.class);
        assertThat(refused).isNotNull();
    }

    @Test
    void shouldSelectLatestByInstant_whenRepeatedHourReversesWallClockOrder() {
        prepareReading("BP");
        org.mockito.Mockito.doReturn(java.util.TimeZone.getTimeZone("America/Toronto"))
                .when(targetManager).getDatabaseTimeZone();
        long first = java.time.Instant.parse("2026-11-01T05:50:00Z").toEpochMilli();
        long second = java.time.Instant.parse("2026-11-01T06:10:00Z").toEpochMilli();
        service.currentTimeMillis = () -> second + 1000;
        var request = mapper.createObjectNode().put("type", "BP").put("dataField", "122/80");
        service.addMeasurement(request.put("dateObserved", first), patient);
        var latest = service.addMeasurement(request.put("dateObserved", second), patient);
        entityManager.flush();
        entityManager.clear();

        for (long cutoff : List.of(first - 7_200_000L, first)) {
            assertThat(targetManager.getLatestMeasurementsByDemographicIdObservedAfter(
                    service.getLoggedInInfo(), patient, new java.util.Date(cutoff)))
                    .singleElement().satisfies(row -> {
                        assertThat(row.getId()).isEqualTo(latest.getId());
                        assertThat(row.getDateObserved().getTime()).isEqualTo(second);
                    });
        }
        assertThat(targetManager.getLatestMeasurementsByDemographicIdObservedAfter(
                service.getLoggedInInfo(), patient, new java.util.Date(second))).isEmpty();
    }

    @Test
    @DisplayName("should keep both Toronto fall-back instants distinct across a flush, retries, a fresh read, and a correction")
    void shouldKeepExactInstants_whenTheSameWallClockHourOccursTwice() throws Exception {
        prepareReading("BP");
        org.mockito.Mockito.doReturn(java.util.TimeZone.getTimeZone("America/Toronto"))
                .when(targetManager).getDatabaseTimeZone();
        long first = java.time.Instant.parse("2026-11-01T05:30:00Z").toEpochMilli();
        long second = first + 3_600_000L;
        service.currentTimeMillis = () -> first + 765L;
        var undated = service.addMeasurement(mapper.readTree("""
                {"type":"BP","dataField":"118/76"}"""), patient);
        var enteredOnly = service.addMeasurement(mapper.readTree("""
                {"type":"BP","dataField":"119/78","dateObserved":1770000000000}"""), patient);
        long ordinary = second + 7_200_000L;
        service.currentTimeMillis = () -> ordinary + 765L;
        var neither = service.addMeasurement(mapper.readTree("""
                {"type":"BP","dataField":"115/75"}"""), patient);
        var request = mapper.createObjectNode().put("type", "BP").put("dataField", "122/80");
        var earlier = service.addMeasurement(request.put("dateObserved", first + 456L), patient);
        entityManager.flush();
        entityManager.clear();
        var later = service.addMeasurement(request.put("dateObserved", second), patient);
        assertThat(later.getId()).isNotEqualTo(earlier.getId());
        entityManager.flush();
        entityManager.clear();
        // The migrated schemas limit extension keys to 20 characters. Check the actual persisted
        // keys and offsets, even if this JDBC driver happens to hydrate the intended instant.
        var jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        assertThat(jdbc.queryForList("SELECT keyval FROM measurementsExt WHERE measurement_id = ?", String.class,
                undated.getId())).containsExactlyInAnyOrder("carlos.obsOffset", "carlos.entryOffset");
        assertThat(jdbc.queryForObject("SELECT val FROM measurementsExt WHERE measurement_id = ? AND keyval = ?",
                String.class, earlier.getId(), "carlos.obsOffset")).isEqualTo("-04:00");
        assertThat(jdbc.queryForObject("SELECT val FROM measurementsExt WHERE measurement_id = ? AND keyval = ?",
                String.class, later.getId(), "carlos.obsOffset")).isEqualTo("-05:00");
        var entryRetry = service.addMeasurement(mapper.readTree("""
                {"type":"BP","dataField":"119/78","dateObserved":1770000000000}"""), patient);
        assertThat(entryRetry.getId()).isEqualTo(enteredOnly.getId());
        assertThat(entryRetry.getCreateDate().getTime()).isEqualTo(first);
        assertThat(service.addMeasurement(request.put("dateObserved", first), patient).getId()).isEqualTo(earlier.getId());
        assertThat(service.addMeasurement(request.put("dateObserved", second), patient).getId()).isEqualTo(later.getId());
        entityManager.clear();
        var readings = service.getMeasurements((ObjectNode) mapper.readTree("{\"types\":[\"BP\"]}"), patient)
                .getMeasurementSnapshots().get("BP");
        assertThat(readings).extracting(row -> row.getDateObserved().getTime())
                .containsExactly(ordinary, second, first, first, 1_770_000_000_000L);
        var expected = java.util.Map.of(undated.getId(), first, earlier.getId(), first, later.getId(), second,
                enteredOnly.getId(), 1_770_000_000_000L, neither.getId(), ordinary);
        for (var row : readings) {
            assertThat(row.getDateObserved().getTime()).isEqualTo(expected.get(row.getId()));
            boolean earlyEntry = row.getId().equals(undated.getId()) || row.getId().equals(enteredOnly.getId());
            assertThat(row.getCreateDate().getTime()).isEqualTo(earlyEntry ? first : ordinary);
        }
        // Correcting an overlap-hour reading must succeed (internal offset extensions do not block correction),
        // retain the archived original's offset row (keyed by originalId), and preserve the exact observed instant
        // on the replacement.
        var corrected = service.correctMeasurement(correction(earlier.getId()), patient);
        entityManager.flush();
        entityManager.clear();
        assertThat(jdbc.queryForObject("SELECT val FROM measurementsExt WHERE measurement_id = ? AND keyval = ?",
                String.class, earlier.getId(), "carlos.obsOffset")).isEqualTo("-04:00");
        assertThat(jdbc.queryForObject("SELECT val FROM measurementsExt WHERE measurement_id = ? AND keyval = ?",
                String.class, corrected.measurement().getId(), "carlos.obsOffset")).isEqualTo("-04:00");
        assertThat(corrected.measurement().getDateObserved().getTime()).isEqualTo(first);
    }

    @Test
    @DisplayName("should resolve and store the single configured instruction when measuringInstruction is omitted")
    void shouldStoreConfiguredInstruction_whenInstructionOmittedForSingleInstructionType() throws Exception {
        prepareReading("BP");
        EmbeddedMeasurementTo1 written = service.addMeasurement(mapper.readTree(
                "{\"type\":\"BP\",\"dataField\":\"120/78\",\"comments\":\"FAKE omitted instruction\"}"), patient);

        assertThat(written.getId()).isNotNull();
        assertThat(written.getMeasuringInstruction()).isEqualTo("sitting position");
        assertThat(written.getDateObserved()).isNotNull();
        entityManager.flush();
        entityManager.clear();

        List<Measurement> stored = measurementDao.findByType(patient, List.of("BP"));
        assertThat(stored).singleElement().satisfies(reading -> {
            assertThat(reading.getId()).isEqualTo(written.getId());
            assertThat(reading.getMeasuringInstruction()).isEqualTo("sitting position");
            assertThat(reading.getDataField()).isEqualTo("120/78");
            assertThat(reading.getDateObserved()).isNotNull();
        });
    }

    @Test
    @DisplayName("should require measuringInstruction for a multi-instruction type and accept an explicit one")
    void shouldRequireInstructionThenPersist_whenTypeHasMultipleInstructions() throws Exception {
        prepareReading("BP");
        Validations yesNo = new Validations();
        yesNo.setName("Yes/No/NA");
        yesNo.setRegularExp("YES|yes|Yes|Y|NO|no|No|N|NotApplicable|NA");
        validationsDao.persist(yesNo);

        for (MeasurementType existing : measurementTypeDao.findByType("FEET")) {
            measurementTypeDao.remove(existing.getId());
        }
        for (String instr : List.of("pulses (Yes/No)", "reflexes (Yes/No)")) {
            MeasurementType feet = new MeasurementType();
            feet.setType("FEET");
            feet.setTypeDisplayName("FEET");
            feet.setTypeDescription("Feet Exam");
            feet.setMeasuringInstruction(instr);
            feet.setValidation(String.valueOf(yesNo.getId()));
            measurementTypeDao.persist(feet);
        }
        entityManager.flush();

        var omitted = mapper.readTree("{\"type\":\"FEET\",\"dataField\":\"Yes\"}");
        RestBadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(omitted, patient),
                RestBadRequestException.class);
        assertThat(refused).isNotNull();
        assertThat(refused.getResponse().getBody())
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                .containsEntry("code", "INSTRUCTION_REQUIRED");
        assertThat(measurementDao.findByType(patient, List.of("FEET"))).isEmpty();

        EmbeddedMeasurementTo1 written = service.addMeasurement(mapper.readTree(
                "{\"type\":\"FEET\",\"dataField\":\"Yes\",\"measuringInstruction\":\"pulses (Yes/No)\"}"), patient);
        entityManager.flush();
        entityManager.clear();

        assertThat(measurementDao.findByType(patient, List.of("FEET"))).singleElement().satisfies(reading -> {
            assertThat(reading.getId()).isEqualTo(written.getId());
            assertThat(reading.getMeasuringInstruction()).isEqualTo("pulses (Yes/No)");
            assertThat(reading.getDataField()).isEqualTo("Yes");
        });
    }

    @Test
    @DisplayName("should deduplicate a dated retry against the real manager when equivalent configured rows return in reversed order")
    void shouldDeduplicateDatedRetry_whenEquivalentConfiguredRowsReturnInReverseOrder() throws Exception {
        prepareReading("BP");
        Validations dateRule = new Validations();
        dateRule.setName("Date");
        dateRule.setDate(true);
        validationsDao.persist(dateRule);
        entityManager.flush();

        MeasurementType lowerIdRow = new MeasurementType();
        ReflectionTestUtils.setField(lowerIdRow, "id", 218);
        lowerIdRow.setType("LMP");
        lowerIdRow.setMeasuringInstruction("DATE");
        lowerIdRow.setValidation(String.valueOf(dateRule.getId()));

        MeasurementType higherIdRow = new MeasurementType();
        ReflectionTestUtils.setField(higherIdRow, "id", 342);
        higherIdRow.setType("LMP");
        higherIdRow.setMeasuringInstruction("date");
        higherIdRow.setValidation(" " + dateRule.getId() + " ");

        MeasurementTypeDao reorderedTypeDao = mock(MeasurementTypeDao.class);
        when(reorderedTypeDao.findByType("LMP")).thenReturn(
                List.of(higherIdRow, lowerIdRow),
                List.of(lowerIdRow, higherIdRow));
        service.setMeasurementTypeDao(reorderedTypeDao);

        String body = "{\"type\":\"LMP\",\"dataField\":\"2026-10-01\",\"dateObserved\":1770000000000}";
        EmbeddedMeasurementTo1 first = service.addMeasurement(mapper.readTree(body), patient);
        entityManager.flush();
        entityManager.clear();

        EmbeddedMeasurementTo1 retry = service.addMeasurement(mapper.readTree(body), patient);
        entityManager.flush();
        entityManager.clear();

        assertThat(first.getMeasuringInstruction()).isEqualTo("DATE");
        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(retry.getMeasuringInstruction()).isEqualTo("DATE");
        assertThat(measurementDao.findByType(patient, List.of("LMP"))).hasSize(1);
    }

    @Test
    @DisplayName("should keep readings distinct when comments differ only by letter case or trailing spaces")
    void shouldStoreDistinctReadings_whenCommentsDifferOnlyByCase() throws Exception {
        prepareReading("BP");
        String lower = "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\","
                + "\"comments\":\"dose 1 mg\",\"dateObserved\":1770000000000}";
        String upper = "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\","
                + "\"comments\":\"dose 1 Mg\",\"dateObserved\":1770000000000}";
        String padded = "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\","
                + "\"comments\":\"dose 1 mg \",\"dateObserved\":1770000000000}";

        EmbeddedMeasurementTo1 first = service.addMeasurement(mapper.readTree(lower), patient);
        entityManager.flush();
        entityManager.clear();
        EmbeddedMeasurementTo1 second = service.addMeasurement(mapper.readTree(upper), patient);
        entityManager.flush();
        entityManager.clear();
        EmbeddedMeasurementTo1 third = service.addMeasurement(mapper.readTree(padded), patient);
        entityManager.flush();
        entityManager.clear();
        EmbeddedMeasurementTo1 retrySecond = service.addMeasurement(mapper.readTree(upper), patient);

        assertThat(second.getId()).isNotEqualTo(first.getId());
        assertThat(third.getId()).isNotIn(first.getId(), second.getId());
        assertThat(second.getComments()).isEqualTo("dose 1 Mg");
        assertThat(third.getComments()).isEqualTo("dose 1 mg ");
        assertThat(retrySecond.getId()).isEqualTo(second.getId());
        assertThat(measurementDao.findByType(patient, List.of("BP")))
                .hasSize(3)
                .extracting(Measurement::getComments)
                .containsExactlyInAnyOrder("dose 1 mg", "dose 1 Mg", "dose 1 mg ");
    }

    @Test
    @DisplayName("should preserve exact decimal limits and refuse out-of-range readings without storing or auditing them")
    void shouldRespectDecimalLimits_whenValuesRoundToTheSameDouble() throws Exception {
        prepareReading("BP");
        Validations range = new Validations();
        range.setName("FAKE decimal range");
        range.setNumeric(true);
        range.setMinValue(0.1);
        range.setMaxValue(0.3);
        validationsDao.persist(range);
        MeasurementType type = new MeasurementType();
        type.setType("FAKEDEC");
        type.setTypeDisplayName("FAKEDEC");
        type.setTypeDescription("FAKE decimal test");
        type.setMeasuringInstruction("test");
        type.setValidation(range.getId().toString());
        measurementTypeDao.persist(type);
        entityManager.flush();
        entityManager.clear();

        for (String value : List.of("0.099999999999999999", "0.300000000000000001")) {
            ObjectNode body = mapper.createObjectNode().put("type", "FAKEDEC").put("dataField", value);
            RestBadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(body, patient),
                    RestBadRequestException.class);
            assertThat(refused).isNotNull();
            assertThat(refused.getResponse().getBody())
                    .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.MAP)
                    .containsEntry("code", "VALUE_REJECTED");
        }
        entityManager.flush();
        assertThat(measurementDao.findByType(patient, List.of("FAKEDEC"))).isEmpty();
        org.springframework.jdbc.core.JdbcTemplate jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM log WHERE demographic_no = ? AND action = ?",
                Integer.class, patient, "MeasurementManager.addMeasurement")).isZero();

        for (String value : List.of("0.1", "0.300")) {
            service.addMeasurement(mapper.createObjectNode().put("type", "FAKEDEC").put("dataField", value), patient);
        }
        entityManager.flush();
        entityManager.clear();
        assertThat(measurementDao.findByType(patient, List.of("FAKEDEC")))
                .extracting(Measurement::getDataField).containsExactlyInAnyOrder("0.1", "0.300");
    }
}
