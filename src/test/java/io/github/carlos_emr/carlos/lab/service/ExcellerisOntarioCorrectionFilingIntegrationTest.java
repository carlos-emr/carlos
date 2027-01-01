/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.LabMeasurementFilingQueueDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.utils.AuthUtils;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RouteReportResults;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.XmlUtils;

/**
 * An ExcellerisON original, its correction and a re-enveloped copy of the original, each routed
 * through the real upload path ({@link MessageUploader#routeReport}) in its own committed upload
 * transaction and matched to a chart, as an installed upload does. The chart must end with the
 * corrected value only: the correction archives the original's reading, and the late copy of the
 * original (a new envelope around the same report) is kept as source history but never replaces
 * the correction.
 *
 * <p>The installed Playwright scenario ({@code scripts/lab-excelleris-ontario-playwright-checks.js})
 * sends the same three files; this is its database-level counterpart.</p>
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds legacy HL7 static DAOs to the real test context")
@DisplayName("ExcellerisON corrections filed as the chart's measurements")
class ExcellerisOntarioCorrectionFilingIntegrationTest extends CarlosTestBase {
    private static final String FIXTURE = "/labs/Excelleris-ON/synthetic-ontario.xml";

    @Autowired PlatformTransactionManager transactions;
    @Autowired PatientLabRoutingDao patientRoutings;
    @Autowired DemographicDao demographics;
    @Autowired LabMeasurementFilingQueueDao filingQueue;
    @Autowired MrpRoutingService matching;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private final List<Integer> reports = new ArrayList<>();
    private TransactionTemplate tx;
    private String stamp;
    private String accession;
    private String surname;
    private String hin;
    private String localCode;
    private String target;
    private String loinc;
    private int patient;
    private String oldFilter;

    @BeforeEach
    void prepareFixtures() throws Exception {
        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // A unit test may have initialised the legacy uploader or reader first with mocked or
        // missing Spring beans (seen in a full lab suite run: MessageUploader's message DAO null).
        for (Class<?> legacy : List.of(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class,
                Hl7textResultsData.class)) {
            for (Field field : legacy.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) && !Modifier.isFinal(field.getModifiers())
                        && (field.getName().endsWith("Dao") || field.getName().endsWith("Manager"))) {
                    field.setAccessible(true);
                    saved.put(field, field.get(null));
                    field.set(null, applicationContext.getBean(field.getType()));
                }
            }
        }
        var routingField = CommonLabResultData.class.getDeclaredField("patientLabRoutingDao");
        routingField.setAccessible(true);
        saved.put(routingField, routingField.get(null));
        routingField.set(null, patientRoutings);
        oldFilter = CarlosProperties.getInstance().getProperty("HL7_LAB_MEASUREMENT_FILTER");
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", ".*");

        stamp = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase();
        accession = "QAON" + stamp;
        surname = "FAKEON" + stamp;
        hin = "98" + String.format("%08d", Math.floorMod(stamp.hashCode(), 100_000_000));
        localCode = "QL" + stamp;
        target = "QT" + stamp;
        loinc = "X" + stamp;
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                    .executeUpdate();
            var demo = new Demographic();
            demo.setFirstName("Workflow");
            demo.setLastName(surname);
            demo.setPrefName("");
            demo.setHin(hin);
            demo.setYearOfBirth("1980");
            demo.setMonthOfBirth("01");
            demo.setDateOfBirth("02");
            demo.setSex("F");
            demo.setPatientStatus("AC");
            demo.setProviderNo("999998");
            demographics.save(demo);
            patient = demo.getDemographicNo();
            em.createNativeQuery("INSERT INTO measurementType (type, typeDisplayName, typeDescription,"
                            + " measuringInstruction, validation, createDate) VALUES (?1, 'QA Ontario', 'Synthetic result',"
                            + " 'QA method', '1', CURRENT_TIMESTAMP)")
                    .setParameter(1, target).executeUpdate();
            em.createNativeQuery("INSERT INTO measurementMap (ident_code, loinc_code, name, lab_type) VALUES"
                            + " (?1, ?2, 'Ontario local', 'ExcellerisON'), (?3, ?2, 'QA Ontario', 'FLOWSHEET')")
                    .setParameter(1, localCode).setParameter(2, loinc).setParameter(3, target).executeUpdate();
        });
    }

    @AfterEach
    void removeFixtures() throws Exception {
        try {
            tx.executeWithoutResult(status -> {
                var ids = em.createQuery("select m.id from Measurement m where m.demographicId = ?1", Integer.class)
                        .setParameter(1, patient).getResultList();
                var archived = em.createQuery("select d.originalId from MeasurementsDeleted d where d.demographicNo = ?1",
                        Integer.class).setParameter(1, patient).getResultList();
                var all = new ArrayList<Integer>(ids);
                all.addAll(archived);
                if (!all.isEmpty()) {
                    em.createQuery("delete from MeasurementsExt e where e.measurementId in ?1").setParameter(1, all).executeUpdate();
                }
                em.createQuery("delete from Measurement m where m.demographicId = ?1").setParameter(1, patient).executeUpdate();
                em.createQuery("delete from MeasurementsDeleted d where d.demographicNo = ?1").setParameter(1, patient).executeUpdate();
                if (!reports.isEmpty()) {
                    em.createQuery("delete from PatientLabRouting p where p.labType='HL7' and p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from ProviderLabRoutingModel p where p.labType='HL7' and p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:reports)")
                            .setParameter("reports", reports).executeUpdate();
                    em.createQuery("delete from Hl7TextInfo h where h.labNumber in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from PendingLabMeasurementFiling p where p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextMessage h where h.id in ?1").setParameter(1, reports).executeUpdate();
                }
                em.createNativeQuery("delete from measurementMap where loinc_code = ?1").setParameter(1, loinc).executeUpdate();
                em.createNativeQuery("delete from measurementType where type = ?1").setParameter(1, target).executeUpdate();
                em.createQuery("delete from Demographic d where d.demographicNo = ?1").setParameter(1, patient).executeUpdate();
            });
        } finally {
            if (oldFilter == null) CarlosProperties.getInstance().remove("HL7_LAB_MEASUREMENT_FILTER");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", oldFilter);
            for (var entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    /** The fixture's report, with this run's own accession, patient and codes. */
    private String original() throws Exception {
        try (var in = getClass().getResourceAsStream(FIXTURE)) {
            assertThat(in).isNotNull();
            String body = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(in)
                    .getElementsByTagName("Message").item(0).getTextContent();
            return body.replace("FIXTURELABACCN", accession).replace("FAKEONTARIO", surname)
                    .replace("9999999998", hin).replace("QAONTLOCAL", localCode);
        }
    }

    /**
     * What the installed check sends as the correction: the new value, and C for the ORC and OBR
     * statuses only. PID-8 (sex, {@code F}) also ends its line, and must not be touched: a report
     * whose sex no longer matches the chart is not matched to it, so it cannot be filed there.
     */
    static String correctionOf(String original) {
        String corrected = original.replace("|7.4|", "|8.1|").replaceAll("(?m)^((?:ORC|OBR)\\|.*)\\|F$", "$1|C");
        assertThat(corrected).isNotEqualTo(original).contains("|8.1|")
                .containsPattern("(?m)^OBR\\|1\\|.*\\|C$").containsPattern("(?m)^PID\\|.*\\|F$");
        return corrected;
    }

    /** One upload: its own committed transaction, filing after the commit as an installed upload does. */
    private int upload(String body) {
        return LabMeasurementFilingService.executeWithFiling(tx, status -> {
            var result = new RouteReportResults();
            try {
                new MessageUploader(
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.RecycleBinDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementsExtDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.MeasurementDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.managers.DemographicManager.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.lab.service.MrpRoutingService.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                        applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao.class),
                        applicationContext.getBean(org.springframework.transaction.PlatformTransactionManager.class),
                        new io.github.carlos_emr.carlos.utility.OscarAuditLogger(
                                applicationContext.getBean(io.github.carlos_emr.carlos.commn.dao.OscarLogDao.class)))
                        .routeReport(AuthUtils.initLoginContext(), "Ontario QA", "ExcellerisON", body, 983441, result);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            assertThat(result.segmentId).isPositive();
            reports.add(result.segmentId);
            return result.segmentId;
        });
    }

    private List<String> active() {
        return tx.execute(status -> em.createNativeQuery("select dataField from measurements where demographicNo = ?1"
                        + " and type = ?2 order by id").setParameter(1, patient).setParameter(2, target)
                .getResultList().stream().map(String::valueOf).toList());
    }

    private List<String> activeLabNumbers() {
        return tx.execute(status -> em.createNativeQuery("select e.val from measurements m join measurementsExt e"
                        + " on e.measurement_id = m.id and e.keyVal = 'lab_no' where m.demographicNo = ?1 and m.type = ?2"
                        + " order by m.id").setParameter(1, patient).setParameter(2, target)
                .getResultList().stream().map(String::valueOf).toList());
    }

    private long routedToPatient(int report) {
        return tx.execute(status -> em.createQuery("select count(p) from PatientLabRouting p where p.labNo = ?1"
                + " and p.labType = 'HL7' and p.demographicNo = ?2", Long.class)
                .setParameter(1, report).setParameter(2, patient).getSingleResult());
    }

    /** When the chart says the filed results were observed. */
    private List<String> observed() {
        return tx.execute(status -> em.createQuery("select m.dateObserved from Measurement m where m.demographicId = ?1"
                        + " and m.type = ?2 order by m.id", java.util.Date.class).setParameter(1, patient).setParameter(2, target)
                .getResultList().stream()
                .map(date -> new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(date)).toList());
    }

    @ParameterizedTest(name = "[{index}] OBR-7 {0}, OBX-14 {1}")
    @CsvSource({
            // The collection time of the order, whatever the result line says about its own.
            "20260312120000, '',                   2026-03-12 12:00:00",
            "20260312120000, 20260312120000.123,   2026-03-12 12:00:00",
            "20260312120000, 20260314093000,       2026-03-12 12:00:00",
            "202603121200,   garbage,              2026-03-12 12:00:00",
            "20260312120000.250, '',               2026-03-12 12:00:00",
            // An order with no time of its own: the time of the result, then the date of the report.
            "'',             20260314093000.5,     2026-03-14 09:30:00",
            "'',             '',                   2026-03-12 12:00:00",
    })
    void shouldFileTheResultWhenItWasCollected_whateverItsOwnTimeLooksLike(String order, String own, String expected)
            throws Exception {
        String report = original().replaceFirst("(?m)^(OBR\\|1\\|(?:[^|]*\\|){5})20260312120000", "$1" + order)
                .replaceFirst("(?m)^(OBX\\|1\\|NM\\|" + localCode + ".*\\|)20260312120000$", "$1" + own);
        assertThat(report).contains("Synthetic panel 1|||" + order + "|").contains("|7.4|mmol/L|||||F|||" + own + "\n");

        upload(report);

        assertThat(active()).containsExactly("7.4");
        assertThat(observed()).containsExactly(expected);
    }

    @Test
    void shouldKeepTheReportButFileNoMeasurement_whenNoTimeCanBeRead() throws Exception {
        String undated = original().replace("|||20260312120000", "|||");
        assertThat(undated).doesNotContain("20260312120000");

        int report = upload(undated);

        assertThat(routedToPatient(report)).as("the report itself is in the chart").isOne();
        assertThat(active()).as("never filed as observed at the moment of the upload").isEmpty();
        assertThat(filingQueue.find(report)).isNull();
    }

    @Test
    void shouldFileTheCriticalFlagAndItsSource_whenANormalFlagComesFirst() throws Exception {
        int report = upload(original().replace("|7.4|mmol/L|||||F", "|7.4|mmol/L||N~AA|||F"));
        assertThat(activeLabNumbers()).containsExactly(Integer.toString(report));
        tx.executeWithoutResult(status -> {
            var flags = em.createQuery("""
                    select e.val from MeasurementsExt e join Measurement m on m.id=e.measurementId
                    where m.demographicId=:patient and m.type=:type and e.keyVal in ('abnormal', 'abnormal_source')
                    """, String.class).setParameter("patient", patient).setParameter("type", target).getResultList();
            assertThat(flags).containsExactlyInAnyOrder("A", "N~AA");
            var rows = io.github.carlos_emr.carlos.lab.ca.on.CommonLabTestValues
                    .findValuesByLoinc(Integer.toString(patient), loinc);
            assertThat(rows).singleElement().satisfies(row -> assertThat(row).containsEntry("abn", "A"));
        });
    }

    @Test
    void shouldKeepOnlyTheCorrection_whenTheOriginalIsReEnvelopedAfterIt() throws Exception {
        String original = original();
        int first = upload(original);
        assertThat(routedToPatient(first)).isOne();
        assertThat(active()).containsExactly("7.4");

        int correction = upload(correctionOf(original));
        assertThat(routedToPatient(correction)).isOne();
        assertThat(active()).as("the correction replaces the original's reading").containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));

        int retransmission = upload(original);
        assertThat(routedToPatient(retransmission)).isOne();
        assertThat(List.of(first, correction, retransmission)).doesNotHaveDuplicates();
        assertThat(active()).as("a late copy of the original never replaces the correction").containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
        for (int report : reports) assertThat(filingQueue.find(report)).isNull();
    }

    @Test
    void shouldFileTheCorrectionOnlyOnceMatched_whenItsPatientDetailsNoLongerMatchTheChart() throws Exception {
        String original = original();
        int first = upload(original);
        assertThat(active()).containsExactly("7.4");

        // A correction whose PID no longer matches the chart (here its sex) is left unmatched, as
        // any HL7 report is: nothing is filed, and the chart keeps the reading it already had.
        String unmatched = correctionOf(original).replaceAll("(?m)^(PID\\|.*)\\|F$", "$1|M");
        int correction = upload(unmatched);
        assertThat(routedToPatient(correction)).isZero();
        assertThat(active()).containsExactly("7.4");

        // Matching it to the chart files the chain's current version: the correction.
        matching.matchPatientLab(Integer.toString(correction), "HL7", patient, "999998");
        assertThat(routedToPatient(correction)).isOne();
        assertThat(active()).containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
        assertThat(routedToPatient(first)).isOne();
    }

    @Test
    void shouldReplaceTheOriginalReading_whenACorrectionWithoutAHealthNumberIsMatchedByHand() throws Exception {
        String original = original();
        int first = upload(original);
        assertThat(active()).containsExactly("7.4");

        // No health number and a sex the chart does not have: nothing routes it automatically.
        String unmatched = correctionOf(original).replace(hin + "^^^^JHN", "^^^^JHN")
                .replaceAll("(?m)^(PID\\|.*)\\|F$", "$1|M");
        int correction = upload(unmatched);
        assertThat(routedToPatient(correction)).isZero();
        assertThat(active()).containsExactly("7.4");

        // Staff match it to the chart that holds the original: it continues that history.
        matching.matchPatientLab(Integer.toString(correction), "HL7", patient, "999998");
        assertThat(routedToPatient(correction)).isOne();
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(correction)).split(","))
                .containsExactlyInAnyOrder(String.valueOf(first), String.valueOf(correction));
        assertThat(active()).containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
    }

    @Test
    void shouldKeepTheCorrection_whenTheOriginalIsResentWithNewTransportFields() throws Exception {
        String original = original();
        int first = upload(original);
        int correction = upload(correctionOf(original));
        assertThat(active()).containsExactly("8.1");

        // A resend of the original carries a new message time (MSH-7) and control ID (MSH-10).
        // Those identify the transmission, not the report; it must not become the newest version.
        int retransmission = upload(resentCopy(original));
        assertThat(Hl7textResultsData.getMatchingLabsForReview(String.valueOf(retransmission)))
                .isEqualTo(String.valueOf(retransmission));
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(retransmission)).split(","))
                .contains(String.valueOf(first), String.valueOf(correction), String.valueOf(retransmission));
        assertThat(active()).containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
    }

    @Test
    void shouldFileAllDeliveries_whenReviewingAResentCurrentCorrection() throws Exception {
        String original = original();
        int first = upload(original);
        String amended = correctionOf(original);
        int correction = upload(amended);
        int retransmission = upload(resentCopy(amended));

        assertThat(Hl7textResultsData.getMatchingLabsForReview(String.valueOf(retransmission)).split(","))
                .containsExactly(String.valueOf(first), String.valueOf(correction), String.valueOf(retransmission));
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
    }

    private static String resentCopy(String original) {
        String resent = original.replaceFirst("(?m)^(MSH(?:\\|[^|\\r\\n]*){5})\\|[^|\\r\\n]*((?:\\|[^|\\r\\n]*){2})\\|[^|\\r\\n]*",
                "$1|20260313090000$2|RESENT-CONTROL-ID");
        assertThat(resent).contains("|20260313090000||ORU^R01|RESENT-CONTROL-ID|").isNotEqualTo(original);
        return resent;
    }

    @Test
    void shouldReplaceTheOriginalReading_whenTheCorrectionCarriesNoHealthNumber() throws Exception {
        String original = original();
        int first = upload(original);
        assertThat(active()).containsExactly("7.4");

        // Same lab, facility and accession; no PID-3 number. It reaches the same chart by name, birth
        // date and sex, so it continues the original's history instead of starting its own.
        String withoutHin = correctionOf(original).replace(hin + "^^^^JHN", "^^^^JHN");
        assertThat(withoutHin).doesNotContain(hin);
        int correction = upload(withoutHin);
        assertThat(routedToPatient(correction)).isOne();
        assertThat(Hl7textResultsData.getMatchingLabs(Integer.toString(correction)).split(","))
                .containsExactlyInAnyOrder(String.valueOf(first), String.valueOf(correction));
        assertThat(active()).containsExactly("8.1");
        assertThat(activeLabNumbers()).containsExactly(String.valueOf(correction));
    }
}
