/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.CLSHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.DefaultGenericHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Filing of the versions of a generic (non-CML) HL7 report as measurements, against real DAOs, the
 * real chain query and the real generic handler.
 *
 * <p>A source without revision evidence has its versions ordered for display by the count of final
 * results. A correction counts fewer of them than the report it corrects (its corrected result has
 * status C), so it sorts first; the guard added for CML then took it for a late delivery of history
 * and never filed its values. The newest delivery is now the current version for these sources, and
 * it replaces every other version's measurements.</p>
 */
@Tag("integration")
@Tag("lab")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds legacy HL7 static DAOs to the real test context")
@DisplayName("Generic HL7 report versions in measurement filing and review")
class GenericLabVersionFilingIntegrationTest extends CarlosTestBase {
    /** No handler is configured for this type, so the factory reads it with the generic handler. */
    private static final String TYPE = "SYNTHETIC-GENERIC";

    @Autowired PlatformTransactionManager transactions;
    @Autowired PatientLabRoutingDao patients;
    @Autowired ProviderLabRoutingDao providers;
    @Autowired MrpRoutingService matching;
    @Autowired MeasurementDao measurements;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired DemographicDao demographics;
    @Autowired LabMeasurementFilingService filing;
    @Autowired LabMeasurementFilingQueueDao filingQueue;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private final List<Integer> reports = new ArrayList<>();
    private TransactionTemplate tx;
    private int patient;
    private Integer secondPatient;
    private String accession;
    private String oldFilter;

    @BeforeEach
    void prepareFixtures() throws Exception {
        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // A unit test may have initialised the legacy reader first with mocked Spring beans.
        for (Field field : Hl7textResultsData.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                field.setAccessible(true);
                saved.put(field, field.get(null));
                field.set(null, applicationContext.getBean(field.getType()));
            }
        }
        var patientRouting = CommonLabResultData.class.getDeclaredField("patientLabRoutingDao");
        patientRouting.setAccessible(true);
        saved.put(patientRouting, patientRouting.get(null));
        patientRouting.set(null, patients);
        var providerRouting = CommonLabResultData.class.getDeclaredField("providerLabRoutingDao");
        providerRouting.setAccessible(true);
        saved.put(providerRouting, providerRouting.get(null));
        providerRouting.set(null, providers);
        oldFilter = CarlosProperties.getInstance().getProperty("HL7_LAB_MEASUREMENT_FILTER");
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", ".*");
        accession = "GEN-FILING-" + UUID.randomUUID().toString().substring(0, 16);
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                    .executeUpdate();
            patient = createPatient("Synthetic");
        });
    }

    private int createPatient(String firstName) {
        var demo = new Demographic();
        demo.setFirstName(firstName);
        demo.setLastName(accession);
        demo.setPrefName("");
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("02");
        demo.setSex("F");
        demo.setPatientStatus("AC");
        demo.setProviderNo("999998");
        demographics.save(demo);
        return demo.getDemographicNo();
    }

    @AfterEach
    void removeFixtures() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                var ids = em.createQuery("select e.measurementId from MeasurementsExt e where e.keyVal='lab_no' and e.val in ?1", Integer.class)
                        .setParameter(1, reports.stream().map(String::valueOf).toList()).getResultList();
                if (!ids.isEmpty()) {
                    em.createQuery("delete from MeasurementsExt e where e.measurementId in ?1").setParameter(1, ids).executeUpdate();
                    em.createQuery("delete from Measurement m where m.id in ?1").setParameter(1, ids).executeUpdate();
                    em.createQuery("delete from MeasurementsDeleted d where d.originalId in ?1").setParameter(1, ids).executeUpdate();
                }
                if (!reports.isEmpty()) {
                    em.createQuery("delete from ProviderLabRoutingModel p where p.labType='HL7' and p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from PatientLabRouting p where p.labType='HL7' and p.labNo in ?1").setParameter(1, reports).executeUpdate();
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:reports)")
                            .setParameter("reports", reports).executeUpdate();
                    em.createQuery("delete from Hl7TextInfo h where h.labNumber in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from PendingLabMeasurementFiling p where p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextMessage h where h.id in ?1").setParameter(1, reports).executeUpdate();
                }
                var ownedPatients = secondPatient == null ? List.of(patient) : List.of(patient, secondPatient);
                em.createQuery("delete from Demographic d where d.demographicNo in ?1").setParameter(1, ownedPatients).executeUpdate();
            });
        } finally {
            if (oldFilter == null) CarlosProperties.getInstance().remove("HL7_LAB_MEASUREMENT_FILTER");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", oldFilter);
            for (var entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    /**
     * A generic result message. The trigger event is not {@code R01}: the generic handler reads the
     * flat segment list HAPI builds for a structure it does not model.
     *
     * @param observations {@code code=value:status} for each OBX
     */
    private String body(String... observations) {
        String time = "20260310080000";
        StringBuilder body = new StringBuilder("MSH|^~\\&|SYNTHETIC|LAB|CARLOS|TEST|" + time + "||ORU^Z01|SYNTHETIC|P|2.3\r\n"
                + "PID||9999999999|9999999999||FAKE-GENERIC^Workflow||19800102|F\r\n"
                + "ORC|RE||" + accession + "\r\n"
                + "OBR|1||" + accession + "|CHEM^Synthetic panel||" + time + "|" + time + "\r\n");
        for (int i = 0; i < observations.length; i++) {
            String[] code = observations[i].split("=", 2);
            String[] value = code[1].split(":", 2);
            body.append("OBX|").append(i + 1).append("|NM|").append(code[0]).append("^Synthetic result ").append(code[0])
                    .append("||").append(value[0]).append("|mmol/L|3-8||||").append(value[1]).append("|||").append(time).append("\r\n");
        }
        return body.toString();
    }

    /** Stores a report as the uploader does, with the handler's own count of final results, without filing it. */
    private int store(String body) {
        MessageHandler handler = Factory.getHandler(TYPE, body);
        assertThat(handler).isInstanceOf(DefaultGenericHandler.class);
        return store(TYPE, body, handler, accession);
    }

    private int store(String type, String body, MessageHandler handler, String reportAccession) {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType(type);
        message.setServiceName("Synthetic");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8)));
        messages.persist(message);
        int report = message.getId();
        reports.add(report);
        var info = new Hl7TextInfo();
        info.setLabNumber(report);
        info.setAccessionNumber(reportAccession);
        info.setFillerOrderNum(handler.getFillerOrderNumber());
        info.setFirstName(handler.getFirstName());
        info.setLastName(handler.getLastName());
        info.setHealthNumber(handler.getHealthNum());
        info.setObrDate("2026-03-10 08:00:00");
        info.setReportStatus("F");
        info.setSendingFacility(handler.getPatientLocation());
        // What orders the chain: the generic handler counts only results with status F.
        info.setFinalResultCount(handler.getOBXFinalResultCount());
        infos.persist(info);
        return report;
    }

    /** Stores, routes and schedules the filing in the order {@code MessageUploader} does. */
    private int ingest(String... observations) {
        return tx.execute(transaction -> storeAndQueue(observations));
    }

    private int storeAndQueue(String... observations) {
        int report = store(body(observations));
        patients.persist(new PatientLabRouting(report, "HL7", patient));
        Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(patient));
        return report;
    }

    private List<String> filed() {
        return filedFor(patient);
    }

    private List<String> filedFor(int patientNo) {
        return tx.execute(status -> measurements.findByDemographicNo(patientNo).stream()
                .map(Measurement::getDataField).sorted().toList());
    }

    private long archived() {
        return tx.execute(status -> em.createQuery("select count(d) from MeasurementsDeleted d where d.demographicNo=?1", Long.class)
                .setParameter(1, patient).getSingleResult());
    }

    private int finalResults(int report) {
        return tx.execute(status -> infos.findLabId(report).getFinalResultCount());
    }

    private int routeForReview(String report, int patientNo) {
        int id = store(report);
        patients.persist(new PatientLabRouting(id, "HL7", patientNo));
        var route = new ProviderLabRoutingModel();
        route.setLabNo(id);
        route.setLabType("HL7");
        route.setProviderNo("999998");
        route.setStatus("N");
        route.setTimestamp(new java.util.Date());
        providers.persist(route);
        return id;
    }

    private String reviewStatus(int id) {
        return tx.execute(status -> providers.findByLabNoAndLabTypeAndProviderNo(id, "HL7", "999998")
                .getFirst().getStatus());
    }

    private CommonLabResultData.ReportChainUpdate review(int id) {
        return CommonLabResultData.updateReportStatusWithOlderVersionsDetailed(
                id, "999998", 'A', "Reviewed", "HL7", false, null);
    }

    @ParameterizedTest
    @CsvSource({"false,true", "true,false", "true,true"})
    void shouldAuthorizeTheLockedChartBeforeAcknowledgingEitherVersion(boolean labWrite, boolean chartAccess)
            throws Exception {
        int[] pair = tx.execute(status -> new int[] {
                routeForReview(body("7010=5.1:F"), patient),
                routeForReview(body("7010=9.7:F"), patient)
        });
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(actor, "_lab", "w", Integer.toString(patient))).thenReturn(labWrite);
        when(security.isAllowedAccessToPatientRecord(actor, patient)).thenReturn(chartAccess);
        var writeService = writeService(security);

        if (labWrite && chartAccess) {
            assertThat(writeService.updateReviewedReportStatus(pair[1], actor, 'A', "Reviewed",
                    "HL7", false, null).clearedCount()).isEqualTo(2);
            assertThat(reviewStatus(pair[0])).isEqualTo("F");
            assertThat(reviewStatus(pair[1])).isEqualTo("A");
        } else {
            assertThatThrownBy(() -> writeService.updateReviewedReportStatus(
                    pair[1], actor, 'A', "Reviewed", "HL7", false, null)).isInstanceOf(SecurityException.class);
            assertThat(reviewStatus(pair[0])).isEqualTo("N");
            assertThat(reviewStatus(pair[1])).isEqualTo("N");
        }
    }

    private CommonLabResultWriteService writeService(SecurityInfoManager security) {
        return new CommonLabResultWriteService(
                patients,
                providers,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DocumentDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToProviderDao.class),
                applicationContext.getBean(io.github.carlos_emr.carlos.hospitalReportManager.service.HrmProviderRoutingService.class),
                security,
                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.TableModificationDao.class),
                transactions);
    }

    @ParameterizedTest
    @CsvSource({"true,9123456782", "true,9123456781", "true,''", "false,9123456782"})
    void shouldLeaveUnrelatedReportNew_whenAccessionReused(boolean differentChart, String secondHin) {
        int[] pair = tx.execute(status -> {
            if (differentChart) secondPatient = createPatient("Second");
            int first = routeForReview(body("7010=5.1:F").replace("9999999999", "9123456781"), patient);
            int second = routeForReview(body("7010=9.7:F").replace("9999999999", secondHin),
                    differentChart ? secondPatient : patient);
            return new int[] {first, second};
        });

        assertThat(review(pair[1])).isEqualTo(new CommonLabResultData.ReportChainUpdate(1, List.of(pair[1]),
                Integer.toString(differentChart ? secondPatient : patient)));
        assertThat(reviewStatus(pair[0])).isEqualTo("N");
        assertThat(reviewStatus(pair[1])).isEqualTo("A");
    }

    @ParameterizedTest
    @CsvSource({"9123456781,9123456781,F", "9123456781,'',N", "'','',N"})
    void shouldRequireTheSameSourceHealthNumber_whenBothReportsAreUnmatched(
            String firstHin, String secondHin, String expectedStatus) {
        int[] pair = tx.execute(status -> new int[] {
                routeForReview(body("7010=5.1:F").replace("9999999999", firstHin), PatientLabRoutingDao.UNMATCHED),
                routeForReview(body("7010=9.7:F").replace("9999999999", secondHin), PatientLabRoutingDao.UNMATCHED)
        });

        assertThat(review(pair[1]).patient()).isNull();
        assertThat(reviewStatus(pair[0])).isEqualTo(expectedStatus);
        assertThat(reviewStatus(pair[1])).isEqualTo("A");
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void shouldFileOnlyEarlierDeliveries_whenCorrectionSortsFirstForDisplay(boolean reviewCorrection) {
        int[] pair = tx.execute(status -> new int[] {
                routeForReview(body("7010=5.1:F", "7020=6.2:F"), patient),
                routeForReview(body("7010=5.1:F", "7020=12.7:C"), patient)
        });
        int original = pair[0];
        int correction = pair[1];
        assertThat(Hl7textResultsData.getMatchingLabs(String.valueOf(original))).isEqualTo(correction + "," + original);

        var result = review(reviewCorrection ? correction : original);
        assertThat(result.clearedCount()).isEqualTo(reviewCorrection ? 2 : 1);
        assertThat(result.affectedVersionIds()).isEqualTo(reviewCorrection ? List.of(original, correction) : List.of(original));
        assertThat(reviewStatus(original)).isEqualTo(reviewCorrection ? "F" : "A");
        assertThat(reviewStatus(correction)).isEqualTo(reviewCorrection ? "A" : "N");
    }

    @Test
    @DisplayName("should file a correction with fewer final results and archive the original's values")
    void shouldFileTheCorrection_whenItCountsFewerFinalResultsThanTheOriginal() {
        int original = ingest("7010=5.1:F", "7020=6.2:F", "7030=7.3:F", "7040=8.4:F", "7050=9.5:F");
        assertThat(filed()).containsExactly("5.1", "6.2", "7.3", "8.4", "9.5");

        int correction = ingest("7010=5.1:F", "7020=6.2:F", "7030=7.3:F", "7040=8.4:F", "7050=12.7:C");

        // The correction sorts before the original in the display order, which this fix leaves alone ...
        assertThat(finalResults(original)).isEqualTo(5);
        assertThat(finalResults(correction)).isEqualTo(4);
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(correction))).isEqualTo(correction + "," + original);
        // ... and it is still the newest delivery: flowsheets get the corrected value, not 9.5.
        assertThat(filed()).containsExactly("12.7", "5.1", "6.2", "7.3", "8.4");
        assertThat(archived()).isEqualTo(5);
    }

    @Test
    void shouldFileEachPatientInTheSameUpload_whenTwoReportsReuseAnAccession() {
        secondPatient = tx.execute(status -> createPatient("Second"));
        int[] batch = LabMeasurementFilingService.executeWithFiling(tx, status -> {
            int first = storeAndQueue("7010=5.1:F");
            int second = store(body("7010=6.2:F"));
            patients.persist(new PatientLabRouting(second, "HL7", secondPatient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(second), secondPatient.toString());
            return new int[]{first, second};
        });

        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(batch[0])))
                .isEqualTo(Integer.toString(batch[0]));
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(Integer.toString(batch[1])).labIds())
                .isEqualTo(Integer.toString(batch[1]));
        assertThat(filed()).containsExactly("5.1");
        assertThat(filedFor(secondPatient)).containsExactly("6.2");
        assertThat(filingQueue.find(batch[0])).isNull();
        assertThat(filingQueue.find(batch[1])).isNull();
    }

    @Test
    void shouldArchiveTheOriginalClsReading_whenAnotherPatientsReportSharesTheCorrectionAccession() {
        secondPatient = tx.execute(status -> createPatient("Second"));
        LabMeasurementFilingService.executeWithFiling(tx, status ->
                queueCls(patient, accession + "-original", "5.1", "F"));
        assertThat(filed()).containsExactly("5.1");

        LabMeasurementFilingService.executeWithFiling(tx, status -> {
            queueCls(patient, accession, "12.7", "C");
            return queueCls(secondPatient, accession, "6.2", "F");
        });

        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
        assertThat(filedFor(secondPatient)).containsExactly("6.2");
    }

    private int queueCls(int patientNo, String reportAccession, String value, String status) {
        // CLS reads the filler order from OBR-3 and the accession from OBR-20.
        String body = "MSH|^~\\&|Reports|CLS|||20260310120000||ORU^R01|SYNTHETIC|P|2.3\r"
                + "PID|1||" + patientNo + "||Synthetic^Workflow||19800102|F\r"
                + "OBR|1||" + accession + "|CHEM^Synthetic panel|||20260310120000"
                + "|".repeat(13) + reportAccession + "\r"
                + "OBX|1|NM|7010^Glucose||" + value + "|mmol/L|3-8||||" + status + "\r";
        MessageHandler handler = Factory.getHandler("CLS", body);
        assertThat(handler).isInstanceOf(CLSHandler.class);
        assertThat(handler.getAccessionNum()).isEqualTo(reportAccession);
        assertThat(handler.getFillerOrderNumber()).isEqualTo(accession);
        int report = store("CLS", body, handler, handler.getAccessionNum());
        patients.persist(new PatientLabRouting(report, "HL7", patientNo));
        Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(patientNo));
        return report;
    }

    @Test
    void shouldShowTheSelectedPathLabResult_whenTwoTestsShareACode() {
        String body = "MSH|^~\\&|PATHL7|QALAB|CARLOS|TEST|20260310080000||ORU^R01|HISTORY|P|2.3\r"
                + "PID||9999999999|" + accession + "||FAKE^SYNTHETIC||19800102|F\r"
                + "ORC|RE||" + accession + "\r"
                + "OBR|1||" + accession + "|CHEM^Synthetic panel|||20260310080000\r"
                + "OBX|1|NM|LOC01^Panel A^L||11|x|1-50|N|||F\r"
                + "OBX|2|NM|LOC01^Panel B^L||22|y|10-20|H|||F\r";
        int report = tx.execute(status -> {
            MessageHandler handler = Factory.getHandler("PATHL7", body);
            int lab = store("PATHL7", body, handler, accession);
            patients.persist(new PatientLabRouting(lab, "HL7", patient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(lab), Integer.toString(patient));
            return lab;
        });

        tx.executeWithoutResult(status -> {
            var handler = Factory.getHandler(Integer.toString(report));
            String name = MessageHandler.displayName(handler, 0, 1, "Unnamed test");
            assertThat(name).isEqualTo("Panel B");
            var rows = CommonLabTestValues.findValuesForTest("HL7", patient, name, handler.getOBXIdentifier(0, 1));
            assertThat(rows).singleElement().satisfies(row -> assertThat(row)
                    .containsEntry("testName", "Panel B").containsEntry("result", "22")
                    .containsEntry("units", "y").containsEntry("range", "10-20")
                    .containsEntry("abn", "H").containsEntry("measurementFlag", "A")
                    .containsEntry("lab_no", Integer.toString(report)));
        });
    }

    @Test
    void shouldKeepTheLowFlagAndItsSource_whenAGenericReportRepeatsObx8() {
        tx.executeWithoutResult(status -> {
            int report = store(body("7010=1.2:F").replace("|3-8||||F", "|3-8|N~LL|||F"));
            patients.persist(new PatientLabRouting(report, "HL7", patient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(patient));
        });
        assertThat(filed()).containsExactly("1.2");
        tx.executeWithoutResult(status -> {
            var flags = em.createQuery("""
                    select e.val from MeasurementsExt e join Measurement m on m.id=e.measurementId
                    where m.demographicId=:patient and e.keyVal in ('abnormal', 'abnormal_source')
                    """, String.class).setParameter("patient", patient).getResultList();
            assertThat(flags).containsExactlyInAnyOrder("L", "N~LL");
        });
    }

    @Test
    void shouldRetainSourceFlagsAndInterpretations_whenClsResultsAreFiledAndReadByTheCumulativeView() {
        List<String> flags = List.of("AA", "C", "H", "HH", "L", "LL", "<", ">", "N", "", "UNLISTED", "low", "N~AA", "LL~N", "N~N", "N~UNLISTED");
        List<String> expected = List.of("A", "A", "A", "A", "L", "L", "L", "A", "N", "U", "U", "L", "A", "L", "N", "U");
        StringBuilder body = new StringBuilder("MSH|^~\\&|CLS|QALAB|CARLOS|TEST|20260310080000||ORU^R01|FLAGS|P|2.3\r"
                + "PID||9999999999|" + accession + "||FAKE^RESULT||19800102|F\r"
                + "OBR|1||" + accession + "|CHEM^Synthetic panel|||20260310080000\r");
        for (int i = 0; i < flags.size(); i++) {
            body.append("OBX|").append(i + 1).append("|NM|QAFLAG").append(i).append("^Synthetic test||")
                    .append(i + 10).append("|mmol/L|3-8|").append(flags.get(i)).append("|||F|||20260310080000\r");
        }
        int report = tx.execute(status -> {
            MessageHandler handler = Factory.getHandler("CLS", body.toString());
            assertThat(handler).isInstanceOf(CLSHandler.class);
            int lab = store("CLS", body.toString(), handler, handler.getAccessionNum());
            patients.persist(new PatientLabRouting(lab, "HL7", patient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(lab), Integer.toString(patient));
            return lab;
        });

        tx.executeWithoutResult(status -> {
            for (int i = 0; i < flags.size(); i++) {
                String loinc = "Q" + patient + "-" + i;
                var map = new io.github.carlos_emr.carlos.commn.model.MeasurementMap();
                map.setLabType("CLS");
                map.setName("Synthetic test");
                map.setIdentCode("QAFLAG" + i);
                map.setLoincCode(loinc);
                em.persist(map);
                var rows = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues.findValuesByLoinc(Integer.toString(patient), loinc);
                assertThat(rows).as("cumulative result %s", flags.get(i)).hasSize(1);
                assertThat(rows.getFirst()).containsEntry("abn", expected.get(i)).containsEntry("lab_no", Integer.toString(report))
                        .containsEntry("result", Integer.toString(i + 10));
                var detail = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues.findValuesForTest(
                        "HL7", patient, "Synthetic test", "QAFLAG" + i);
                assertThat(detail).hasSize(1);
                assertThat(detail.getFirst()).containsEntry("abn", flags.get(i)).containsEntry("measurementFlag", expected.get(i));
                var raw = em.createQuery("""
                        select e.val from MeasurementsExt e join Measurement m on m.id=e.measurementId
                        where m.demographicId=:patient and m.dataField=:reading and e.keyVal='abnormal_source'
                        """, String.class).setParameter("patient", patient).setParameter("reading", Integer.toString(i + 10)).getResultList();
                assertThat(raw).containsExactlyElementsOf(flags.get(i).isEmpty() ? List.of() : List.of(flags.get(i)));
            }
            status.setRollbackOnly(); // temporary dictionary mappings
        });
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"9999999999", ""})
    void shouldFileOnlyCurrentDynacareReadings_andKeepUnrelatedPatientsOutsideTheAccession(String health) {
        String original = "MSH|^~\\&|GDML|QALAB|CARLOS|TEST|20260310080000||ORU^R01|ORIG|P|2.3\r"
                + "PID||" + health + "|" + accession + "||FAKE^SYNTHETIC||19800102|F\r"
                + "OBR|1|PLACER|" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000\r"
                + "OBX|1|NM|QAGLU^Glucose||5|mmol/L|3-8|N|||F|||20260310080000\r";
        String correction = original.replace("|ORIG|", "|CORR|").replace("|5|mmol/L|3-8|N|||F", "|12|mmol/L|3-8|AA|||C")
                + "OBX|2|NM|QASOD^Sodium||145|mmol/L|135-145|N|||F|||20260310080000\r";
        int first = ingestDynacare(original, patient);
        secondPatient = tx.execute(status -> createPatient("Other"));
        int unrelated = ingestDynacare(original.replace("PID||" + health + "|", "PID||8888888888|")
                .replace("|5|mmol/L", "|6|mmol/L"), secondPatient);
        int revised = ingestDynacare(correction, patient);
        int repeatedCorrection = ingestDynacare(correction, patient);
        ingestDynacare(original, patient);
        String resend = original.replace("|ORIG|", "|RESEND|").replace("20260310080000||ORU", "20260311090000||ORU");
        assertThat(resend).isNotEqualTo(original);
        int repeated = ingestDynacare(resend, patient);
        assertThat(filed()).containsExactly("12", "145");
        assertThat(filedFor(secondPatient)).containsExactly("6");
        tx.executeWithoutResult(status -> {
            assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(unrelated))).isEqualTo(Integer.toString(unrelated));
            String[] chain = Hl7textResultsData.getMatchingLabs(Integer.toString(repeated)).split(",");
            assertThat(Hl7textResultsData.currentMeasurementVersion(chain)).isEqualTo(Integer.toString(revised));
            // A resend of the old panel cannot acknowledge its correction. A resend of the
            // correction can include earlier deliveries of this patient's report.
            assertThat(Hl7textResultsData.getMatchingLabsForReview(Integer.toString(repeated)))
                    .isEqualTo(Integer.toString(repeated));
            assertThat(Hl7textResultsData.getMatchingLabsForReview(Integer.toString(repeatedCorrection)).split(","))
                    .containsExactly(Integer.toString(first), Integer.toString(revised), Integer.toString(repeatedCorrection));
            assertThat(infos.findLabId(revised).getResultStatus()).isEqualTo("A");
            assertThat(Factory.getHandler(Integer.toString(repeated)).getOBRCount()).isEqualTo(2);
            assertThat(Factory.getHandler(Integer.toString(first)).getOBXResult(0, 0)).isEqualTo("5");
            assertThat(Factory.getHandler(Integer.toString(revised)).getOBXAbnormalFlag(1, 0)).isEqualTo("AA");
            var detail = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues.findValuesForTest("HL7", patient, "Glucose", "QAGLU");
            assertThat(detail).singleElement().satisfies(row -> assertThat(row)
                    .containsEntry("result", "12").containsEntry("measurementFlag", "A"));
        });
    }

    @Test
    void shouldIgnoreAnotherRoutedChart_whenSourceAccessionFacilityAndHealthNumberAreReused() {
        String first = "MSH|^~\\&|GDML|QALAB|CARLOS|TEST|20260310080000||ORU^R01|ONE|P|2.3\r"
                + "PID||9999999999|" + accession + "||FIRST^SYNTHETIC||19800304|F\r"
                + "OBR|1|PLACER|" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000\r"
                + "OBX|1|NM|QAGLU^Glucose||5|mmol/L|3-8|N|||F|||20260310080000\r";
        secondPatient = tx.execute(status -> createPatient("Other"));
        int original = ingestDynacare(first, secondPatient);
        String other = first.replace("|ONE|", "|TWO|").replace("FIRST^SYNTHETIC||19800304", "SECOND^SYNTHETIC||19800901")
                .replace("QAGLU^Glucose||5", "QASOD^Sodium||145");
        tx.executeWithoutResult(status -> assertThat(Factory.getHandler("GDML", other).getOBRCount()).isOne());
        int incoming = ingestDynacare(other, patient);
        assertThat(filed()).containsExactly("145");
        assertThat(filedFor(secondPatient)).containsExactly("5");
        tx.executeWithoutResult(status -> {
            assertThat(Factory.getHandler(Integer.toString(incoming)).getOBRCount()).isOne();
            assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(original))).isEqualTo(Integer.toString(original));
        });
    }

    private int ingestDynacare(String body, int chart) {
        return tx.execute(status -> {
            int lab = storeRoutedDynacare(body, chart);
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(lab), Integer.toString(chart));
            return lab;
        });
    }

    private int storeRoutedDynacare(String body, int chart) {
        var handler = Factory.getHandler("GDML", body);
        assertThat(handler).isInstanceOf(io.github.carlos_emr.carlos.lab.ca.all.parsers.GDMLHandler.class);
        int lab = store("GDML", body, handler, handler.getAccessionNum());
        // MessageUploader stores MSH-7 when the delivering order has no OBR-7.
        String serviceDate = handler.getServiceDate();
        infos.findLabId(lab).setObrDate(serviceDate.isEmpty() ? handler.getMsgDate() : serviceDate);
        patients.persist(new PatientLabRouting(lab, "HL7", chart));
        return lab;
    }

    @Test
    void shouldKeepEarlierAbnormalResults_whenTheNextDynacarePartHasNoObr7() {
        ingestDynacare(dynacareReading("FIRST", "QAGLU^Glucose", "12").replace("|3-8|N|", "|3-8|H|"), patient);
        assertThat(filed()).containsExactly("12");

        String incoming = dynacareReading("SECOND", "QAK^Potassium", "4.3")
                .replace("panel||20260310080000|20260310080000\r", "panel||20260310080000|\r")
                .replace("|20260310080000||ORU", "|20260310090000||ORU");
        int latest = ingestDynacare(incoming, patient);

        assertThat(filed()).containsExactlyInAnyOrder("12", "4.3");
        assertThat(infos.findLabId(latest).getResultStatus()).isEqualTo("A");
        tx.executeWithoutResult(status -> {
            var report = Factory.getHandler(Integer.toString(latest));
            assertThat(report.getOBRCount()).isEqualTo(2);
            assertThat(report.getTimeStamp(1, 0)).isEqualTo("2026-03-10 08:00:00");
        });
    }

    @Test
    void shouldRecheckPartOwnership_whenARouteChangesAfterTheDynacareFilingWasQueued() {
        secondPatient = tx.execute(status -> createPatient("Other"));
        String abnormal = dynacareReading("FIRST", "QAGLU^Glucose", "12").replace("|3-8|N|", "|3-8|H|");
        int prior = tx.execute(status -> storeRoutedDynacare(abnormal, patient));
        int latest = tx.execute(status -> {
            int next = storeRoutedDynacare(dynacareReading("NEXT", "QASOD^Sodium", "145"), patient);
            infos.findLabId(next).setResultStatus("A"); // The initial projection includes the earlier glucose.
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(next), Integer.toString(patient));
            patients.findByLabNoAndLabType(prior, "HL7").getFirst().setDemographicNo(secondPatient);
            return next;
        });
        assertThat(filed()).containsExactly("145");
        assertThat(infos.findLabId(latest).getResultStatus()).isNull();
    }

    @Test
    void shouldClearTheFormerChart_whenItsOnlyDynacareReportMoves() {
        secondPatient = tx.execute(status -> createPatient("Destination"));
        int glucose = ingestDynacare(dynacareReading("ONLY", "QAGLU^Glucose", "12")
                .replace("|3-8|N|", "|3-8|H|"), patient);
        assertThat(filed()).containsExactly("12");
        assertThat(filedFor(secondPatient)).isEmpty();

        tx.executeWithoutResult(status -> {
            var locked = filing.lockDynacareMove(infos.findLabId(glucose));
            patients.findByLabNoAndLabTypeForUpdate(glucose, "HL7").getFirst().setDemographicNo(secondPatient);
            filing.rebuildDynacareMove(locked, glucose, List.of(glucose), Set.of(patient), secondPatient);
        });

        assertThat(filed()).isEmpty();
        assertThat(filedFor(secondPatient)).containsExactly("12");
        assertThat(infos.findLabId(glucose).getResultStatus()).isEqualTo("A");
    }

    @Test
    void shouldRebuildBothCharts_whenAFullyFiledDynacarePartMoves() {
        secondPatient = tx.execute(status -> createPatient("Destination"));
        int glucose = ingestDynacare(dynacareReading("FIRST", "QAGLU^Glucose", "12")
                .replace("|3-8|N|", "|3-8|H|"), patient);
        int sodium = ingestDynacare(dynacareReading("NEXT", "QASOD^Sodium", "145"), patient);
        assertThat(filed()).containsExactly("12", "145");
        assertThat(infos.findLabId(sodium).getResultStatus()).isEqualTo("A");

        tx.executeWithoutResult(status -> {
            var locked = filing.lockDynacareMove(infos.findLabId(sodium));
            patients.findByLabNoAndLabTypeForUpdate(sodium, "HL7").getFirst().setDemographicNo(secondPatient);
            filing.rebuildDynacareMove(locked, sodium, List.of(glucose, sodium), Set.of(patient), secondPatient);
        });

        assertThat(filed()).containsExactly("12");
        assertThat(filedFor(secondPatient)).containsExactly("145");
        assertThat(infos.findLabId(glucose).getResultStatus()).isEqualTo("A");
        assertThat(infos.findLabId(sodium).getResultStatus()).isNull();
    }

    @Test
    void shouldShowSeparateCollectionTimes_whenOneDynacareProjectionHasTwoReadingsOfATest() {
        ingestDynacare(dynacareReading("FIRST", "QAGLU^Glucose", "5"), patient);
        ingestDynacare(dynacareReading("NEXT", "QAGLU^Glucose", "12")
                .replace("|||20260310080000", "|||20260311080000").replace("|3-8|N|", "|3-8|H|"), patient);

        var detail = tx.execute(status -> io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues
                .findValuesForTest("HL7", patient, "Glucose", "QAGLU"));
        assertThat(detail).hasSize(2);
        assertThat(detail.get(0)).containsEntry("result", "12").containsEntry("measurementFlag", "A")
                .containsEntry("collDate", "2026-03-11 08:00:00");
        assertThat(detail.get(1)).containsEntry("result", "5").containsEntry("measurementFlag", "N")
                .containsEntry("collDate", "2026-03-10 08:00:00");
    }

    @Test
    void shouldCompleteTheLatestProjection_whenAnEarlierPartsFilingBecomesVisibleAfterIt() {
        String abnormal = dynacareReading("EARLY", "QAGLU^Glucose", "12").replace("|3-8|N|", "|3-8|H|");
        int earlier = tx.execute(status -> storeRoutedDynacare(abnormal, PatientLabRoutingDao.UNMATCHED));
        int later = ingestDynacare(dynacareReading("LATER", "QASOD^Sodium", "145"), patient);
        assertThat(filed()).containsExactly("145");
        assertThat(infos.findLabId(later).getResultStatus()).isNull();
        tx.executeWithoutResult(status -> {
            patients.findByLabNoAndLabType(earlier, "HL7").getFirst().setDemographicNo(patient);
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(earlier), Integer.toString(patient));
        });
        assertThat(filed()).containsExactly("12", "145");
        assertThat(infos.findLabId(later).getResultStatus()).isEqualTo("A");
    }

    @ParameterizedTest
    @CsvSource({
            "'', 20260310080000, QAGLU^Glucose",
            "20260310080000, '', QAGLU^Glucose",
            "20260310080000.000, '\"\"', QAGLU^Glucose",
            "20260310080000, 20260310080000, QAGLU^Glucose^Glucose fasting"
    })
    void shouldReplaceAnAbnormalReading_whenTheCorrectionUsesTheSameEffectiveTime(
            String initialTime, String correctedTime, String correctedCode) {
        String initial = dynacareReading("FIRST", "QAGLU^Glucose", "12")
                .replace("|N|||F|||20260310080000", "|H|||F|||" + initialTime);
        String correction = dynacareReading("SECOND", correctedCode, "5")
                .replace("|N|||F|||20260310080000", "|N|||C|||" + correctedTime);
        int first = ingestDynacare(initial, patient);
        int revised = ingestDynacare(correction, patient);
        assertThat(filed()).containsExactly("5");
        assertThat(infos.findLabId(revised).getResultStatus()).isNull();
        tx.executeWithoutResult(status -> {
            assertThat(Factory.getHandler(Integer.toString(first)).getOBXResult(0, 0)).isEqualTo("12");
            var detail = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues
                    .findValuesForTest("HL7", patient, "Glucose", "QAGLU");
            assertThat(detail).singleElement().satisfies(row -> assertThat(row)
                    .containsEntry("result", "5").containsEntry("measurementFlag", "N")
                    .containsEntry("collDate", "2026-03-10 08:00:00"));
        });
    }

    @ParameterizedTest
    @CsvSource({"N~AA,A", "N~LL,L", "N~N,N"})
    void shouldPreserveAllDynacareFlags_whenACorrectionRepeatsObx8(String flags, String expected) {
        ingestDynacare(dynacareReading("FIRST", "QAGLU^Glucose", "5"), patient);
        int revised = ingestDynacare(dynacareReading("SECOND", "QAGLU^Glucose", "4")
                .replace("|N|||F|", "|" + flags + "|||C|"), patient);
        assertThat(filed()).containsExactly("4");
        assertThat(infos.findLabId(revised).getResultStatus()).isEqualTo("N".equals(expected) ? null : "A");
        tx.executeWithoutResult(status -> {
            var detail = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues
                    .findValuesForTest("HL7", patient, "Glucose", "QAGLU");
            assertThat(detail).singleElement().satisfies(row -> assertThat(row)
                    .containsEntry("abn", flags).containsEntry("measurementFlag", expected));
            var stored = em.createQuery("""
                    select e.val from MeasurementsExt e join Measurement m on m.id=e.measurementId
                    where m.demographicId=:patient and e.keyVal in ('abnormal', 'abnormal_source')
                    """, String.class).setParameter("patient", patient).getResultList();
            assertThat(stored).containsExactlyInAnyOrder(expected, flags);
        });
    }

    @Test
    void shouldKeepBothReadings_whenTheSameIdentifierUsesDistinctCodingSystems() {
        ingestDynacare(dynacareReading("FIRST", "QAGLU^Glucose^L", "12"), patient);
        ingestDynacare(dynacareReading("SECOND", "QAGLU^Glucose^LN", "5"), patient);
        assertThat(filed()).containsExactly("12", "5");
    }

    private String dynacareReading(String control, String identifier, String value) {
        return "MSH|^~\\&|GDML|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + control + "|P|2.3\r"
                + "PID||9999999999|" + accession + "||FAKE^SYNTHETIC||19800102|F\r"
                + "OBR|1|PLACER|" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000\r"
                + "OBX|1|NM|" + identifier + "||" + value + "|mmol/L|3-8|N|||F|||20260310080000\r";
    }

    @Test
    void shouldKeepEarlierDeliveries_whenALaterDynacarePartHasAnEarlierCollectionTime() {
        String initial = "MSH|^~\\&|GDML|QALAB|CARLOS|TEST|20260310090000||ORU^R01|FIRST|P|2.3\r"
                + "PID||9999999999|" + accession + "||FAKE^SYNTHETIC||19800102|F\r"
                + "OBR|1|PLACER|" + accession + "|CHEM^Synthetic panel||20260310080000|20260310080000\r"
                + "OBX|1|NM|QAGLU^Glucose||5|mmol/L|3-8|N|||F|||20260310080000\r";
        String later = initial.replace("|FIRST|", "|SECOND|").replace("20260310080000", "20260309080000")
                .replace("CHEM^Synthetic panel", "ELEC^Electrolytes").replace("QAGLU^Glucose||5", "QAK^Potassium||4.3");
        int first = ingestDynacare(initial, patient);
        int second = ingestDynacare(later, patient);
        assertThat(filed()).containsExactly("4.3", "5");
        tx.executeWithoutResult(status -> {
            assertThat(Factory.getHandler(Integer.toString(first)).getOBRCount()).isOne();
            assertThat(Factory.getHandler(Integer.toString(second)).getOBRCount()).isEqualTo(2);
        });
    }

    @ParameterizedTest
    @CsvSource({
            "9123456781,9123456782", "9123456781,''", "'',''"
    })
    void shouldKeepAnUnidentifiedOrDifferentPatientsReportSeparate_whenManuallyMatchingAReusedAccession(
            String firstHin, String secondHin) {
        int original = tx.execute(status -> {
            int report = store(body("7010=7:F").replace("9999999999", firstHin));
            patients.persist(new PatientLabRouting(report, "HL7", patient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(patient));
            return report;
        });
        int unrelated = tx.execute(status -> {
            int report = store(body("7010=19:F").replace("9999999999", secondHin));
            patients.persist(new PatientLabRouting(report, "HL7", PatientLabRoutingDao.UNMATCHED));
            return report;
        });
        assertThat(filed()).containsExactly("7");

        matching.matchPatientLab(Integer.toString(original), "HL7", patient, "999998");

        assertThat(filed()).containsExactly("7");
        assertThat(archived()).isZero();
        assertThat(patients.findByLabNoAndLabType(unrelated, "HL7")).extracting(PatientLabRouting::getDemographicNo)
                .containsExactly(PatientLabRoutingDao.UNMATCHED);

        secondPatient = tx.execute(status -> createPatient("Second"));
        matching.matchPatientLab(Integer.toString(unrelated), "HL7", secondPatient, "999998");
        assertThat(filed()).containsExactly("7");
        assertThat(filedFor(secondPatient)).containsExactly("19");
    }

    @Test
    void shouldReplayACommittedCorrectionExactlyOnce_whenTheProcessStopsBeforeFiling() {
        ingest("7010=5.1:F");
        var interruptedUpload = new TransactionTemplate(transactions) {
            @Override
            public <T> T execute(TransactionCallback<T> callback) {
                super.execute(callback);
                throw new InternalError("synthetic stop after the upload commit");
            }
        };
        interruptedUpload.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> LabMeasurementFilingService.executeWithFiling(
                interruptedUpload, status -> storeAndQueue("7010=12.7:C")))
                .isInstanceOf(InternalError.class);
        int correction = reports.getLast();
        assertThat(filingQueue.find(correction).getPatient()).isEqualTo(patient);
        assertThat(filed()).containsExactly("5.1");

        filing.recoverPendingFilings();
        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
        assertThat(filingQueue.find(correction)).isNull();

        filing.recoverPendingFilings();
        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    @DisplayName("should replace a partial report with the final that follows it, as before")
    void shouldReplaceThePartial_whenTheFinalFollowsIt() {
        int partial = ingest("7010=5.1:F", "7020=6.2:P");
        assertThat(filed()).containsExactly("5.1", "6.2");

        int complete = ingest("7010=5.1:F", "7020=6.4:F", "7030=7.3:F");

        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(complete))).isEqualTo(partial + "," + complete);
        assertThat(filed()).containsExactly("5.1", "6.4", "7.3");
        assertThat(archived()).isEqualTo(2);
    }

    @Test
    @DisplayName("should leave one version's values after a partial, a final and a correction")
    void shouldKeepOnlyTheNewestDelivery_whenACorrectionFollowsAPartialAndAFinal() {
        int partial = ingest("7010=5.1:F");
        int complete = ingest("7010=5.1:F", "7020=6.2:F", "7030=7.3:F");
        int correction = ingest("7010=5.1:F", "7020=6.2:F", "7030=12.7:C");

        // Display order: partial (1 final), correction (2), final (3). The correction's neighbour in that
        // order is the partial; the values on the chart were the final's, and those are what it replaces.
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(correction)))
                .isEqualTo(partial + "," + correction + "," + complete);
        assertThat(filed()).containsExactly("12.7", "5.1", "6.2");
        assertThat(archived()).isEqualTo(4);
    }

    @Test
    @DisplayName("should file the correction when a patient is matched after both versions were uploaded")
    void shouldFileTheCorrection_whenThePatientIsMatchedAfterUpload() {
        // Neither version matched a patient at upload, so nothing is filed yet.
        int[] versions = tx.execute(status -> new int[]{
                store(body("7010=5.1:F", "7020=6.2:F", "7030=9.5:F")),
                store(body("7010=5.1:F", "7020=6.2:F", "7030=12.7:C"))});
        int original = versions[0];
        int correction = versions[1];
        assertThat(filed()).isEmpty();
        String[] displayOrder = Hl7textResultsData.getMatchingLabs(Integer.toString(original)).split(",");
        assertThat(displayOrder).containsExactly(Integer.toString(correction), Integer.toString(original));

        // The old report sorts last for display. The match must file the latest delivery.
        matching.matchPatientLab(Integer.toString(original), "HL7", patient, "999998");

        assertThat(filed()).containsExactly("12.7", "5.1", "6.2");
        assertThat(archived()).isZero();
    }

    @Test
    void shouldReplaceTheOlderReadings_whenRematchingAfterAnUnfiledCorrection() {
        int original = ingest("7010=5.1:F", "7020=9.5:F");
        tx.executeWithoutResult(status -> {
            int report = store(body("7010=5.1:F", "7020=12.7:C"));
            patients.persist(new PatientLabRouting(report, "HL7", patient));
        });
        assertThat(filed()).containsExactly("5.1", "9.5");

        matching.matchPatientLab(Integer.toString(original), "HL7", patient, "999998");

        assertThat(filed()).containsExactly("12.7", "5.1");
        assertThat(archived()).isEqualTo(2);
    }

    @Test
    @DisplayName("should not touch the chart when an older version of a generic report is filed again")
    void shouldLeaveTheNewestDeliveryFiled_whenAnOlderVersionIsFiledAgain() {
        int original = ingest("7010=5.1:F", "7020=9.5:F");
        ingest("7010=5.1:F", "7020=12.7:C");
        assertThat(filed()).containsExactly("12.7", "5.1");

        // The original is not the newest delivery: filing it again neither removes nor adds anything.
        tx.executeWithoutResult(status ->
                Hl7textResultsData.populateMeasurementsTable(Integer.toString(original), Integer.toString(patient)));

        assertThat(filed()).containsExactly("12.7", "5.1");
        assertThat(archived()).isEqualTo(2);
    }

    @Test
    void shouldForwardAndPrintOnlyTheSelectedChart_whenAnAccessionAndHinCollide() throws Exception {
        secondPatient = tx.execute(status -> createPatient("Second"));
        int first = tx.execute(status -> routeForReview(body("7010=5.1:F"), patient));
        int second = tx.execute(status -> routeForReview(body("7010=9.7:F"), secondPatient));
        String selected = Integer.toString(second);
        var actor = mock(LoggedInInfo.class);
        var security = mock(SecurityInfoManager.class);
        for (int chart : List.of(patient, secondPatient)) {
            when(security.hasPrivilege(actor, "_lab", "w", Integer.toString(chart))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(actor, chart)).thenReturn(true);
        }
        var selection = new ArrayList<String[]>();
        selection.add(new String[]{selected, "HL7"});
        assertThat(writeService(security).updateLabRouting(selection, new String[]{"999997"}, actor)).isTrue();
        assertThat(providers.findByLabNoAndLabTypeAndProviderNo(first, "HL7", "999997")).isEmpty();
        assertThat(providers.findByLabNoAndLabTypeAndProviderNo(second, "HL7", "999997")).hasSize(1);

        var output = new java.io.ByteArrayOutputStream();
        var pdf = new io.github.carlos_emr.carlos.lab.ca.all.pageUtil.LabPDFCreator(output, selected, "999998", messages);
        pdf.printPdf();
        try (var document = org.apache.pdfbox.Loader.loadPDF(output.toByteArray())) {
            assertThat(new org.apache.pdfbox.text.PDFTextStripper().getText(document))
                    .contains("9.7").doesNotContain("Version:", "5.1");
        }
    }

    @Test
    void shouldCombineOnlyEarlierBioTestPartsForThisPatient_whenAnotherChartSharesTheAccession() {
        secondPatient = tx.execute(status -> createPatient("Second"));
        int selected = tx.execute(status -> {
            storeBioTestPart(patient, "4.1");
            storeBioTestPart(secondPatient, "8.2");
            int id = storeBioTestPart(patient, "6.3");
            storeBioTestPart(patient, "7.4");
            return id;
        });
        var report = Factory.getHandler(Integer.toString(selected));
        assertThat(report.getOBRCount()).isEqualTo(2);
        assertThat(report.getOBXResult(0, 0)).isEqualTo("4.1");
        assertThat(report.getOBXResult(1, 0)).isEqualTo("6.3");
    }

    private int storeBioTestPart(int chart, String result) {
        String body = body("7010=" + result + ":F").replace("ORU^Z01", "ORU^R01").replace("\r\n", "\r");
        int id = store("BIOTEST", body, Factory.getHandler("BIOTEST", body), accession);
        patients.persist(new PatientLabRouting(id, "HL7", chart));
        return id;
    }
}
