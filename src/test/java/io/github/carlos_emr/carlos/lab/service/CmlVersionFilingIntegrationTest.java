/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * Filing of CML report versions as measurements, against real DAOs and committed transactions.
 *
 * <p>The contract is OSCAR's: the newest version of a report replaces the measurements of the
 * versions before it. The cases pin that contract and the two defects fixed within it: a
 * correction is newer than the report it corrects (#5819), and a version delivered late does not
 * displace a newer one (#5820).
 *
 * @since 2026-11-10
 */
@Tag("integration")
@Tag("lab")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds legacy HL7 static DAOs to the real test context")
class CmlVersionFilingIntegrationTest extends CarlosTestBase {
    @Autowired PlatformTransactionManager transactions;
    @Autowired PatientLabRoutingDao patients;
    @Autowired MeasurementDao measurements;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired DemographicDao demographics;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private final List<Integer> reports = new ArrayList<>();
    private TransactionTemplate tx;
    private int patient;
    /** A second patient, created by the cases whose accession number another patient's report shares. */
    private Integer otherPatient;
    private String accession;
    private String oldFilter;
    private String oldTextSetting;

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
        oldTextSetting = CarlosProperties.getInstance().getProperty("HL7_LAB_FILE_TEXT_RESULTS");
        CarlosProperties.getInstance().remove("HL7_LAB_FILE_TEXT_RESULTS");
        oldFilter = CarlosProperties.getInstance().getProperty("HL7_LAB_MEASUREMENT_FILTER");
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", ".*");
        accession = "CML-FILING-" + UUID.randomUUID();
        tx.executeWithoutResult(status ->
                em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                        .executeUpdate());
        patient = syntheticPatient();
    }

    private int syntheticPatient() {
        return tx.execute(status -> {
            var demo = new Demographic();
            demo.setFirstName("Synthetic");
            demo.setLastName(accession);
            demo.setYearOfBirth("1980");
            demo.setMonthOfBirth("01");
            demo.setDateOfBirth("02");
            demo.setSex("F");
            demo.setPatientStatus("AC");
            demo.setProviderNo("999998");
            demographics.save(demo);
            return demo.getDemographicNo();
        });
    }

    private int anotherPatient() {
        otherPatient = syntheticPatient();
        return otherPatient;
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
                    em.createQuery("delete from PatientLabRouting p where p.labType='HL7' and p.labNo in ?1").setParameter(1, reports).executeUpdate();
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:reports)")
                            .setParameter("reports", reports).executeUpdate();
                    em.createQuery("delete from Hl7TextInfo h where h.labNumber in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextMessage h where h.id in ?1").setParameter(1, reports).executeUpdate();
                }
                em.createQuery("delete from Demographic d where d.demographicNo=?1").setParameter(1, patient).executeUpdate();
                if (otherPatient != null) {
                    em.createQuery("delete from Demographic d where d.demographicNo=?1").setParameter(1, otherPatient).executeUpdate();
                }
            });
        } finally {
            if (oldTextSetting == null) CarlosProperties.getInstance().remove("HL7_LAB_FILE_TEXT_RESULTS");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_FILE_TEXT_RESULTS", oldTextSetting);
            if (oldFilter == null) CarlosProperties.getInstance().remove("HL7_LAB_MEASUREMENT_FILTER");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", oldFilter);
            for (var entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    /** Stores a report as the uploader does, without filing it. */
    private int store(String body, String status, int finalResults) {
        Hl7TextMessage message = new Hl7TextMessage();
        message.setType("CML");
        message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8)));
        messages.persist(message);
        int report = message.getId();
        reports.add(report);
        var handler = Factory.getHandler("CML", body);
        var info = new Hl7TextInfo();
        info.setLabNumber(report);
        info.setAccessionNumber(accession);
        info.setFirstName(handler.getFirstName());
        info.setLastName(handler.getLastName());
        // The report date exactly as MessageUploader derives and reformats it; chain membership reads it.
        String reportDate = handler.getServiceDate().isEmpty() ? handler.getMsgDate() : handler.getServiceDate();
        String layout = "yyyy-MM-dd HH:mm:ss".substring(0, reportDate.length() - 1);
        info.setObrDate(UtilDateUtilities.DateToString(UtilDateUtilities.StringToDate(reportDate, layout), "yyyy-MM-dd HH:mm:ss"));
        info.setReportStatus(status);
        info.setSendingFacility(handler.getPatientLocation());
        info.setFinalResultCount(finalResults);
        infos.persist(info);
        return report;
    }

    /** Stores, routes and schedules the filing in the order {@code MessageUploader} does. */
    private int ingestBody(String body, String status, int finalResults) {
        return ingestBody(body, status, finalResults, patient);
    }

    /** As above, for the given patient. */
    private int ingestBody(String body, String status, int finalResults, int owner) {
        return tx.execute(transaction -> {
            int report = store(body, status, finalResults);
            // Routed first: the filing checks the report's patient match before it files.
            patients.persist(new PatientLabRouting(report, "HL7", owner));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(report), Integer.toString(owner));
            return report;
        });
    }

    private int ingest(String time, String status, String... rows) {
        return ingestBody(CmlVersionPolicyUnitTest.body(accession, time, status, rows), status, rows.length);
    }

    /** The report with its revision time (OBR-22) left empty, as a lab that sends none delivers it. */
    private static String withoutRevisionTime(String body) {
        String[] segments = body.split("\\r");
        for (int i = 0; i < segments.length; i++) {
            if (segments[i].startsWith("OBR|")) {
                String[] fields = segments[i].split("\\|", -1);
                fields[22] = "";
                segments[i] = String.join("|", fields);
            }
        }
        return String.join("\r", segments) + "\r";
    }

    private List<String> filed() {
        return filed(patient);
    }

    private List<String> filed(int owner) {
        return tx.execute(status -> measurements.findByDemographicNo(owner).stream().map(Measurement::getDataField).sorted().toList());
    }

    private long archived() {
        return tx.execute(status -> em.createQuery("select count(d) from MeasurementsDeleted d where d.demographicNo=?1", Long.class)
                .setParameter(1, patient).getSingleResult());
    }

    @Test
    void shouldKeepUnmatchedTextInTheSource_whenAClinicConfiguredANumericFilter() {
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", "^[0-9.]+$");
        int report = ingest("20260310080000", "F", "7010=No organisms seen", "7010=5.7");
        assertThat(filed()).containsExactly("5.7");
        tx.executeWithoutResult(transaction -> assertThat(Factory.getHandler(Integer.toString(report))
                .getOBXResult(0, 0)).isEqualTo("No organisms seen"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"F", "C"})
    void shouldKeepPendingInItsSourceAndNoticeButNotHistory_whenTheSameCodeAlsoFilesText(String status) {
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", "^[0-9.]+$");
        CarlosProperties.getInstance().setProperty("HL7_LAB_FILE_TEXT_RESULTS", "true");
        int report = ingest("20260310080000", status, "7010=Pending", "7010=Not detected", "7010=5.7");
        assertThat(filed()).containsExactly("5.7", "Not detected");
        int other = anotherPatient();
        tx.executeWithoutResult(transaction -> {
            var handler = Factory.getHandler(Integer.toString(report));
            assertThat(handler.getOBXResult(0, 0)).isEqualTo("Pending");
            String code = handler.getOBXIdentifier(0, 0);
            String name = handler.getOBXName(0, 0);
            var key = new CommonLabTestValues.LabTestKey(name, code);
            var notes = new LinkedHashMap<CommonLabTestValues.LabTestKey, List<CommonLabTestValues.PendingObservation>>();
            CommonLabTestValues.findUniqueLabsForPatientHL7Text(Integer.toString(patient), notes, ignored -> true);
            assertThat(CommonLabTestValues.findUniqueLabsForPatient(Integer.toString(patient))).hasSize(1);
            assertThat(notes).containsOnlyKeys(key);
            assertThat(notes.get(key)).singleElement().satisfies(note -> {
                assertThat(note.report()).isEqualTo(Integer.toString(report));
                assertThat(note.position()).isEqualTo("0-0");
                assertThat(note.observed()).isNotBlank();
            });
            var history = CommonLabTestValues.findValuesForTest("HL7", patient, name, code);
            assertThat(history).extracting(row -> row.get("result")).containsExactlyInAnyOrder("5.7", "Not detected");
            assertThat(history).filteredOn(CommonLabTestValues::isTextResult)
                    .extracting(row -> row.get("result")).containsExactly("Not detected");
            assertThat(measurements.findFiledLabPositions(patient, Integer.toString(report))).extracting(row -> row[0])
                    .containsExactlyInAnyOrder("0-1", "0-2");
            notes.clear();
            CommonLabTestValues.findUniqueLabsForPatientHL7Text(Integer.toString(other), notes, ignored -> true);
            assertThat(notes).isEmpty();
        });
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1})
    void shouldPreserveTheRawReportAndFileNothingForAnInvalidPatient(int owner) {
        String body = CmlVersionPolicyUnitTest.body(accession, "20260310080000", "F",
                "7010=Pending", "7010=Not detected", "7010=5.7");
        int report = ingestBody(body, "F", 3, owner);
        tx.executeWithoutResult(transaction -> {
            assertThat(Factory.getHandler(Integer.toString(report)).getOBXResult(0, 0)).isEqualTo("Pending");
            assertThat(measurements.findFiledLabPositions(owner, Integer.toString(report))).isEmpty();
        });
    }

    @Test
    void shouldFilePreliminaryPendingWhenTheExistingCustomFilterMatches() {
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", "(?i)pending");
        ingest("20260310080000", "P", "7010=Pending");
        assertThat(filed()).containsExactly("Pending");
        var notes = new LinkedHashMap<CommonLabTestValues.LabTestKey, List<CommonLabTestValues.PendingObservation>>();
        CommonLabTestValues.findUniqueLabsForPatientHL7Text(Integer.toString(patient), notes, ignored -> true);
        assertThat(notes).isEmpty();
    }

    @Test
    void shouldRenderPendingBesideItsOwnTestAndRespectAllReportOwners(@TempDir Path directory) throws Exception {
        int report = ingest("20260310080000", "F", "7010=Pending", "7010=5.7");
        var handler = Factory.getHandler(Integer.toString(report));
        String name = handler.getOBXName(0, 0);
        String code = handler.getOBXIdentifier(0, 0);
        int locked = anotherPatient();
        var security = mock(SecurityInfoManager.class);
        var login = new LoggedInInfo();
        when(security.isAllowedAccessToPatientRecord(login, patient)).thenReturn(true);
        JspRenderServer.RequestSetup session = request -> {
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute("userrole", "doctor");
            LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), login);
        };
        String menu = "/WEB-INF/jsp/lab/CumulativeLabValues.jsp";
        String detail = "/WEB-INF/jsp/lab/DisplayLabValue.jsp";
        try (var server = JspRenderServer.builder(directory).jsp(menu, detail)
                .grantRole("doctor", "r", security)
                .bean(DemographicManager.class, mock(DemographicManager.class))
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(Hl7TextMessageDao.class, messages).bean(MeasurementDao.class, measurements)
                .bean(PatientLabRoutingDao.class, patients).start()) {
            var page = server.request(menu).parameter("demographic_no", Integer.toString(patient)).render(session).assertOk();
            var notes = page.document().select("[data-carlos-pending-report]");
            assertThat(notes).hasSize(1);
            var note = notes.first();
            assertThat(note.attr("data-carlos-pending-report")).isEqualTo(Integer.toString(report));
            assertThat(note.attr("data-carlos-observation")).isEqualTo("0-0");
            assertThat(note.text()).contains("The lab reported Pending. No measurement was filed.");
            assertThat(note.parent().selectFirst("button").attr("aria-label")).isEqualTo(name);
            var history = server.request(detail).parameter("demographicNo", Integer.toString(patient))
                    .parameter("labType", "HL7").parameter("testName", name).parameter("identCode", code);
            var filedRows = history.render(session).assertOk().document().select(".preventionProcedure");
            assertThat(filedRows).hasSize(1);
            assertThat(filedRows.first().text()).contains("5.7").doesNotContain("Pending");

            tx.executeWithoutResult(transaction -> patients.persist(new PatientLabRouting(report, "HL7", locked)));
            assertThat(server.request(menu).parameter("demographic_no", Integer.toString(patient)).render(session)
                    .assertOk().document().select("[data-carlos-pending-report]")).isEmpty();
            assertThat(history.render(session).assertOk().document().select(".preventionProcedure")).isEmpty();
        }
    }

    @Test
    void shouldKeepOnlyTheCorrection_whenItFollowsTheOriginal() {
        int original = ingest("20260310080000", "F", "7010=5.1");
        int corrected = ingest("20260310120000", "C", "7010=12.7");

        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
        // The correction is the current version wherever the chain is read (#5819).
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(original)))
                .isEqualTo(original + "," + corrected);
    }

    @Test
    void shouldChangeNothing_whenAnOlderVersionIsDeliveredLast() {
        ingest("20260310080000", "F", "7010=5.1");
        int corrected = ingest("20260310120000", "C", "7010=12.7");
        int older = ingest("20260310070000", "F", "7010=4.3");

        // #5820: the late delivery used to remove 12.7 and file 4.3.
        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(older))).endsWith("," + corrected);
    }

    @Test
    void shouldFileNothing_whenTheOriginalArrivesAfterItsCorrection() {
        ingest("20260310120000", "C", "7010=12.7");
        ingest("20260310080000", "F", "7010=5.1");

        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isZero();
    }

    @Test
    void shouldReplaceTheWholePreviousVersion_whenACorrectionReportsFewerResults() {
        ingest("20260310080000", "F", "7010=5.1", "7020=9.2");
        ingest("20260310120000", "C", "7010=12.7");

        // The OSCAR rule: the newest version's results are the filed results. The earlier
        // version's other result stays readable in its report.
        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(2);
    }

    @Test
    void shouldKeepCompleteMeasurements_whenAPartialFinalIsDeliveredLate() {
        int complete = ingest("20260310", "F", "7010=5.1", "7020=9.2");
        int partial = ingest("20260310", "F", "7010=5.1");
        assertThat(filed()).containsExactly("5.1", "9.2");
        assertThat(archived()).isZero();
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(partial))).isEqualTo(partial + "," + complete);
    }

    @Test
    void shouldFileACorrection_whenOnlyItsCollectionDateIsEarlier() {
        ingest("20260311120000", "F", "7010=5.1");
        ingestBody(withoutRevisionTime(CmlVersionPolicyUnitTest.body(accession, "20260310", "C", "7010=12.7")), "C", 1);
        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheNewerRevision_whenAnotherPatientsUndatedFinalSharesTheAccession() {
        // #6142 review: this patient's newer revision arrives first and its older one last. Another patient's
        // final on the same accession carries no revision time; ranked with this patient's versions it sent the
        // whole chain back to arrival order, and the late older revision replaced 12.7 with 5.1.
        int other = anotherPatient();
        ingest("20260310120000", "F", "7010=12.7");
        ingestBody(withoutRevisionTime(CmlVersionPolicyUnitTest.body(accession, "20260310100000", "F", "7010=8.8")), "F", 1, other);
        ingest("20260310080000", "F", "7010=5.1");

        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isZero();
        assertThat(filed(other)).containsExactly("8.8");
    }

    @Test
    void shouldFileTheNewerRevision_whenAPatientMatchNamesTheOlderBesideAnotherPatientsUndatedFinal() {
        // The same accession matched after upload: neither of this patient's versions had a patient when it arrived.
        // The match names the late older revision; the newer one is still the version filed.
        int other = anotherPatient();
        int newer = tx.execute(status -> store(CmlVersionPolicyUnitTest.body(accession, "20260310120000", "F", "7010=12.7"), "F", 1));
        ingestBody(withoutRevisionTime(CmlVersionPolicyUnitTest.body(accession, "20260310100000", "F", "7010=8.8")), "F", 1, other);
        int older = tx.execute(status -> store(CmlVersionPolicyUnitTest.body(accession, "20260310080000", "F", "7010=5.1"), "F", 1));

        tx.executeWithoutResult(status -> {
            patients.persist(new PatientLabRouting(newer, "HL7", patient));
            patients.persist(new PatientLabRouting(older, "HL7", patient));
            Hl7textResultsData.populateCurrentVersionMeasurements(Integer.toString(older), Integer.toString(patient));
        });

        assertThat(filed()).containsExactly("12.7");
        assertThat(filed(other)).containsExactly("8.8");
    }

    @ParameterizedTest
    @ValueSource(strings = {"20260310", "20260310120000"})
    void shouldLetTheLaterArrivalReplace_whenTheLabFieldsDoNotSeparateVersions(String time) {
        ingest(time, "F", "7010=5.1");
        ingest(time, "F", "7010=12.7");

        assertThat(filed()).containsExactly("12.7");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldReplaceEveryEarlierVersion_whenTheOldDefectLeftTwoFiled() {
        int first = ingest("20260310080000", "F", "7010=5.1");
        // Before the fix a correction could be filed beside the original instead of replacing it.
        tx.executeWithoutResult(status -> {
            int second = store(CmlVersionPolicyUnitTest.body(accession, "20260310120000", "C", "7010=12.7"), "C", 0);
            patients.persist(new PatientLabRouting(second, "HL7", patient));
            Hl7textResultsData.populateMeasurementsTable(Integer.toString(first), Integer.toString(patient));
        });
        assertThat(filed()).as("the stale state").contains("5.1");

        ingest("20260310140000", "C", "7010=13.4");

        assertThat(filed()).containsExactly("13.4");
    }

    @Test
    void shouldFileAVersion_whenItsResultStatusIsNotRecognised() {
        // Nothing about a report makes its results unfilable; OSCAR filed every result it could read.
        int unknown = ingest("20260310080000", "X", "7010=5.1");
        assertThat(filed()).containsExactly("5.1");

        int corrected = ingest("20260310120000", "C", "7010=12.7");
        assertThat(filed()).containsExactly("12.7");
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(unknown))).isEqualTo(unknown + "," + corrected);
    }

    @Test
    void shouldFileAResult_whenItsCommentIsLongerThanAMeasurementHolds() {
        String comment = "RECOMMENDED RANGE ".repeat(17); // 306 characters; measurements.comments holds 255
        ingestBody(CmlVersionPolicyUnitTest.body(accession, "20260310080000", "F", "7010=5.1") + "NTE|1|L|" + comment + "\r", "F", 1);

        List<Measurement> rows = tx.execute(status -> measurements.findByDemographicNo(patient));
        assertThat(rows).singleElement().satisfies(row -> {
            assertThat(row.getDataField()).isEqualTo("5.1");
            assertThat(row.getComments()).isEqualTo(comment.substring(0, Measurement.COMMENTS_MAX_LENGTH));
        });
    }

    // dummy.hl7 is a field-name template with incomplete MSH-2 encoding characters; no handler parses it.
    @ParameterizedTest
    @ValueSource(strings = {"AJ19819", "CC63171", "CC63208", "CT71691", "HT05038"})
    void shouldFileRealCmlReports_withDateOnlyTimesAndLongComments(String sample) throws Exception {
        // The repository's real CML layout: no OBR-22 or OBX-14, a date-only OBR-7, and NTE
        // comments longer than a measurement holds. Split the file exactly as the upload handler does.
        Path documents = Files.createTempDirectory("cml-sample");
        String documentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        List<String> bodies;
        try {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documents.toString());
            Path file = Files.copy(Path.of("src", "test", "resources", "labs", "HL7-CML", sample + ".hl7"),
                    documents.resolve(sample + ".hl7"));
            bodies = Utilities.separateMessages(file.toString());
        } finally {
            if (documentDir == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", documentDir);
            try (var paths = Files.walk(documents)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
        assertThat(bodies).isNotEmpty();
        for (String body : bodies) ingestBody(body, "F", 0);

        List<Measurement> rows = tx.execute(status -> measurements.findByDemographicNo(patient));
        assertThat(rows).as(sample).isNotEmpty().allSatisfy(row ->
                assertThat(Objects.toString(row.getComments(), "")).hasSizeLessThanOrEqualTo(Measurement.COMMENTS_MAX_LENGTH));
    }
}
