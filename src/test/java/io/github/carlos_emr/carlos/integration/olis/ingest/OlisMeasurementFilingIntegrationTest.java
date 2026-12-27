/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.lab.ca.all.FiledMeasurementDto;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.util.LabVersionChain;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingDto;
import io.github.carlos_emr.carlos.lab.ca.all.LabMeasurementFilingService;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService;
import io.github.carlos_emr.carlos.lab.service.LabPatientUnlinkService;
import io.github.carlos_emr.carlos.lab.service.MrpRoutingService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Which values of an OLIS report stay on the chart when further copies of it arrive, against the real
 * DAOs, the real version chain and the real filing service. The reports are FHIR search results, as
 * the OLIS page imports them.
 */
@Tag("integration")
@Tag("lab")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Isolated("Binds legacy HL7 static DAOs to the real test context")
@DisplayName("OLIS report versions in measurement filing")
class OlisMeasurementFilingIntegrationTest extends CarlosTestBase {

    private static final String A1C = "4548-4";
    private static final String GLUCOSE = "2345-7";
    private static final String BLOCK = "\"dataAbsentReason\": {\"coding\": [{\"code\": \"masked\"}]},";

    @Autowired PlatformTransactionManager transactions;
    @Autowired PatientLabRoutingDao patients;
    @Autowired ProviderLabRoutingDao providers;
    @Autowired LabRoutingLookupDao lookups;
    @Autowired MrpRoutingService matching;
    @Autowired MeasurementDao measurements;
    @Autowired MeasurementMapDao measurementMap;
    @Autowired Hl7TextMessageDao messages;
    @Autowired Hl7TextInfoDao infos;
    @Autowired DemographicDao demographics;
    @Autowired DemographicMergedDao merges;
    @Autowired LabMeasurementFilingService filing;
    @Autowired LabAssignmentReviewService review;
    @Autowired LabPatientUnlinkService unlink;
    @Autowired OscarLogDao auditLog;
    @PersistenceContext(unitName = "entityManagerFactory") EntityManager em;

    private final Map<Field, Object> saved = new LinkedHashMap<>();
    private final List<Integer> reports = new ArrayList<>();
    private OlisInboxIngestionService ingestion;
    private TransactionTemplate tx;
    private int patient;
    private int remainingChart;
    private String placerGroup;
    private String oldFilter;

    @BeforeEach
    void prepareFixtures() throws Exception {
        tx = new TransactionTemplate(transactions);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        // A unit test may have initialised the legacy reader first with mocked Spring beans.
        for (Field field : Hl7textResultsData.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                rebind(field, applicationContext.getBean(field.getType()));
            }
        }
        rebind(CommonLabResultData.class.getDeclaredField("patientLabRoutingDao"), patients);
        rebind(CommonLabResultData.class.getDeclaredField("providerLabRoutingDao"), providers);
        oldFilter = CarlosProperties.getInstance().getProperty("HL7_LAB_MEASUREMENT_FILTER");
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", ".*");
        placerGroup = "FAKE-PGN-" + UUID.randomUUID().toString().substring(0, 12);
        ingestion = ingestion(messages);
        remainingChart = 0;
        tx.executeWithoutResult(status -> {
            em.createNativeQuery("CREATE TABLE IF NOT EXISTS providerLabRoutingLock (lab_no INT PRIMARY KEY)")
                    .executeUpdate();
            patient = chart(null);
        });
    }

    private int chart(String healthNumber) {
        var demo = new Demographic();
        demo.setFirstName("FAKE-OLIS");
        demo.setLastName(placerGroup);
        demo.setPrefName("");
        demo.setHin(healthNumber);
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("02");
        demo.setSex("F");
        demo.setPatientStatus("AC");
        demo.setProviderNo("999998");
        demographics.save(demo);
        return demo.getDemographicNo();
    }

    /** Merges the patient's chart into another one, which alone holds the health number. */
    private void mergeTheChart() {
        tx.executeWithoutResult(status -> {
            remainingChart = chart("9999999997");
            var link = new DemographicMerged();
            link.setDemographicNo(patient);
            link.setMergedTo(remainingChart);
            link.setLastUpdateUser("999998");
            link.setLastUpdateDate(new Date());
            merges.persist(link);
        });
    }

    private OlisInboxIngestionService ingestion(Hl7TextMessageDao messages) {
        return new OlisInboxIngestionService(new OlisHl7v251ResponseParser(), new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(), messages, infos, providers, patients, lookups,
                new OlisPatientResolver(lookups, demographics, new DemographicMergeResolver(merges)),
                OpenInboxes.ofEveryone(), measurementMap, filing, auditLog, Clock.systemUTC(), transactions);
    }

    private void rebind(Field field, Object dao) throws IllegalAccessException {
        field.setAccessible(true);
        saved.put(field, field.get(null));
        field.set(null, dao);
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
                }
                em.createQuery("delete from MeasurementsDeleted d where d.demographicNo in ?1")
                        .setParameter(1, List.of(patient, remainingChart)).executeUpdate();
                if (!reports.isEmpty()) {
                    em.createQuery("delete from ProviderLabRoutingModel p where p.labType='HL7' and p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from PatientLabRouting p where p.labType='HL7' and p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createNativeQuery("delete from providerLabRoutingLock where lab_no in (:reports)")
                            .setParameter("reports", reports).executeUpdate();
                    em.createQuery("delete from Hl7TextInfo h where h.labNumber in ?1").setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from PendingLabMeasurementFiling p where p.labNo in ?1")
                            .setParameter(1, reports).executeUpdate();
                    em.createQuery("delete from Hl7TextMessage h where h.id in ?1").setParameter(1, reports).executeUpdate();
                }
                em.createQuery("delete from DemographicMerged m where m.demographicNo=?1").setParameter(1, patient).executeUpdate();
                em.createQuery("delete from Demographic d where d.demographicNo in ?1")
                        .setParameter(1, List.of(patient, remainingChart)).executeUpdate();
            });
        } finally {
            if (oldFilter == null) CarlosProperties.getInstance().remove("HL7_LAB_MEASUREMENT_FILTER");
            else CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", oldFilter);
            for (var entry : saved.entrySet()) entry.getKey().set(null, entry.getValue());
        }
    }

    /** One result of a report; a blocked one says so in place of its value. */
    private static String result(String code, String value, String status) {
        return """
                {"resourceType": "Observation", "status": "%s", "code": {"coding": [{"system": "http://loinc.org",
                 "code": "%s", "display": "FAKE %s"}]}, "effectiveDateTime": "2025-03-04T10:20:00-05:00",
                 "issued": "2025-03-05T08:00:00-05:00", "valueQuantity": {"value": %s, "unit": "mmol/L"}}
                """.formatted(status, code, code, value);
    }

    private static String withheld(String code) {
        return """
                {"resourceType": "Observation", %s "status": "final", "code": {"coding": [{"system": "http://loinc.org",
                 "code": "%s", "display": "FAKE %s"}]}, "effectiveDateTime": "2025-03-04T10:20:00-05:00"}
                """.formatted(BLOCK, code, code);
    }

    /** A copy of the same report as an OLIS patient query returned it. */
    private String copy(String status, String issued, String... results) {
        var entries = new StringBuilder();
        var references = new ArrayList<String>();
        for (int i = 0; i < results.length; i++) {
            entries.append("{\"fullUrl\": \"urn:uuid:obs-").append(i).append("\", \"resource\": ").append(results[i]).append("},");
            references.add("{\"reference\": \"urn:uuid:obs-" + i + "\"}");
        }
        return """
                {"resourceType": "Bundle", "type": "searchset", "entry": [%s
                  {"fullUrl": "urn:uuid:dr", "resource": {"resourceType": "DiagnosticReport", "status": "%s", "issued": "%s",
                   "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "%s"}], "result": [%s]}}]}
                """.formatted(entries, status, issued, placerGroup, String.join(",", references));
    }

    private String withFiller(String bundle, boolean includeAccession) {
        String filler = """
                {"type":{"coding":[{"code":"FILL"}]},"value":"FILL-%s"},""".formatted(placerGroup);
        String accession = """
                {"type":{"coding":[{"code":"ACSN"}]},"value":"ACC-%s"},""".formatted(placerGroup);
        String identifiers = "\"identifier\": [";
        return bundle.replace(identifiers, identifiers + filler + (includeAccession ? accession : ""));
    }

    private OlisIngestionResult importCopy(Integer chart, String bundle) {
        var result = ingestion.ingestFhirBundle(bundle, false, chart, "999998", false, "999998").getFirst();
        reports.add(result.labNumber());
        return result;
    }

    private List<String> onChart() {
        return onChart(patient);
    }

    private List<String> onChart(int chart) {
        return tx.execute(status -> measurements.findByDemographicNo(chart).stream()
                .map(Measurement::getDataField).sorted().toList());
    }

    private long archived() {
        return tx.execute(status -> em.createQuery("select count(d) from MeasurementsDeleted d where d.demographicNo=?1", Long.class)
                .setParameter(1, patient).getSingleResult());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReplaceOnlyTheSameOrder_whenOneCopyOmitsTheAccession(boolean sameOrder) {
        // Both copies carry the same filler. Without ACSN the second uses its placer group
        // as the accession, so an accession-only lookup misses the first report.
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected"));
        if (!sameOrder) corrected = corrected.replace(placerGroup, placerGroup + "-OTHER");
        int first = importCopy(patient, withFiller(original, true)).labNumber();
        var next = importCopy(patient, withFiller(corrected, false));

        assertThat(next.priorVersionLabNumbers()).isEqualTo(sameOrder ? List.of(first) : List.of());
        assertThat(onChart()).isEqualTo(sameOrder ? List.of("5.4") : List.of("5.4", "9.1"));
        assertThat(archived()).isEqualTo(sameOrder ? 1 : 0);
        if (sameOrder) assertDisplayOrder(first, next.labNumber());
    }

    private void assertDisplayOrder(int original, int correction) {
        for (int opened : List.of(original, correction)) {
            String ids = tx.execute(status -> Hl7textResultsData.getMatchingLabsForDisplay(String.valueOf(opened)).labIds());
            assertThat(ids).as("history opened from report %d", opened).isEqualTo(original + "," + correction);
        }
    }

    @Test
    void shouldLeaveBothLabsUnread_whenALaterDeliveryMakesTheReviewedOrderAmbiguous() {
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        importCopy(patient, withFiller(fromLaboratory("4004", original), true));
        String correction = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.1", "corrected"));
        int reviewed = importCopy(patient, withFiller(correction, false)).labNumber();
        importCopy(patient, withFiller(fromLaboratory("5407", original.replace("9.1", "5.4")), false));

        String id = Integer.toString(reviewed);
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).isEqualTo(id);
        assertThat(Hl7textResultsData.getMatchingLabsForReview(id)).isEqualTo(id);
    }

    @Test
    void shouldKeepOnlyTheCorrectedValue_whenACorrectedCopyArrives() {
        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        assertThat(onChart()).containsExactly("9.1");

        importCopy(patient, copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected")));

        assertThat(onChart()).containsExactly("5.4");
        assertThat(archived()).isEqualTo(1);
    }

    private String fromLaboratory(String licence, String bundle) {
        return bundle.replace("\"identifier\": [{", "\"identifier\": [{"
                + "\"system\": \"http://ehealthontario.ca/fhir/NamingSystem/ca-on-lab-license-" + licence + "\", ");
    }

    private String withCardSystem(String province, String bundle) {
        String identified = forPatient(bundle).replace("1980-01-03", "1980-01-02");
        if (!province.isEmpty()) {
            String system = "ON".equals(province) ? "ca-on-patient-hcn" : "ca-bc-patient-healthcare-id";
            identified = identified.replace("\"value\": \"9999999997\"",
                    "\"system\": \"https://fhir.infoway-inforoute.ca/NamingSystem/"
                            + system + "\", \"value\": \"9999999997\"");
        }
        return identified;
    }

    private OlisIngestionResult importWithCardSystem(String province, String bundle) {
        return importWithCardSystem(patient, province, bundle);
    }

    private OlisIngestionResult importWithCardSystem(int chart, String province, String bundle) {
        var report = new OlisFhirBundleParser().parseJson(withCardSystem(province, bundle)).reports().getFirst();
        assertThat(report.placerGroupAssigner()).isEqualTo("2.16.840.1.113883.3.59.1:4004");
        assertThat(report.patient().hinProvince()).isEqualTo(province);
        var imported = ingestion.importIntoChart(report, chart, chart, "999998");
        reports.add(imported.labNumber());
        return imported;
    }

    private void setCardWithoutIssuer() {
        tx.executeWithoutResult(status -> {
            var chart = demographics.getDemographicById(patient);
            chart.setHin("9999999997");
            chart.setHcType("OT");
        });
    }

    @Test
    void shouldKeepCardIssuersSeparateInFilingAndReview_whenTheChartOmitsTheIssuer() {
        setCardWithoutIssuer();
        int first = importWithCardSystem("ON", fromLaboratory("4004",
                copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")))).labNumber();
        var other = importWithCardSystem("BC", fromLaboratory("4004",
                copy("final", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "final"))));
        String bc = String.valueOf(other.labNumber());
        assertAll(
                () -> assertThat(other.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(onChart()).containsExactly("5.4", "9.1"),
                () -> assertThat(archived()).isZero(),
                () -> assertThat(Hl7textResultsData.getMatchingLabsForDisplay(bc).labIds()).isEqualTo(bc),
                () -> assertThat(Hl7textResultsData.getMatchingLabsForReview(bc)).isEqualTo(bc));

        var correction = importWithCardSystem("ON", fromLaboratory("4004",
                copy("corrected", "2025-03-07T08:00:00-05:00", result(A1C, "6.8", "corrected"))));
        assertAll(
                () -> assertThat(correction.priorVersionLabNumbers()).containsExactly(first),
                () -> assertDisplayOrder(first, correction.labNumber()),
                () -> assertThat(olderWhenReviewed(correction.labNumber())).containsExactly(first),
                () -> assertThat(onChart()).containsExactly("5.4", "6.8"),
                () -> assertThat(archived()).isEqualTo(1));
    }

    @ParameterizedTest
    @CsvSource({"ON, BC", "BC, ON"})
    void shouldRememberTheFirstKnownIssuer_whenTheOriginalReportOmittedIt(String first, String other) {
        setCardWithoutIssuer();
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int unknown = importWithCardSystem("", original).labNumber();
        var identified = importWithCardSystem(first, original);
        var repeated = importWithCardSystem(first, original);
        assertThat(onChart()).containsExactly("9.1");
        var correction = importWithCardSystem(other, fromLaboratory("4004",
                copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"))));

        assertAll(
                () -> assertThat(identified.labNumber()).isNotEqualTo(unknown),
                () -> assertThat(repeated.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED),
                () -> assertThat(repeated.labNumber()).isEqualTo(identified.labNumber()),
                () -> assertThat(correction.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(olderWhenReviewed(correction.labNumber())).isEmpty(),
                () -> assertThat(onChart()).containsExactly("6.8", "9.1"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepAnIssuerlessCorrectionSeparate_whenTheChartNowNamesAnotherProvince(boolean merged) {
        setCardWithoutIssuer();
        var original = importWithCardSystem("BC", fromLaboratory("4004",
                copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"))));
        if (merged) mergeTheChart();
        int destination = merged ? remainingChart : patient;
        tx.executeWithoutResult(status -> demographics.getDemographicById(destination).setHcType("ON"));
        var correction = importWithCardSystem(destination, "", fromLaboratory("4004",
                copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"))));

        List<String> ids = List.of(original.labNumber().toString(), correction.labNumber().toString());
        assertAll(
                () -> assertThat(correction.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(ids.stream().map(id -> Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).toList())
                        .as("display histories").isEqualTo(ids),
                () -> assertThat(ids.stream().map(Hl7textResultsData::getMatchingLabsForReview).toList())
                        .as("review histories").isEqualTo(ids),
                () -> assertThat(onChart()).isEqualTo(merged ? List.of("9.1") : List.of("6.8", "9.1")),
                () -> { if (merged) assertThat(onChart(remainingChart)).containsExactly("6.8"); },
                () -> assertThat(archived()).isZero());
    }

    @Test
    void shouldCheckTheFiledChartsIssuer_whenOpeningAnUnmatchedReport() {
        setCardWithoutIssuer();
        int unlinked = importWithCardSystem("BC", fromLaboratory("4004",
                copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")))).labNumber();
        unlinkReport(unlinked);
        tx.executeWithoutResult(status -> demographics.getDemographicById(patient).setHcType("ON"));
        var filed = importWithCardSystem("", fromLaboratory("4004",
                copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"))));

        List<String> ids = List.of(String.valueOf(unlinked), filed.labNumber().toString());
        assertAll(
                () -> assertThat(charts(unlinked)).containsExactly(0),
                () -> assertThat(charts(filed.labNumber())).containsExactly(patient),
                () -> assertThat(filed.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(ids.stream().map(id -> Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).toList())
                        .as("display histories").isEqualTo(ids),
                () -> assertThat(ids.stream().map(Hl7textResultsData::getMatchingLabsForPatientMatch).toList())
                        .as("patient matching histories").isEqualTo(ids),
                () -> assertThat(ids.stream().map(Hl7textResultsData::getMatchingLabsForReview).toList())
                        .as("review histories").isEqualTo(ids));
    }

    private void setTwoCardsWithoutIssuers() {
        setCardWithoutIssuer();
        tx.executeWithoutResult(status -> {
            remainingChart = chart("9999999997");
            demographics.getDemographicById(remainingChart).setHcType("OT");
        });
    }

    @Test
    void shouldKeepAnotherChartsResultOutOfHistory_whenItIsTheOnlyCopyNamingAnIssuer() {
        setTwoCardsWithoutIssuers();
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int other = importWithCardSystem(remainingChart, "BC", original).labNumber();
        var here = importWithCardSystem("", original);

        assertThat(here.priorVersionLabNumbers()).isEmpty();
        assertThat(here.labNumber()).isNotEqualTo(other);
        assertThat(charts(other)).containsExactly(remainingChart);
        assertThat(charts(here.labNumber())).containsExactly(patient);
        String id = here.labNumber().toString();
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).isEqualTo(id);
        assertThat(olderWhenReviewed(here.labNumber())).isEmpty();
    }

    @Test
    void shouldKeepAnIssuerlessCorrectionSeparate_whenTwoChartsHoldTheSameNumberFromDifferentProvinces() {
        setTwoCardsWithoutIssuers();
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int on = importWithCardSystem("ON", original).labNumber();
        int bc = importWithCardSystem(remainingChart, "BC", original.replace("9.1", "5.4")).labNumber();
        var correction = importWithCardSystem("", fromLaboratory("4004",
                copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"))));

        List<String> ids = List.of(String.valueOf(on), String.valueOf(bc), String.valueOf(correction.labNumber()));
        assertAll(
                () -> assertThat(correction.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(charts(correction.labNumber())).containsExactly(patient),
                () -> assertThat(ids.stream().map(id -> Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).toList())
                        .as("display histories").isEqualTo(ids),
                () -> assertThat(ids.stream().map(Hl7textResultsData::getMatchingLabsForReview).toList())
                        .as("review histories").isEqualTo(ids),
                () -> assertThat(onChart()).containsExactly("6.8", "9.1"),
                () -> assertThat(onChart(remainingChart)).containsExactly("5.4"),
                () -> assertThat(archived()).isZero());
    }

    @Test
    void shouldKeepUnmatchedHistoriesSeparate_whenAChartLaterAcceptsOnlyOneProvince() {
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int on = importCopy(null, withCardSystem("ON", original)).labNumber();
        int bc = importCopy(null, withCardSystem("BC", original)).labNumber();
        int unknown = importCopy(null, withCardSystem("", original.replace("9.1", "6.1"))).labNumber();
        for (int lab : List.of(on, bc, unknown)) {
            String id = String.valueOf(lab);
            assertThat(charts(lab)).containsExactly(0);
            assertThat(Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).isEqualTo(id);
            assertThat(Hl7textResultsData.getMatchingLabsForReview(id)).isEqualTo(id);
        }

        tx.executeWithoutResult(status -> {
            var chart = demographics.getDemographicById(patient);
            chart.setHin("9999999997");
            chart.setHcType("ON");
        });
        assertThat(importWithCardSystem("ON", original).labNumber()).isEqualTo(on);
        assertThat(charts(on)).containsExactly(patient);
        assertThat(charts(bc)).containsExactly(0);
        assertThat(charts(unknown)).containsExactly(0);
        assertThat(onChart()).containsExactly("9.1");
        assertThat(Hl7textResultsData.getMatchingLabsForReview(String.valueOf(on))).isEqualTo(String.valueOf(on));

        // Filing the BC copy on its own chart cannot turn the remaining copy into an Ontario result.
        tx.executeWithoutResult(status -> {
            remainingChart = chart("9999999997");
            demographics.getDemographicById(remainingChart).setHcType("BC");
        });
        assertThat(importCopy(remainingChart, withCardSystem("BC", original)).labNumber()).isEqualTo(bc);
        assertThat(charts(bc)).containsExactly(remainingChart);
        assertThat(importWithCardSystem("ON", original).priorVersionLabNumbers()).containsExactly(on);
        assertThat(charts(unknown)).containsExactly(0);
        for (int lab : List.of(on, bc)) {
            String id = String.valueOf(lab);
            assertThat(Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).isEqualTo(id);
            assertThat(Hl7textResultsData.getMatchingLabsForReview(id)).isEqualTo(id);
        }
    }

    @Test
    void shouldKeepAnAmbiguousCardSeparate_whenOneLabUsesBothProvincesAcrossAccessionAndFiller() {
        setCardWithoutIssuer();
        // The older report omits the province. It shares a filler with ON and an accession with BC.
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int on = importWithCardSystem("ON", withFiller(original, true)).labNumber();
        int bc = importWithCardSystem("BC", original.replace("9.1", "5.4")).labNumber();
        String earlier = fromLaboratory("4004", copy("final", "2025-03-04T11:00:00-05:00", result(A1C, "6.1", "final")));
        var unknown = importWithCardSystem("", withFiller(earlier, false));

        List<String> ids = List.of(String.valueOf(on), String.valueOf(bc), String.valueOf(unknown.labNumber()));
        var displayed = ids.stream().map(id -> Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).toList();
        var reviewed = ids.stream().map(Hl7textResultsData::getMatchingLabsForReview).toList();

        String corrected = fromLaboratory("4004",
                copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected")));
        var replacement = importWithCardSystem("ON", withFiller(corrected, true));
        assertAll(
                () -> assertThat(unknown.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(displayed).as("display histories").isEqualTo(ids),
                () -> assertThat(reviewed).as("review histories").isEqualTo(ids),
                () -> assertThat(replacement.priorVersionLabNumbers()).containsExactly(on),
                () -> assertDisplayOrder(on, replacement.labNumber()),
                () -> assertThat(olderWhenReviewed(replacement.labNumber())).containsExactly(on),
                () -> assertThat(onChart()).containsExactly("5.4", "6.1", "6.8"),
                () -> assertThat(archived()).isEqualTo(1));
    }

    @Test
    void shouldKeepBothLabsReadings_whenTheyUseTheSameAccessionOnTheSameDay() {
        String original = fromLaboratory("4004", copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int first = importCopy(patient, original).labNumber();
        var other = importCopy(patient, original.replace("license-4004", "license-5407").replace("9.1", "5.4"));

        assertThat(other.priorVersionLabNumbers()).isEmpty();
        assertThat(onChart()).containsExactly("5.4", "9.1");
        var correction = importCopy(patient, original.replace("9.1", "6.8")
                .replace("2025-03-05", "2025-03-06").replace("final", "corrected"));
        assertThat(correction.priorVersionLabNumbers()).containsExactly(first);
        assertThat(onChart()).containsExactly("5.4", "6.8");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldKeepOrdersSeparate_whenACorrectionOmitsWhichOfTwoLabsIssuedIt() {
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        int first = importCopy(patient, fromLaboratory("4004", original)).labNumber();
        importCopy(patient, fromLaboratory("5407", original.replace("9.1", "5.4")));
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.1", "corrected"));
        var unknown = importCopy(patient, corrected);
        assertThat(onChart()).containsExactly("5.4", "6.1", "9.1");
        assertThat(unknown.priorVersionLabNumbers()).isEmpty();
        assertThat(archived()).isZero();

        var known = importCopy(patient, fromLaboratory("4004", corrected.replace("6.1", "6.8")
                .replace("2025-03-06", "2025-03-07")));
        assertThat(known.priorVersionLabNumbers()).containsExactly(first);
        assertThat(onChart()).containsExactly("5.4", "6.1", "6.8");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldKeepAnAmbiguousReportSeparate_whenItSharesAFillerWithOneLabAndAnAccessionWithAnother() {
        // All three reports have one placer group. The first lab supplies both other identifiers,
        // the second supplies neither. The unidentified report omits only the accession.
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        int first = importCopy(patient, withFiller(fromLaboratory("4004", original), true)).labNumber();
        int second = importCopy(patient, fromLaboratory("5407", original.replace("9.1", "5.4"))).labNumber();
        String earlier = copy("final", "2025-03-04T11:00:00-05:00", result(A1C, "6.1", "final"));
        var unknown = ingestion.ingestFhirBundle(withFiller(earlier, false), false, patient, "999997", false, "999997")
                .getFirst();
        reports.add(unknown.labNumber());
        assertThat(unknown.priorVersionLabNumbers()).isEmpty();
        assertThat(inbox(unknown.labNumber())).containsExactly("999997:N");
        assertThat(onChart()).containsExactly("5.4", "6.1", "9.1");

        List<Integer> reportsToOpen = List.of(first, second, unknown.labNumber());
        List<String> histories = reportsToOpen.stream()
                .map(id -> Hl7textResultsData.getMatchingLabsForDisplay(id.toString()).labIds()).toList();
        List<Integer> older = olderWhenReviewed(first);

        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"));
        var replacement = importCopy(patient, withFiller(fromLaboratory("4004", corrected), true));
        assertAll(
                () -> assertThat(histories).containsExactlyElementsOf(reportsToOpen.stream().map(String::valueOf).toList()),
                () -> assertThat(older).isEmpty(),
                () -> assertThat(replacement.priorVersionLabNumbers()).containsExactly(first),
                () -> assertThat(inbox(replacement.labNumber())).containsExactly("999998:N"),
                () -> assertThat(onChart()).containsExactly("5.4", "6.1", "6.8"),
                () -> assertThat(archived()).isEqualTo(1));

        // Without a filler this correction can see lab 4004 only through the unnamed original.
        // It must not replace lab 5407's reading or notify that lab's reader.
        var unnamed = ingestion.ingestFhirBundle(corrected.replace("6.8", "7.2"), false, patient, "999997", false, "999997")
                .getFirst();
        reports.add(unnamed.labNumber());
        assertAll(
                () -> assertThat(unnamed.priorVersionLabNumbers()).containsExactly(unknown.labNumber()),
                () -> assertThat(inbox(unnamed.labNumber())).containsExactly("999997:N"),
                () -> assertDisplayOrder(unknown.labNumber(), unnamed.labNumber()),
                () -> assertThat(onChart()).containsExactly("5.4", "6.8", "7.2"),
                () -> assertThat(archived()).isEqualTo(2));
    }

    @Test
    void shouldDeliverTheCorrection_whenAnotherLabUsedTheAccessionLastYear() {
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        String previousYear = original.replace("2025-03-", "2024-03-").replace("9.1", "5.4");
        int unrelated = importCopy(patient, fromLaboratory("5407", previousYear)).labNumber();

        // Last year's report shares the original's accession. The correction finds it only
        // through the original, which shares the correction's filler and omits its issuer.
        var first = ingestion.ingestFhirBundle(withFiller(original, false), false, patient, "999997", false, "999997")
                .getFirst();
        reports.add(first.labNumber());
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.8", "corrected"));
        var replacement = importCopy(patient, withFiller(fromLaboratory("4004", corrected), true));

        assertAll(
                () -> assertThat(first.priorVersionLabNumbers()).isEmpty(),
                () -> assertThat(replacement.priorVersionLabNumbers()).containsExactly(first.labNumber()),
                () -> assertThat(inbox(unrelated)).containsExactly("999998:N"),
                () -> assertThat(inbox(replacement.labNumber())).containsExactly("999997:N", "999998:N"),
                () -> assertDisplayOrder(first.labNumber(), replacement.labNumber()),
                () -> assertThat(onChart()).containsExactly("5.4", "6.8"),
                () -> assertThat(archived()).isEqualTo(1));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldCountTheUnlinkedLabOnlyForTheSamePatient_whenACorrectionOmitsTheLab(boolean samePatient) {
        tx.executeWithoutResult(status -> demographics.getDemographicById(patient).setHin("9999999997"));
        if (!samePatient) remainingChart = tx.execute(status -> chart("9999999998"));
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        String first = forPatient(fromLaboratory("4004", original)).replace("1980-01-03", "1980-01-02");
        String second = first.replace("license-4004", "license-5407").replace("9.1", "5.4");
        int a = importCopy(patient, first).labNumber();
        int b = importCopy(samePatient ? patient : remainingChart,
                samePatient ? second : second.replace("9999999997", "9999999998")).labNumber();

        unlinkReport(b);
        assertThat(onChart()).containsExactly("9.1");
        String correction = forPatient(copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.1", "corrected")))
                .replace("1980-01-03", "1980-01-02");
        var next = importCopy(patient, correction);

        assertThat(next.priorVersionLabNumbers()).isEqualTo(samePatient ? List.of() : List.of(a));
        String selected = String.valueOf(next.labNumber());
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(selected).labIds())
                .isEqualTo(samePatient ? selected : a + "," + selected);
        assertThat(charts(b)).containsExactly(0);
        assertThat(onChart()).isEqualTo(samePatient ? List.of("6.1", "9.1") : List.of("6.1"));
    }

    @Test
    void shouldFileOnlyTheLinkedCopy_whenTheNewerReleaseHasBeenUnlinked() {
        tx.executeWithoutResult(status -> demographics.getDemographicById(patient).setHin("9999999997"));
        String original = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")))
                .replace("1980-01-03", "1980-01-02");
        String later = fromLaboratory("4004", copy("corrected", "2025-03-06T08:00:00-05:00",
                result(A1C, "6.1", "corrected")));
        int unlinked = importCopy(patient, forPatient(later).replace("1980-01-03", "1980-01-02")).labNumber();
        unlinkReport(unlinked);

        var linked = importCopy(patient, original);

        assertThat(linked.priorVersionLabNumbers()).containsExactly(unlinked);
        assertDisplayOrder(linked.labNumber(), unlinked);
        assertThat(charts(unlinked)).containsExactly(0);
        assertThat(onChart()).containsExactly("9.1");
    }

    private void unlinkReport(int labNo) {
        var actor = new LoggedInInfo();
        var provider = new Provider();
        provider.setProviderNo("999998");
        actor.setLoggedInProvider(provider);
        try (var ignored = mockStatic(LogAction.class)) {
            var removal = unlink.unlinkReport(actor, labNo, "review match", "192.0.2.10", review.hl7Revision(labNo));
            assertThat(removal.archivedMeasurements()).isEqualTo(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldMatchALegacyCopy_whenOnlyOneLabIsKnown(boolean originalNamesLab) {
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        int first = importCopy(patient, originalNamesLab ? fromLaboratory("4004", original) : original).labNumber();
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "6.1", "corrected"));
        var next = importCopy(patient, originalNamesLab ? corrected : fromLaboratory("4004", corrected));
        assertThat(next.priorVersionLabNumbers()).containsExactly(first);
        assertThat(onChart()).containsExactly("6.1");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldRemoveTheValue_whenTheLaboratoryInvalidatesIt() {
        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00",
                result(A1C, "9.1", "final"), result(GLUCOSE, "5.1", "final")));

        importCopy(patient, copy("corrected", "2025-03-06T08:00:00-05:00",
                result(A1C, "9.1", "entered-in-error"), result(GLUCOSE, "5.1", "final")));

        assertThat(onChart()).containsExactly("5.1");
    }

    private String copyWithFinalRequest(String reportStatus, String issued) {
        return copy(reportStatus, issued, result(A1C, "9.1", "final"))
                .replace("\"result\": [", """
                        "contained": [
                          {"resourceType": "Specimen", "id": "sample", "collection": {"collectedDateTime": "2025-03-04"}},
                          {"resourceType": "ServiceRequest", "id": "request", "status": "unknown", "intent": "order",
                            "_status": {"extension": [{
                              "url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-ext-lab-request-status",
                              "valueCoding": {"code": "final"}}]}}],
                        "basedOn": [{"reference": "#request"}], "specimen": [{"reference": "#sample"}], "result": [
                        """);
    }

    @Test
    void shouldRemovePriorReadings_whenOnlyTheReportIsWithdrawn() {
        // Same specimen day in both the legacy and current stored forms. Only the report
        // changes status, so the legacy comparison must not discard the withdrawal.
        int first = importCopy(patient, copyWithFinalRequest("final", "2025-03-05T08:00:00-05:00")).labNumber();
        assertThat(onChart()).containsExactly("9.1");

        String withdrawn = copyWithFinalRequest("entered-in-error", "2025-03-06T08:00:00-05:00");
        var removal = importCopy(patient, withdrawn);

        assertThat(removal.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(removal.priorVersionLabNumbers()).containsExactly(first);
        assertThat(removal.measurementsFiled()).isZero();
        assertThat(onChart()).isEmpty();
        assertThat(archived()).isEqualTo(1);
        assertThat(importCopy(patient, withdrawn).status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
    }

    @Test
    void shouldKeepTheFullerCopysValue_whenOlisWithholdsItsRequest() {
        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00",
                result(A1C, "9.1", "final"), result(GLUCOSE, "5.1", "final")));

        importCopy(patient, copy("corrected", "2025-03-06T08:00:00-05:00",
                withheld(A1C), result(GLUCOSE, "6.2", "corrected")));

        // The released result is replaced; nothing is known about the withheld one.
        assertThat(onChart()).containsExactly("6.2", "9.1");
        assertThat(archived()).isEqualTo(1);
    }

    @Test
    void shouldKeepTheCorrectedValue_whenAnOlderCopyIsImportedAfterIt() {
        var correction = importCopy(patient, copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected")));

        var original = importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));

        assertThat(onChart()).containsExactly("5.4");
        assertDisplayOrder(original.labNumber(), correction.labNumber());
        assertThat(olderWhenReviewed(correction.labNumber())).containsExactly(original.labNumber());
        assertThat(olderWhenReviewed(original.labNumber())).isEmpty();
    }

    private List<Integer> olderWhenReviewed(int labNo) {
        return LabVersionChain.olderThan(labNo, Hl7textResultsData.getMatchingLabsForReview(Integer.toString(labNo)));
    }

    @Test
    void shouldFileOnlyWhatTheClinicsFilterAccepts_forNarrativeResults() {
        CarlosProperties.getInstance().setProperty("HL7_LAB_MEASUREMENT_FILTER", "^[0-9.]+");

        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"),
                result(GLUCOSE, "5.1", "final").replace("\"valueQuantity\": {\"value\": 5.1, \"unit\": \"mmol/L\"}",
                        "\"valueString\": \"FAKE narrative\"")));

        assertThat(onChart()).containsExactly("9.1");
    }

    /** Files a result from a direct feed with the same filler number as the OLIS report. */
    private void fileDirectReading(String source, String accession, String value) {
        var report = tx.execute(status -> {
            var message = new Hl7TextMessage();
            message.setType(source);
            message.setServiceName("Synthetic");
            message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString("FAKE".getBytes(StandardCharsets.UTF_8)));
            messages.persist(message);
            reports.add(message.getId());
            var info = new Hl7TextInfo();
            info.setLabNumber(message.getId());
            info.setAccessionNumber(accession);
            info.setFillerOrderNum(placerGroup);
            info.setObrDate("2025-03-04 10:20:00");
            info.setReportStatus("F");
            infos.persist(info);
            patients.persist(new PatientLabRouting(message.getId(), "HL7", patient));
            var reading = new Measurement();
            reading.setType("");
            reading.setDemographicId(patient);
            reading.setProviderNo("0");
            reading.setDataField(value);
            reading.setMeasuringInstruction("");
            reading.setComments("");
            reading.setDateObserved(new Date());
            reading.setAppointmentNo(0);
            String lab = message.getId().toString();
            return new LabMeasurementFilingDto(lab, patient, false, accession, placerGroup,
                    List.of(new FiledMeasurementDto(reading, Map.of("lab_no", lab))));
        });
        filing.fileAfterCommit(report);
    }

    @Test
    void shouldLeaveTheDirectFeedsReading_whenItsReportHasTheSameNumber() {
        fileDirectReading("SYNTHETIC-GENERIC", placerGroup, "7.7");
        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));

        assertThat(onChart()).containsExactly("7.7", "9.1");
    }

    @ParameterizedTest
    @CsvSource({"SYNTHETIC-GENERIC, true", "CLS, true", "CLS, false"})
    void shouldKeepTheOlisReading_whenADirectFeedReusesTheAccessionOrFiller(String source, boolean sameAccession) {
        importCopy(patient, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        String accession = sameAccession ? placerGroup : placerGroup + "-1";
        fileDirectReading(source, accession, "7.7");
        assertThat(onChart()).containsExactly("7.7", "9.1");

        // CLS groups a glucose tolerance series by filler even across different accessions.
        fileDirectReading(source, sameAccession ? accession : placerGroup + "-2", "6.8");
        assertThat(onChart()).containsExactly("6.8", "9.1");
        assertThat(archived()).isEqualTo(1);
    }

    private static final String CML = "OBX|1|ST|7010^FAKE GLUCOSE FASTING|H^CHEM|5.40|mmol/L|3.6-6.0|N|||F";
    private static final String OLIS = "OBX|1|NM|4548-4^FAKE Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F";

    /** The laboratory's own copy, in the chart and in the inbox of 977002, who has signed it. */
    private int laboratoryCopy(String accession, String day, String results) {
        return tx.execute(status -> {
            var message = new Hl7TextMessage();
            message.setType("CML");
            message.setServiceName("CML");
            message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(String.join("\r",
                    "MSH|^~\\&|Reports|CML|||202503051200-500||ORU^R01||1|2.3",
                    "PID|1|||9999999997^^ON|" + placerGroup + "^FAKE-OLIS||19800102|F",
                    "ORC|NW|" + accession + "|||F",
                    "OBR|1|" + accession + "||111F^FAKE||" + day + "|" + day, results).getBytes(StandardCharsets.UTF_8)));
            messages.persist(message);
            reports.add(message.getId());
            var info = new Hl7TextInfo();
            info.setLabNumber(message.getId());
            info.setAccessionNumber(accession);
            info.setObrDate(day.replaceFirst("(....)(..)(..)", "$1-$2-$3 00:00:00"));
            info.setReportStatus("F");
            infos.persist(info);
            patients.persist(new PatientLabRouting(message.getId(), "HL7", patient));
            providers.persist(new ProviderLabRoutingModel("977002", message.getId(), "A", "", new Date(), "HL7"));
            return message.getId();
        });
    }

    private OlisNormalizedReport fetched(String reportStatus, String results) {
        return released("20250305120000", reportStatus, results);
    }

    private OlisNormalizedReport released(String time, String reportStatus, String results) {
        return new OlisHl7v251ResponseParser().parseSingleReport(String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|" + time + "||ORU^R01|FAKE-1|P|2.5.1",
                "PID|1||9999999997^^^ON^JHN||" + placerGroup + "^FAKE-OLIS||19800102|F",
                "ORC|RE||FAKE-FILL|" + placerGroup,
                "OBR|1||FAKE-FILL|TR10101-1^FAKE^LN|||20250304102000||||||||||||||||||" + reportStatus,
                results));
    }

    private OlisIngestionResult importResults(String reportStatus, String results) {
        return deliver(fetched(reportStatus, results), patient, "999998");
    }

    private OlisIngestionResult deliver(OlisNormalizedReport report, Integer chart, String providerNo) {
        var result = ingestion.ingestNormalizedReport(report, chart, providerNo, providerNo);
        reports.add(result.labNumber());
        return result;
    }

    private List<String> inbox(int report) {
        return tx.execute(status -> providers.findAllLabRoutingByIdandType(report, "HL7").stream()
                .map(entry -> entry.getProviderNo() + ":" + entry.getStatus()).sorted().toList());
    }

    /** Equivalent tests can be listed in different orders, with abbreviations or with full names. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            CML + ";" + OLIS,
            "OBX|1|ST|7010^FAKE GLUCOSE||5.40|mmol/L|FASTING||||F;OBX|1|NM|4548-4^FAKE Glucose^LN|1|5.4|mmol/L|Fasting|N|||F",
            "OBX|1|ST|7010^FAKE GLUCOSE||7.40|mmol/L|3.6-6.0|H|||F;OBX|1|NM|4548-4^FAKE Glucose^LN|1|7.4|mmol/L|3.6 - 6.0|H|||F",
            "OBX|1|ST|7010^FAKE WBC||5.4|x|||||F!OBX|2|ST|7011^FAKE RBC||4.61|x|||||F!OBX|3|ST|7012^FAKE HB||131|g/L|||||F;"
                    + "OBX|1|NM|1-1^FAKE Hemoglobin^LN|1|131|g/L|||||F!OBX|2|NM|1-2^FAKE Leukocytes^LN|1|5.4|x|||||F"
                    + "!OBX|3|NM|1-3^FAKE Erythrocytes^LN|1|4.61|x|||||F!OBX|4|NM|3142-7^FAKE Weight stated^LN|1|70|kg|||||Z"})
    void shouldShowTheReportOnce_whenTheLaboratoryHasSentItItself(String sent, String fetched) {
        int own = laboratoryCopy(placerGroup.substring(9), "20250304", sent.replace('!', '\r'));

        var found = fetched("F", fetched.replace('!', '\r'));
        assertThat(ingestion.findReceivedFromLaboratory(List.of(found), patient)).containsExactly(found);

        List<String> logged = new ArrayList<>();
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            log.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), any(), any(), anyString()))
                    .thenAnswer(entry -> logged.add(entry.getArgument(6)));
            for (int time = 0; time < 2; time++) {
                var imported = importResults("F", fetched.replace('!', '\r'));

                assertThat(imported.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
                assertThat(imported.labNumber()).isEqualTo(own);
                // Whoever asked OLIS for it finds it in the inbox, too.
                assertThat(inbox(own)).containsExactly("977002:A", "999998:N");
            }
        }
        assertThat(logged).isNotEmpty().allSatisfy(entry -> assertThat(entry)
                .startsWith("reason=received from the laboratory; ").contains("ORC.4=" + placerGroup, "OBR.4=TR10101-1"));
        assertThat(onChart()).isEmpty();
    }

    @Test
    void shouldKeepTheReport_whenOnlyThePanelIsFinalAndTheObservationStatusIsUnknown() {
        laboratoryCopy(placerGroup.substring(9), "20250304",
                "OBX|1|NM|4548-4^FAKE 4548-4|1|9.1|mmol/L|||||F");
        String bundle = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "unknown"));
        assertThat(importCopy(patient, bundle).status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
    }

    @ParameterizedTest
    @CsvSource({"final, DUPLICATE_SKIPPED", "cancelled, INGESTED", "corrected, INGESTED"})
    void shouldKeepAnOlisOrderChange_whenItsFinalObservationMatchesTheDirectReport(
            String requestStatus, OlisIngestionResult.Status expected) {
        int own = laboratoryCopy(placerGroup.substring(9), "20250304",
                "OBX|1|NM|4548-4^FAKE 4548-4|1|9.1|mmol/L|||||F");
        // The report and observation remain final. Only the ServiceRequest extension changes.
        String bundle = copyWithFinalRequest("final", "2025-03-05T08:00:00-05:00")
                .replace("\"code\": \"final\"", "\"code\": \"" + requestStatus + "\"");

        var imported = importCopy(patient, bundle);

        assertThat(imported.status()).isEqualTo(expected);
        if (expected == OlisIngestionResult.Status.DUPLICATE_SKIPPED) {
            assertThat(imported.labNumber()).isEqualTo(own);
        } else {
            assertThat(imported.labNumber()).isNotEqualTo(own);
            assertThat(inbox(imported.labNumber())).containsExactly("977002:N", "999998:N");
            assertThat(imported.reopenedForAmendmentOrCancellation()).isTrue();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "true; 20250304; F; 5.40; 5.41; ;",
            "true; 20250304; F; mmol/L; mg/dL; ;",
            "true; 20250304; F; 3.6-6.0; 3.6-5.0; ;",
            "true; 20250304; F; |N|; |A|; ;",
            "true; 20250304; F; |||F; |||C; ;",
            "true; 20250304; F; GLUCOSE; POTASSIUM; ;",
            "true; 20250303; F; ; ; ;",
            "false; 20250304; F; ; ; ;",
            "true; 20250304; P; ; ; ;",
            "true; 20250304; F; ; ; !NTE|1|L|FAKE hemolyzed;",
            "true; 20250304; F; ; ; !OBX|2|NM|1-4^FAKE Glucose 2h^LN|1|7.1|mmol/L|||||F;"})
    void shouldStoreTheReport_whenItIsNotWhatTheLaboratoryHasSent(
            boolean sameNumber, String day, String reportStatus, String was, String is, String more) {
        int own = laboratoryCopy(sameNumber ? placerGroup.substring(9) : "OTHER-NUMBER", day,
                was == null ? CML : CML.replace(was, is));

        assertThat(ingestion.findReceivedFromLaboratory(
                List.of(fetched(reportStatus, (more == null ? OLIS : OLIS + more).replace('!', '\r'))), patient)).isEmpty();

        var imported = importResults(reportStatus, (more == null ? OLIS : OLIS + more).replace('!', '\r'));

        assertThat(imported.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(inbox(imported.labNumber())).contains("999998:N");
        assertThat(inbox(own)).containsExactly("977002:A");
    }

    /** How far a result is out of its range, and what the range is said to be, are a part of the result. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"3.6-6.0|H; 3.6 - 6.0|HH", "3.6-6.0|H; 3.6 - 6.0|L", "FASTING|H; SEE NOTE|H",
            "<=6.0|H; <6.0|H", "3.6-6.0|H; 3.6-6.0 FASTING|H", "3.6-6.0|A; 3.6-6.0|"})
    void shouldStoreTheReport_whenItsFlagOrRangeReadsDifferently(String sent, String fetched) {
        laboratoryCopy(placerGroup.substring(9), "20250304", "OBX|1|ST|7010^FAKE GLUCOSE||7.4|mmol/L|" + sent + "|||F");
        String result = "OBX|1|NM|4548-4^FAKE Glucose^LN|1|7.4|mmol/L|" + fetched + "|||F";

        assertThat(ingestion.findReceivedFromLaboratory(List.of(fetched("F", result)), patient)).isEmpty();
        assertThat(importResults("F", result).status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
    }

    @Test
    void shouldReachEveryoneWithTheLaboratorysCopy_whenOlisSendsACorrection() {
        laboratoryCopy(placerGroup.substring(9), "20250304", CML);
        importResults("F", OLIS);

        var corrected = importResults("C", OLIS.replace("|5.4|", "|4.5|").replace("|||F", "|||C"));

        assertThat(corrected.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(inbox(corrected.labNumber())).containsExactly("977002:N", "999998:N");
    }

    @Test
    void shouldKeepTheCorrection_whenTheCopyThatEqualsTheLaboratorysComesOnceMore() {
        int own = laboratoryCopy(placerGroup.substring(9), "20250304", CML);
        importResults("F", OLIS);
        String corrected = OLIS.replace("|5.4|", "|7.7|").replace("|||F", "|||C");
        int correction = deliver(released("20250306120000", "C", corrected), patient, "999998").labNumber();

        // A search page that was opened before the correction still holds the first copy.
        var again = deliver(fetched("F", OLIS), patient, "999996");

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(own);
        assertThat(onChart()).containsExactly("7.7");
        // Whoever imported it gets the correction along with it.
        assertThat(inbox(own)).containsExactly("977002:A", "999996:N", "999998:N");
        assertThat(inbox(correction)).containsExactly("977002:N", "999996:N", "999998:N");

        // Released after the correction, the same values are news.
        assertThat(deliver(released("20250307120000", "F", OLIS), patient, "999998").status())
                .isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(onChart()).containsExactly("5.4");
    }

    @Test
    void shouldShowTheReportOnce_whenTheLaboratorysCopyIsInTheMergedChart() {
        int own = laboratoryCopy(placerGroup.substring(9), "20250304", CML);
        mergeTheChart();

        assertThat(ingestion.findReceivedFromLaboratory(List.of(fetched("F", OLIS)), remainingChart)).hasSize(1);
        assertThat(deliver(fetched("F", OLIS), null, "999998").labNumber()).isEqualTo(own);
    }

    @Test
    void shouldFileTheSameResults_whenAStoredUnmatchedReportIsMatchedByHand() {
        int stored = importCopy(null, copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"),
                result("718-7", "88", "entered-in-error"), withheld(GLUCOSE))).labNumber();
        assertThat(onChart()).isEmpty();

        matching.matchPatientLab(Integer.toString(stored), "HL7", patient, "999998");

        // Neither the invalidated value nor the notice that stands in place of the blocked one.
        assertThat(onChart()).containsExactly("9.1");
    }

    @ParameterizedTest
    @CsvSource({
            "999999999701, 999999999702, 1980-01-03, false",
            "999999999701, 999999999701, 1980-01-04, false",
            "999999999701, 999999999701, 1980-01-03, true",
            "9999999997AB, 9999999997CD, 1980-01-03, true",
            "UNKNOWN, UNKNOWN, 1980-01-03, false",
            "'', '', 1980-01-03, false"})
    void shouldMatchOnlyTheSameReportedPatient_whenOlisCopiesShareAFiller(
            String firstHin, String nextHin, String birthDate, boolean samePatient) {
        // The last two digits of a Newfoundland and Labrador number are part of the number.
        // An Ontario version code, in contrast, is a separate field in the stored report.
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected"));
        int first = importCopy(null, forPatient(withFiller(original, true)).replace("9999999997", firstHin)).labNumber();
        int next = importCopy(null, forPatient(withFiller(corrected, false)).replace("9999999997", nextHin)
                .replace("1980-01-03", birthDate)).labNumber();
        assertThat(charts(first)).containsExactly(0);
        assertThat(charts(next)).containsExactly(0);

        matching.matchPatientLab(Integer.toString(first), "HL7", patient, "999998");

        assertThat(charts(first)).containsExactly(patient);
        assertThat(charts(next)).containsExactly(samePatient ? patient : 0);
        assertThat(onChart()).containsExactly(samePatient ? "5.4" : "9.1");
    }

    /** The report names a practitioner by licence number, type and province; one clinician's record holds the rest. */
    @ParameterizedTest
    @CsvSource({
            "MDL, ON, 77777, CPSO, , true",
            "MDL, ON, 77777, , , true",
            "'', '', 77777, CPSO, , true",
            "MDL, ON, 77777, CNORNP, , false",
            "MDL, MB, 77777, CPSO, , false",
            "NPL, ON, 77777, CNORNP, , true",
            "NPL, ON, 77777, CNORN, , true",
            "NPL, ON, 77777, CPSO, , false",
            "NPL, ON, 77777, , , false",
            "ML, ON, 77777, CMO, , true",
            "PHARM, ON, 77777, OCP, , true",
            "DDSL, ON, 77777, CPSO, , false",
            "MDL, ON, , CPSO, 077777, false"})
    void shouldReachTheClinicianWhoHoldsTheLicence_byTypeAndProvince(
            String type, String province, String number, String recordType, String billingNumber, boolean found) {
        var clinician = new Provider("977001", "FAKE-CLINICIAN", "doctor", "F", "", "FAKE");
        clinician.setPractitionerNo(number);
        clinician.setPractitionerNoType(recordType);
        clinician.setOhipNo(billingNumber);
        tx.executeWithoutResult(status -> em.persist(clinician));
        try {
            String practitioner = "77777^FAKE-CLINICIAN^FAKE^^^^^^^^^^" + type + "^^^^^^^^^" + province;
            var result = ingestion.ingestNormalizedReport(new OlisHl7v251ResponseParser().parseSingleReport(String.join("\r",
                    "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20250304120000||ORU^R01|FAKE-1|P|2.5.1",
                    "PID|1||FAKE-MRN^^^FAKE-LAB^MR||" + placerGroup + "^FAKE",
                    "ORC|RE||FAKE-FILL|" + placerGroup + "||||||||" + practitioner,
                    "OBR|1||FAKE-FILL|TR10101-1^FAKE^LN|||20250304102000||||||||||||||||||F",
                    "OBX|1|NM|4548-4^FAKE^LN|1|5.4|%||N|||F")), null, null, "SYSTEM");
            reports.add(result.labNumber());

            assertThat(result.routedProviderNos()).containsExactly(found ? "977001" : "0");
        } finally {
            tx.executeWithoutResult(status ->
                    em.createQuery("delete from Provider p where p.providerNo='977001'").executeUpdate());
        }
    }

    /** The same report for a patient whom the clinic knows by health number. */
    private String forPatient(String bundle) {
        return bundle.replace("{\"resourceType\": \"DiagnosticReport\",",
                "{\"resourceType\": \"DiagnosticReport\", \"contained\": [{\"resourceType\": \"Patient\", \"id\": \"p\","
                        + " \"identifier\": [{\"type\": {\"coding\": [{\"code\": \"JHN\"}]}, \"value\": \"9999999997\"}],"
                        + " \"name\": [{\"family\": \"" + placerGroup + "\", \"given\": [\"FAKE-OLIS\"]}],"
                        + " \"gender\": \"female\", \"birthDate\": \"1980-01-03\"}],"
                        + " \"subject\": {\"reference\": \"#p\"},");
    }

    private List<Integer> charts(int report) {
        return tx.execute(status -> patients.findByLabNoAndLabType(report, "HL7").stream()
                .map(PatientLabRouting::getDemographicNo).toList());
    }

    @Test
    void shouldPutTheStoredReportIntoTheChart_whenItIsImportedThere() {
        // Its birth date differs by a day from the chart's, so nobody was matched when it was stored.
        String first = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        String corrected = forPatient(copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected")));
        int older = importCopy(null, first).labNumber();
        int newer = importCopy(null, corrected).labNumber();
        assertThat(newer).isNotEqualTo(older);
        assertThat(charts(newer)).containsExactly(0);

        var imported = importCopy(patient, first);

        assertThat(imported.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(imported.matchedDemographicNo()).isEqualTo(patient);
        assertThat(imported.measurementsFiled()).isEqualTo(1);
        assertThat(charts(older)).containsExactly(patient);
        assertThat(charts(newer)).containsExactly(patient);
        // Its corrected copy goes along, and the chart gets that copy's value.
        assertThat(onChart()).containsExactly("5.4");

        assertThat(importCopy(patient, corrected).measurementsFiled()).isZero();
        assertThat(onChart()).containsExactly("5.4");
    }

    /** The search page names the chart; a poll finds the remaining one by the health number. */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRecogniseTheReport_whenItsChartWasMergedIntoAnother(boolean polled) {
        String first = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "5.4", "final")))
                .replace("1980-01-03", "1980-01-02");
        String corrected = forPatient(copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "7.7", "corrected")))
                .replace("1980-01-03", "1980-01-02");
        int stored = importCopy(patient, first).labNumber();
        mergeTheChart();
        Integer chart = polled ? null : (Integer) remainingChart;

        var again = importCopy(chart, first);

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(stored);
        assertThat(onChart()).containsExactly("5.4");
        assertThat(onChart(remainingChart)).isEmpty();

        var correction = ingestion.ingestFhirBundle(corrected, false, chart, "999996", false, "999996").getFirst();
        reports.add(correction.labNumber());

        assertThat(correction.priorVersionLabNumbers()).containsExactly(stored);
        assertThat(charts(correction.labNumber())).containsExactly(remainingChart);
        // Whoever had the first copy learns of the correction, and the wrong value stays in neither chart.
        List<String> inbox = tx.execute(status -> providers.findAllLabRoutingByIdandType(correction.labNumber(), "HL7").stream()
                .map(entry -> entry.getProviderNo() + ":" + entry.getStatus()).sorted().toList());
        assertThat(inbox).containsExactly("999996:N", "999998:N");
        assertThat(onChart()).isEmpty();
        assertThat(onChart(remainingChart)).containsExactly("7.7");
    }

    /** Somebody searches OLIS in a chart that was merged into another one, and imports what was found. */
    @Test
    void shouldFileInTheRemainingChart_whenTheMergedOneIsOpen() {
        mergeTheChart();
        String first = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "5.4", "final")))
                .replace("1980-01-03", "1980-01-02");
        String corrected = forPatient(copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "7.7", "corrected")))
                .replace("1980-01-03", "1980-01-02");
        importCopy(null, first);
        assertThat(onChart(remainingChart)).containsExactly("5.4");

        var imported = importCopy(patient, corrected);

        assertThat(imported.matchedDemographicNo()).isEqualTo(remainingChart);
        assertThat(charts(imported.labNumber())).containsExactly(remainingChart);
        assertThat(onChart(remainingChart)).containsExactly("7.7");
        assertThat(onChart()).isEmpty();
    }

    @Test
    void shouldAddOneInboxEntry_whenTheSameImportIsSentTwiceAtOnce() throws Exception {
        String bundle = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        int stored = importCopy(patient, bundle).labNumber();
        try (var senders = Executors.newFixedThreadPool(2)) {
            var sent = tx.execute(status -> {
                // Somebody signs the report off, so neither import gets to its inbox entries yet.
                providers.lockRoutingReport(stored);
                var both = List.of(senders.submit(() -> importStored(bundle)), senders.submit(() -> importStored(bundle)));
                assertThatThrownBy(() -> both.getFirst().get(1, TimeUnit.SECONDS)).isInstanceOf(TimeoutException.class);
                return both;
            });
            assertThat(List.of(sent.getFirst().get(60, TimeUnit.SECONDS).routedProviderNos(),
                    sent.getLast().get(60, TimeUnit.SECONDS).routedProviderNos()))
                    .containsExactlyInAnyOrder(List.of("999997"), List.of());
        }
        List<String> inbox = tx.execute(status -> providers.findAllLabRoutingByIdandType(stored, "HL7").stream()
                .map(entry -> entry.getProviderNo() + ":" + entry.getStatus()).sorted().toList());
        assertThat(inbox).containsExactly("999997:N", "999998:N");
    }

    @Test
    void shouldStoreOneCopy_whenTwoImportsOfItOverlap() throws Exception {
        String bundle = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        // Each import waits here for the other, so that neither has stored its copy when both have looked for one.
        var bothLooked = new CyclicBarrier(2);
        Hl7TextMessageDao meetingPoint = mock(Hl7TextMessageDao.class, delegatesTo(messages));
        doAnswer(call -> {
            try {
                bothLooked.await(2, TimeUnit.SECONDS);
            } catch (TimeoutException | BrokenBarrierException alone) {
                // The other import is not let in before this one has ended.
            }
            messages.persist(call.getArgument(0));
            return null;
        }).when(meetingPoint).persist(any(Hl7TextMessage.class));
        OlisInboxIngestionService service = ingestion(meetingPoint);
        List<OlisIngestionResult> results = new ArrayList<>();
        try (var senders = Executors.newFixedThreadPool(2)) {
            Callable<OlisIngestionResult> send = () ->
                    service.ingestFhirBundle(bundle, false, patient, "999998", false, "999998").getFirst();
            for (var sent : senders.invokeAll(List.of(send, send))) {
                results.add(sent.get());
            }
        }
        reports.addAll(results.stream().map(OlisIngestionResult::labNumber).distinct().toList());

        assertThat(results).extracting(OlisIngestionResult::status).containsExactlyInAnyOrder(
                OlisIngestionResult.Status.INGESTED, OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(results.getFirst().labNumber()).isEqualTo(results.getLast().labNumber());
        assertThat(onChart()).containsExactly("9.1");
    }

    private OlisIngestionResult importStored(String bundle) {
        return ingestion.ingestFhirBundle(bundle, false, null, "999997", false, "999997").getFirst();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDisplayOnlyTheSamePatientsVersions_whenTwoChartsSharePlacerAndFiller(boolean merged) {
        String original = copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final"));
        String corrected = copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected"));
        int first = importCopy(patient, withFiller(original, true)).labNumber();
        if (merged) {
            mergeTheChart();
        } else {
            remainingChart = tx.execute(status -> chart(null));
        }
        int next = importCopy(remainingChart, withFiller(corrected, false)).labNumber();

        for (int selected : List.of(first, next)) {
            String id = Integer.toString(selected);
            String expected = merged ? first + "," + next : id;
            assertThat(Hl7textResultsData.getMatchingLabs(id)).isEqualTo(expected);
            assertThat(Hl7textResultsData.getMatchingLabsForDisplay(id).labIds()).isEqualTo(expected);
        }
    }

    @Test
    void shouldCompareTheReportedPatient_whenDisplayingUnmatchedOlisVersions() {
        String original = forPatient(copy("final", "2025-03-05T08:00:00-05:00", result(A1C, "9.1", "final")));
        String corrected = forPatient(copy("corrected", "2025-03-06T08:00:00-05:00", result(A1C, "5.4", "corrected")));
        int first = importCopy(null, original).labNumber();
        int next = importCopy(null, corrected).labNumber();
        int other = importCopy(null, original.replace("9999999997", "9999999998").replace("9.1", "7.3")).labNumber();

        assertThat(charts(first)).containsExactly(0);
        assertThat(charts(next)).containsExactly(0);
        assertThat(charts(other)).containsExactly(0);
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(Integer.toString(first)).labIds())
                .isEqualTo(first + "," + next);
        assertThat(Hl7textResultsData.getMatchingLabsForDisplay(Integer.toString(other)).labIds())
                .isEqualTo(Integer.toString(other));
    }
}
