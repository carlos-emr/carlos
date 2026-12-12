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
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsLegacyProjectionService;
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
 * manager are the real ones (wrapped in an annotation-driven Spring transactional proxy), so the
 * write is persisted, audited under the patient, and read back through
 * {@code POST /measurements/{demographicNo}} after clearing the persistence context.</p>
 *
 * @since 2026-11-28
 */
@Tag("integration")
@Tag("rest")
@Tag("measurement")
@Tag("create")
@Tag("read")
@DisplayName("MeasurementService write then read against the database")
@Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
class MeasurementServiceWriteReadIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";
    private static final String CLIENT_IP = "198.51.100.24";

    @Autowired
    private MeasurementDao measurementDao;
    @Autowired
    private io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao measurementsExtDao;
    private MeasurementManagerImpl targetManager;
    @Autowired
    private MeasurementTypeDao measurementTypeDao;
    @Autowired
    private ValidationsDao validationsDao;
    @Autowired
    private DemographicDao demographicDao;
    @Autowired
    private io.github.carlos_emr.carlos.commn.dao.OscarLogDao oscarLogDao;
    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;
    @Autowired
    private javax.sql.DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final ObjectMapper mapper = new ObjectMapper();
    private Object priorOscarLogDao;
    private MeasurementService service;
    private int patient;

    @BeforeEach
    void setUp() {
        priorOscarLogDao = ReflectionTestUtils.getField(io.github.carlos_emr.carlos.log.LogAction.class, "oscarLogDao");
        ReflectionTestUtils.setField(io.github.carlos_emr.carlos.log.LogAction.class, "oscarLogDao", oscarLogDao);
        Validations bloodPressure = new Validations();
        bloodPressure.setName("Blood Pressure");
        bloodPressure.setRegularExp("[0-9]{2,3}/{1}[0-9]{2,3}");
        validationsDao.persist(bloodPressure);

        for (MeasurementType existing : measurementTypeDao.findByType("BP")) {
            measurementTypeDao.remove(existing.getId());
        }
        MeasurementType bp = new MeasurementType();
        bp.setType("BP");
        bp.setTypeDisplayName("BP");
        bp.setTypeDescription("Blood Pressure");
        bp.setMeasuringInstruction("sitting position");
        bp.setValidation(String.valueOf(bloodPressure.getId()));
        measurementTypeDao.persist(bp);

        Demographic demographic = new Demographic();
        demographic.setFirstName("FAKE-Reading");
        demographic.setLastName("FAKE-Measurement6136");
        demographic.setPrefName("");
        demographic.setSex("U");
        demographic.setProviderNo(PROVIDER_NO);
        entityManager.persist(demographic);
        entityManager.flush();
        patient = demographic.getDemographicNo();

        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), eq("_measurement"), anyString(), anyString()))
                .thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(patient))).thenReturn(true);

        targetManager = org.mockito.Mockito.spy(new MeasurementManagerImpl());
        ReflectionTestUtils.setField(targetManager, "measurementsExtDao", measurementsExtDao);
        ReflectionTestUtils.setField(targetManager, "measurementDao", measurementDao);
        targetManager.setDemographicDao(demographicDao);
        org.springframework.aop.framework.ProxyFactory proxyFactory =
                new org.springframework.aop.framework.ProxyFactory(targetManager);
        proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice(new org.springframework.transaction.interceptor.TransactionInterceptor(
                transactionManager,
                new org.springframework.transaction.annotation.AnnotationTransactionAttributeSource()));
        io.github.carlos_emr.carlos.managers.MeasurementManager proxiedManager =
                (io.github.carlos_emr.carlos.managers.MeasurementManager) proxyFactory.getProxy();

        io.github.carlos_emr.carlos.commn.model.Provider provider =
                new io.github.carlos_emr.carlos.commn.model.Provider();
        provider.setProviderNo(PROVIDER_NO);
        LoggedInInfo caller = new LoggedInInfo();
        caller.setLoggedInProvider(provider);
        caller.setIp(CLIENT_IP);

        service = new MeasurementService() {
            @Override
            protected LoggedInInfo getLoggedInInfo() {
                return caller;
            }
        };
        service.setSecurityInfoManager(security);
        service.setMeasurementManager(proxiedManager);
        service.setDemographicDao(demographicDao);
        service.setMeasurementTypeDao(measurementTypeDao);
        service.setValidationsDao(validationsDao);
        service.setCdsLegacyProjectionService(mock(CdsLegacyProjectionService.class));
    }

    @org.junit.jupiter.api.AfterEach
    void restoreOscarLogDao() {
        ReflectionTestUtils.setField(io.github.carlos_emr.carlos.log.LogAction.class, "oscarLogDao", priorOscarLogDao);
    }

    @Test
    @DisplayName("should keep both Toronto fall-back instants distinct across a flush, retries and a fresh read")
    void shouldKeepExactInstants_whenTheSameWallClockHourOccursTwice() throws Exception {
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
        var expected = Map.of(undated.getId(), first, earlier.getId(), first, later.getId(), second,
                enteredOnly.getId(), 1_770_000_000_000L, neither.getId(), ordinary);
        for (var row : readings) {
            assertThat(row.getDateObserved().getTime()).isEqualTo(expected.get(row.getId()));
            boolean earlyEntry = row.getId().equals(undated.getId()) || row.getId().equals(enteredOnly.getId());
            assertThat(row.getCreateDate().getTime()).isEqualTo(earlyEntry ? first : ordinary);
        }
    }

    @Test
    @DisplayName("should persist a seeded-rule blood pressure, audit it with caller provider and IP, and return wire snapshots")
    void shouldReadBackMeasurement_whenRecordedThroughWriteEndpoint() throws Exception {
        long observed = 1_770_000_000_000L;
        EmbeddedMeasurementTo1 written = service.addMeasurement(mapper.readTree(
                "{\"type\":\"BP\",\"dataField\":\"122/80\",\"measuringInstruction\":\"sitting position\","
                        + "\"comments\":\"FAKE reading\",\"dateObserved\":" + observed + "}"), patient);

        assertThat(written.getId()).isNotNull();
        assertThat(written.getCreateDate().getTime() % 1000L).isZero();
        entityManager.flush();
        entityManager.clear();

        MeasurementResponse read = service.getMeasurements(
                (ObjectNode) mapper.readTree("{\"types\":[\"BP\"]}"), patient);
        List<EmbeddedMeasurementTo1> snapshots = read.getMeasurementSnapshots().values().stream()
                .flatMap(List::stream).toList();
        assertThat(snapshots).singleElement().satisfies(reading -> {
            assertThat(reading.getId()).isEqualTo(written.getId());
            assertThat(reading.getDemographicId()).isEqualTo(patient);
            assertThat(reading.getType()).isEqualTo("BP");
            assertThat(reading.getMeasuringInstruction()).isEqualTo("sitting position");
            assertThat(reading.getDataField()).isEqualTo("122/80");
            assertThat(reading.getComments()).isEqualTo("FAKE reading");
            assertThat(reading.getProviderNo()).isEqualTo(PROVIDER_NO);
            assertThat(reading.getDateObserved().getTime()).isEqualTo(observed);
            assertThat(reading.getCreateDate().getTime()).isEqualTo(written.getCreateDate().getTime());
        });

        org.springframework.jdbc.core.JdbcTemplate jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        Map<String, Object> audit = jdbc.queryForMap(
                "SELECT action, provider_no, ip, contentId FROM log WHERE demographic_no = ? AND action = ?",
                patient, "MeasurementManager.addMeasurement");
        assertThat(audit)
                .containsEntry("provider_no", PROVIDER_NO)
                .containsEntry("ip", CLIENT_IP)
                .containsEntry("contentId", String.valueOf(written.getId()));
    }

    @Test
    @DisplayName("should resolve and store the single configured instruction when measuringInstruction is omitted")
    void shouldStoreConfiguredInstruction_whenInstructionOmittedForSingleInstructionType() throws Exception {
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
        BadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(omitted, patient),
                BadRequestException.class);
        assertThat(refused).isNotNull();
        assertThat(refused.getResponse().getEntity())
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
    @DisplayName("should store a retried dated reading once after L1 cache clear and audit the retry access")
    void shouldStoreOnce_whenDatedRequestIsRepeated() throws Exception {
        String body = "{\"type\":\"BP\",\"dataField\":\"118/76\",\"measuringInstruction\":\"sitting position\","
                + "\"dateObserved\":1770000000000}";
        EmbeddedMeasurementTo1 first = service.addMeasurement(mapper.readTree(body), patient);
        entityManager.flush();
        entityManager.clear();

        EmbeddedMeasurementTo1 retry = service.addMeasurement(mapper.readTree(body), patient);
        entityManager.flush();
        entityManager.clear();

        assertThat(retry.getId()).isEqualTo(first.getId());
        assertThat(retry.getDateObserved().getTime()).isEqualTo(1_770_000_000_000L);
        assertThat(measurementDao.findByType(patient, List.of("BP"))).hasSize(1);

        org.springframework.jdbc.core.JdbcTemplate jdbc = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM log WHERE demographic_no = ? AND action = ?",
                Integer.class, patient, "MeasurementManager.addMeasurement")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM log WHERE demographic_no = ? AND action = ?",
                Integer.class, patient, "MeasurementManager.addMeasurementUnlessStored.existing")).isEqualTo(1);
    }

    @Test
    @DisplayName("should deduplicate a dated retry against the real manager when equivalent configured rows return in reversed order")
    void shouldDeduplicateDatedRetry_whenEquivalentConfiguredRowsReturnInReverseOrder() throws Exception {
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
            BadRequestException refused = catchThrowableOfType(() -> service.addMeasurement(body, patient),
                    BadRequestException.class);
            assertThat(refused).isNotNull();
            assertThat(refused.getResponse().getEntity())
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

    @Test
    @DisplayName("should refuse a value the seeded blood pressure rule rejects and store nothing")
    void shouldStoreNothing_whenValueViolatesSeededRule() throws Exception {
        var body = mapper.readTree(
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
