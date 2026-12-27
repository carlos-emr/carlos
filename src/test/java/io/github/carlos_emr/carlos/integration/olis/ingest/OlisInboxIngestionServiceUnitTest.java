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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Unit tests for {@link OlisInboxIngestionService} verifying OSCAR 19 storage/routing invariants
 * ({@code hl7TextMessage.type = "OLIS_HL7"}, {@code providerLabRouting.lab_type = "HL7"},
 * {@code patientLabRouting.lab_type = "HL7"}), {@code #857} {@code LabAttachmentReference},
 * Placer Group version chaining &amp; unsigned reopening, idempotent deduplication, and
 * blocked-data measurement isolation.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10b — OlisInboxIngestionService OSCAR 19 Invariants & Version Chaining")
@ExtendWith(MockInvocationReleaseExtension.class)
class OlisInboxIngestionServiceUnitTest {

    private Hl7TextMessageDao hl7TextMessageDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private LabRoutingLookupDao labRoutingLookupDao;
    private DemographicDao demographicDao;
    private DemographicMergedDao merges;
    private MeasurementMapDao measurementMapDao;
    private OscarLogDao auditLog;
    private OlisInboxIngestionService service;

    private AtomicInteger nextLabId;
    private int lastRoutingId;
    private List<Hl7TextMessage> storedMessages;
    private List<Hl7TextInfo> storedInfos;
    private List<ProviderLabRoutingModel> storedProviderRoutings;
    private List<PatientLabRouting> storedPatientRoutings;
    private List<Measurement> storedMeasurements;
    private List<MeasurementsExt> storedMeasurementsExts;

    @BeforeEach
    void setUp() {
        hl7TextMessageDao = mock(Hl7TextMessageDao.class);
        hl7TextInfoDao = mock(Hl7TextInfoDao.class);
        providerLabRoutingDao = mock(ProviderLabRoutingDao.class);
        patientLabRoutingDao = mock(PatientLabRoutingDao.class);
        labRoutingLookupDao = mock(LabRoutingLookupDao.class);
        demographicDao = mock(DemographicDao.class);
        merges = mock(DemographicMergedDao.class);
        measurementMapDao = mock(MeasurementMapDao.class);
        auditLog = mock(OscarLogDao.class);

        nextLabId = new AtomicInteger(1000);
        storedMessages = new ArrayList<>();
        storedInfos = new ArrayList<>();
        storedProviderRoutings = new ArrayList<>();
        storedPatientRoutings = new ArrayList<>();
        storedMeasurements = new ArrayList<>();
        storedMeasurementsExts = new ArrayList<>();

        doAnswer(inv -> {
            Hl7TextMessage msg = inv.getArgument(0);
            int id = nextLabId.incrementAndGet();
            setField(msg, "id", id);
            storedMessages.add(msg);
            when(hl7TextMessageDao.find(id)).thenReturn(msg);
            return null;
        }).when(hl7TextMessageDao).persist(any(Hl7TextMessage.class));

        doAnswer(inv -> {
            Hl7TextInfo info = inv.getArgument(0);
            storedInfos.add(info);
            return null;
        }).when(hl7TextInfoDao).persist(any(Hl7TextInfo.class));

        doAnswer(inv -> {
            ProviderLabRoutingModel row = inv.getArgument(0);
            setField(row, "id", ++lastRoutingId);
            storedProviderRoutings.add(row);
            return null;
        }).when(providerLabRoutingDao).persist(any(ProviderLabRoutingModel.class));
        doAnswer(inv -> storedProviderRoutings.removeIf(row -> row.getId().equals(inv.getArgument(0))))
                .when(providerLabRoutingDao).remove(any(Object.class));

        doAnswer(inv -> {
            PatientLabRouting row = inv.getArgument(0);
            storedPatientRoutings.add(row);
            return null;
        }).when(patientLabRoutingDao).persist(any(PatientLabRouting.class));

        when(hl7TextInfoDao.searchByAccessionNumber(anyString())).thenAnswer(inv -> {
            String acc = inv.getArgument(0);
            return storedInfos.stream().filter(i -> acc.equals(i.getAccessionNumber())).toList();
        });
        when(hl7TextInfoDao.findByFillerOrderNumber(anyString())).thenAnswer(inv -> {
            String fill = inv.getArgument(0);
            return storedInfos.stream().filter(i -> fill.equals(i.getFillerOrderNum())).toList();
        });
        when(hl7TextInfoDao.findLabelHistory(anyString(), anyString(), any(), any())).thenAnswer(inv -> {
            String acc = inv.getArgument(0);
            return storedInfos.stream().filter(i -> acc.equals(i.getAccessionNumber())).toList();
        });
        when(providerLabRoutingDao.findAllLabRoutingByIdandType(anyInt(), anyString())).thenAnswer(inv -> {
            int labNo = inv.getArgument(0);
            String type = inv.getArgument(1);
            return storedProviderRoutings.stream()
                    .filter(r -> Integer.valueOf(labNo).equals(r.getLabNo()) && type.equals(r.getLabType()))
                    .toList();
        });
        when(providerLabRoutingDao.findByLabNoAndLabTypeAndProviderNo(anyInt(), anyString(), anyString()))
                .thenAnswer(inv -> {
                    int labNo = inv.getArgument(0);
                    String type = inv.getArgument(1);
                    String prov = inv.getArgument(2);
                    return storedProviderRoutings.stream()
                            .filter(r -> Integer.valueOf(labNo).equals(r.getLabNo())
                                    && type.equals(r.getLabType())
                                    && prov.equals(r.getProviderNo()))
                            .toList();
                });
        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), anyString())).thenAnswer(inv -> {
            int labNo = inv.getArgument(0);
            String type = inv.getArgument(1);
            return storedPatientRoutings.stream()
                    .filter(r -> r.getLabNo() == labNo && type.equals(r.getLabType()))
                    .toList();
        });
        when(patientLabRoutingDao.findByLabNoAndLabTypeForUpdate(anyInt(), anyString())).thenAnswer(inv ->
                patientLabRoutingDao.findByLabNoAndLabType(inv.getArgument(0), inv.getArgument(1)));
        when(measurementMapDao.findOntarioFlowsheet(anyString(), any(), anyBoolean())).thenReturn(List.of());
        when(measurementMapDao.findMeasurements(anyString(), anyString(), anyString())).thenReturn(List.of());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
        service = new OlisInboxIngestionService(
                new OlisHl7v251ResponseParser(),
                new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(ZoneId.of("America/Toronto")),
                hl7TextMessageDao,
                hl7TextInfoDao,
                providerLabRoutingDao,
                patientLabRoutingDao,
                labRoutingLookupDao,
                new OlisPatientResolver(labRoutingLookupDao, demographicDao, new DemographicMergeResolver(merges)),
                OpenInboxes.ofEveryone(),
                measurementMapDao,
                RecordedMeasurementFiling.into(storedMeasurements, storedMeasurementsExts),
                auditLog,
                fixedClock,
                mock(PlatformTransactionManager.class));
    }

    @Test
    void shouldPersistOscar19InvariantsAndMeasurementsWithOlisStatus_whenIngestingAbnormalReport() {
        Demographic chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setProviderNo("999998");
        chart.setHin("9999999991");
        chart.setLastName("Fake-Last");
        chart.setSex("F");
        chart.setYearOfBirth("1985");
        chart.setMonthOfBirth("01");
        chart.setDateOfBirth("01");
        when(labRoutingLookupDao.findOlisCandidates("9999999991")).thenReturn(List.of(chart));
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        when(labRoutingLookupDao.findProvidersByLicence(eq("55555"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999998"));
        when(measurementMapDao.findOntarioFlowsheet(eq("718-7"), any(), eq(true)))
                .thenReturn(List.<Object[]>of(new Object[]{"HGB", "g/L"}));

        String er7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB^4040|CARLOS|CARLOS|20261220100000||ORU^R01|FAKE-1|P|2.5.1",
                "PID|1||9999999991^^^ON^JHN^AB||FAKE-LAST^FAKE-FIRST||19850101|F",
                "ORC|RE|PLAC-1|FILL-1|PGN-1||||||||55555^FAKE-DOC^JANE",
                "OBR|1|PLAC-1|FILL-1|TR10101-1^CBC^LN|||202612200900|||||||||||||||||HEMATOLOGY|F",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|88|g/L|120-160|L|||F|||202612200930|FAKE-LAB",
                "NTE|1|L|Low hemoglobin verified");

        OlisNormalizedReport report = new OlisHl7v251ResponseParser().parseSingleReport(er7);
        OlisIngestionResult result = service.ingestNormalizedReport(report, null, null, "SYSTEM");

        assertThat(result.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(result.labNumber()).isEqualTo(1001);
        assertThat(result.matchedDemographicNo()).isEqualTo(420);
        assertThat(result.routedProviderNos()).containsExactly("999998");
        assertThat(result.labAttachmentReference().key()).isEqualTo("HL7:1001");
        assertThat(result.measurementsFiled()).isEqualTo(1);

        // Mandatory OSCAR 19 storage invariants
        assertThat(storedMessages).hasSize(1);
        assertThat(storedMessages.get(0).getType()).isEqualTo("OLIS_HL7");
        assertThat(storedInfos).hasSize(1);
        assertThat(storedInfos.get(0).getResultStatus()).isEqualTo("A");
        assertThat(storedInfos.get(0).getAccessionNumber()).isEqualTo("PGN-1");
        assertThat(storedInfos.get(0).getFillerOrderNum()).isEqualTo("FILL-1");

        // Mandatory routing invariants: NEVER "OLIS_HL7"
        assertThat(storedProviderRoutings).hasSize(1);
        assertThat(storedProviderRoutings.get(0).getLabType()).isEqualTo("HL7");
        assertThat(storedProviderRoutings.get(0).getStatus()).isEqualTo("N");

        assertThat(storedPatientRoutings).hasSize(1);
        assertThat(storedPatientRoutings.get(0).getLabType()).isEqualTo("HL7");
        assertThat(storedPatientRoutings.get(0).getDemographicNo()).isEqualTo(420);

        // Discrete measurement + measurementsExt with olis_status
        assertThat(storedMeasurements).hasSize(1);
        assertThat(storedMeasurements.get(0).getType()).isEqualTo("HGB");
        assertThat(storedMeasurements.get(0).getDataField()).isEqualTo("88");
        Map<String, String> extMap = storedMeasurementsExts.stream()
                .collect(Collectors.toMap(MeasurementsExt::getKeyVal, MeasurementsExt::getVal));
        assertThat(extMap)
                .containsEntry("lab_no", "1001")
                .containsEntry("identifier", "718-7")
                .containsEntry("name", "Hemoglobin")
                .containsEntry("comments", "Low hemoglobin verified")
                .containsEntry("abnormal", "L")
                .containsEntry("olis_status", "F")
                .containsEntry("other_id", "0-0");
    }

    @Test
    void shouldSendFurtherPartialResults_toTheDoctorOfTheEarlierVersion() {
        String first = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-further", "status": "partial",
                  "identifier": [{"value": "FAKE-FURTHER-1"}],
                  "contained": [{"resourceType": "Observation", "id": "result", "status": "final",
                    "code": {"coding": [{"code": "90001-1", "display": "FAKE Result"}]}, "valueString": "FAKE-VALUE"}],
                  "result": [{"reference": "#result"}]}}]}
                """;
        int earlier = service.ingestFhirBundle(first, false, 501, "999997", false, "999997").getFirst().labNumber();
        storedProviderRoutings.getFirst().setStatus("A");

        OlisIngestionResult further = service.ingestFhirBundle(
                first.replace("FAKE-VALUE", "FAKE-VALUE AND MORE"), false, 501, "999998", false, "999998").getFirst();

        assertThat(further.priorVersionLabNumbers()).containsExactly(earlier);
        assertThat(storedInfos.getLast().getReportStatus()).isEqualTo("P");
        assertThat(inbox(further.labNumber())).containsExactlyInAnyOrder("999998:N", "999997:N");
        assertThat(further.reopenedForAmendmentOrCancellation()).isFalse();
    }

    @Test
    void shouldReopenAnAcknowledgedPartialReport_whenAllItsResultsAreWithdrawn() {
        String partial = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-withdrawn", "status": "partial",
                  "identifier": [{"value": "FAKE-WITHDRAWN-1"}],
                  "contained": [{"resourceType": "Observation", "id": "result", "status": "preliminary",
                    "code": {"coding": [{"code": "90001-1", "display": "FAKE Result"}]}, "valueString": "FAKE-VALUE"}],
                  "result": [{"reference": "#result"}]}}]}
                """;
        service.ingestFhirBundle(partial, false, 501, "999997", false, "999997");
        storedProviderRoutings.getFirst().setStatus("A");

        OlisIngestionResult withdrawn = service.ingestFhirBundle(
                partial.replace("\"status\": \"preliminary\"", "\"status\": \"entered-in-error\""),
                false, 501, null, false, "999998").getFirst();

        assertThat(withdrawn.reopenedForAmendmentOrCancellation()).isTrue();
        assertThat(withdrawn.routedProviderNos()).contains("999997");
        assertThat(storedInfos.getLast().getReportStatus()).isEqualTo("P");
    }

    @Test
    void shouldChainVersionsAndReopenAcknowledgedProviderUnread_whenAmendmentOrCancellationArrives() {
        when(labRoutingLookupDao.findProvidersByLicence(eq("55555"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999998"));

        String v1Final = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220100000||ORU^R01|FAKE-V1|P|2.5.1",
                "PID|1||9999999992^^^ON^JHN||FAKE-CHAIN^PATIENT||19800202|M",
                "ORC|RE||FILL-CHAIN-1|PGN-CHAIN-1||||||||55555^FAKE-DOC^JANE",
                "OBR|1||FILL-CHAIN-1|TR10101-1^Chemistry^LN|||202612200900||||||||||||||||||F",
                "OBX|1|NM|2345-7^Glucose^LN|1|5.2|mmol/L|3.6-6.0|N|||F");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisIngestionResult r1 = service.ingestNormalizedReport(parser.parseSingleReport(v1Final), 501, null, "SYSTEM");
        assertThat(r1.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);

        // Simulate clinician acknowledging v1 and setting a manual label
        storedProviderRoutings.get(0).setStatus("A");
        storedInfos.get(0).setLabel("Annual Physical");

        // Duplicate delivery of v1 MUST be skipped idempotently
        OlisIngestionResult dup = service.ingestNormalizedReport(parser.parseSingleReport(v1Final), 501, null, "SYSTEM");
        assertThat(dup.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(dup.labNumber()).isEqualTo(r1.labNumber());
        assertThat(storedMessages).hasSize(1);

        // Amended v2 arrives for the same Placer Group Number / Filler Order Number
        String v2Amended = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220140000||ORU^R01|FAKE-V2|P|2.5.1",
                "PID|1||9999999992^^^ON^JHN||FAKE-CHAIN^PATIENT||19800202|M",
                "ORC|RE||FILL-CHAIN-1|PGN-CHAIN-1||||||||55555^FAKE-DOC^JANE",
                "OBR|1||FILL-CHAIN-1|TR10101-1^Chemistry^LN|||202612200900||||||||||||||||||C",
                "OBX|1|NM|2345-7^Glucose^LN|1|11.8|mmol/L|3.6-6.0|H|||C");

        OlisIngestionResult r2 = service.ingestNormalizedReport(parser.parseSingleReport(v2Amended), 501, null, "SYSTEM");

        assertThat(r2.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(r2.labNumber()).isNotEqualTo(r1.labNumber());
        assertThat(r2.priorVersionLabNumbers()).containsExactly(r1.labNumber());
        assertThat(r2.reopenedForAmendmentOrCancellation()).isTrue();
        // Both versions retained without overwriting prior version
        assertThat(storedMessages).hasSize(2);
        assertThat(storedInfos).hasSize(2);
        assertThat(storedInfos.get(1).getLabel()).isEqualTo("Annual Physical");
        // Reopened as unread ("N") under lab_type = "HL7"
        ProviderLabRoutingModel v2Routing = storedProviderRoutings.stream()
                .filter(r -> r.getLabNo().equals(r2.labNumber()))
                .findFirst().orElseThrow();
        assertThat(v2Routing.getLabType()).isEqualTo("HL7");
        assertThat(v2Routing.getStatus()).isEqualTo("N");
        assertThat(v2Routing.getProviderNo()).isEqualTo("999998");
    }

    @ParameterizedTest
    @CsvSource({
            "501, FAKE-PGN-7, FAKE-PGN-8, false",
            "501, :4004^ISO, :5407^ISO, false",
            "502, FAKE-PGN-7, FAKE-PGN-8, false",
            "502, :4004^ISO, :5407^ISO, false",
            "502, FAKE-PGN-7, FAKE-PGN-7, true"})
    void shouldInheritLabelsAndRecipientsOnlyForTheSameOrder_whenOnePatientHasARepeatedFillerNumber(
            int chart, String original, String replacement, boolean sameOrder) {
        int prior = service.ingestNormalizedReport(newborn("", ""), 501, "999998", "999998").labNumber();
        storedInfos.getFirst().setLabel("FAKE annual check");
        storedProviderRoutings.getFirst().setStatus("A");
        if (chart != 501) {
            var link = new DemographicMerged();
            link.setDemographicNo(501);
            link.setMergedTo(chart);
            when(merges.findCurrentByDemographicNo(501)).thenReturn(List.of(link));
            when(merges.findCurrentByMergedTo(chart)).thenReturn(List.of(link));
        }

        String message = newborn(original, replacement).rawHl7Message()
                .replace("5.2|mmol/L|3.6-6.0|N|||F", "11.8|mmol/L|3.6-6.0|H|||C");
        var correction = new OlisHl7v251ResponseParser().parseSingleReport(message);
        var result = service.ingestNormalizedReport(correction, chart, "999997", "999997");

        assertThat(result.priorVersionLabNumbers()).isEqualTo(sameOrder ? List.of(prior) : List.of());
        assertThat(storedInfos.getLast().getLabel()).isEqualTo(sameOrder ? "FAKE annual check" : "");
        assertThat(result.reopenedForAmendmentOrCancellation()).isEqualTo(sameOrder);
        assertThat(inbox(result.labNumber())).containsExactlyInAnyOrderElementsOf(
                sameOrder ? List.of("999997:N", "999998:N") : List.of("999997:N"));
    }

    @ParameterizedTest
    @CsvSource({
            "OLIS_HL7, 502, 9999999995, ''", "GDML, 501, 9999999996, ''",
            "OLIS_HL7, 501, 9999999996, FAKE annual check"})
    void shouldTakeTheLabelOnlyFromTheSameReport_whenAnotherOneHasItsNumber(
            String feed, int chart, String healthNumber, String label) {
        OlisNormalizedReport report = namedReport("", "");
        service.ingestNormalizedReport(new OlisHl7v251ResponseParser().parseSingleReport(
                report.rawHl7Message().replace("9999999996", healthNumber).replace("|5.2|", "|4.9|")),
                chart, "999997", "999997");
        storedMessages.getFirst().setType(feed);
        storedInfos.getFirst().setLabel("FAKE annual check");

        service.ingestNormalizedReport(report, 501, "999998", "999998");

        assertThat(storedInfos).hasSize(2);
        assertThat(storedInfos.getLast().getLabel()).isEqualTo(label);
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-17T21:15:00-05:00, 20261217211500-0500, 2026-12-17 21:15:00",
            "2026-12-18T02:15:00Z, 20261217211500-0500, 2026-12-17 21:15:00",
            "2026-12-18T02:15:00.250Z, 20261217211500-0500, 2026-12-17 21:15:00",
            "2026-07-15T03:10:00Z, 20260714231000-0400, 2026-07-14 23:10:00",
            "2026-12-17, 20261217000000, 2026-12-17 00:00:00"})
    @ResourceLock("java.util.TimeZone")
    void shouldStoreAndShowTheClinicsTime_whenAFhirReportStatesItsTimeZone(
            String collected, String stored, String shown) throws Exception {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
        try {
            service.ingestFhirBundle(glucoseBundle(collected, "11.8"), false, 501, null, false, "999998");

            String er7 = storedText(storedMessages.getFirst());
            assertThat(er7).contains("|" + stored + "|");
            OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
            chart.init(er7);
            assertThat(chart.getServiceDate()).isEqualTo(shown);
            assertThat(chart.getTimeStamp(0, 0)).isEqualTo(shown);
            assertThat(storedInfos.getFirst().getObrDate()).isEqualTo(shown);
        } finally {
            TimeZone.setDefault(before);
        }
    }

    @Test
    @ResourceLock("java.util.TimeZone")
    void shouldKeepEveningClinicDateInObrDate_whenServiceTimeLacksSeconds() {
        TimeZone before = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("America/Toronto"));
        try {
            String eveningHl7 = String.join("\r",
                    "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|202612172130-0500||ORU^R01|FAKE-EVE-1|P|2.5.1",
                    "PID|1||9999999991^^^^JHN^^^^ON&Ontario&HL70347||FAKE-PATIENT^FAKE-A||19850101|F",
                    "ORC|RE||FAKE-FILL-EVE|FAKE-PGN-EVE",
                    "OBR|1||FAKE-FILL-EVE|TR10101-1^FAKE Panel^HL79901|||202612172115-0500||||||||||||||||||F",
                    "OBX|1|NM|2345-7^FAKE Glucose^HL79902|1|5.2|mmol/L|3.6-6.0|N|||F");

            OlisNormalizedReport report = new OlisHl7v251ResponseParser().parseSingleReport(eveningHl7);
            service.ingestNormalizedReport(report, 501, "999998", "999998");

            assertThat(storedInfos.getFirst().getObrDate()).isEqualTo("2026-12-17 21:15:00");
            assertThat(OlisObservationTime.storedText(null)).isEmpty();
        } finally {
            TimeZone.setDefault(before);
        }
    }

    @Test
    void shouldNotFileAReportAgain_whenItsStoredCopyHasUtcTimes() {
        String bundle = glucoseBundle("2026-12-17T21:15:00-05:00", "11.8");
        int lab = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst().labNumber();
        // The form in which such a report was stored before its times followed the clinic's zone.
        String utcCopy = storedText(storedMessages.getFirst())
                .replace("20261217211500-0500", "20261218021500")
                .replace("20261217223000-0500", "20261218033000");
        assertThat(utcCopy).doesNotContain("-0500").contains("|20261218021500|").contains("|20261218033000|");
        storedMessages.getFirst().setBase64EncodedeMessage(
                Base64.getEncoder().encodeToString(utcCopy.getBytes(StandardCharsets.UTF_8)));

        OlisIngestionResult again = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst();

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
        assertThat(storedMessages).hasSize(1);

        // A corrected value is still a new version of that report.
        OlisIngestionResult corrected = service.ingestFhirBundle(
                glucoseBundle("2026-12-17T21:15:00-05:00", "5.2"), false, 501, null, false, "999998").getFirst();
        assertThat(corrected.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(corrected.priorVersionLabNumbers()).containsExactly(lab);
    }

    @Test
    void shouldNotFileAPartialReportAgain_whenItsStoredCopyCountedAsCancelled() {
        String bundle = glucoseBundle("2026-12-17T21:15:00-05:00", "11.8")
                .replaceFirst("\"status\": \"final\"", "\"status\": \"cancelled\"")
                .replace("\"status\": \"final\"", "\"status\": \"partial\"");
        int lab = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst().labNumber();
        // An earlier build stored exactly this text: UTC times, and the number it gave a cancelled report.
        String earlierCopy = """
                MSH|^~\\&|OLIS||CARLOS|CARLOS|20261218033000||ORU^R01^ORU_R01|OLIS-379418d2824a533f|P|2.5.1
                PID|1||||^^||||||||||||||
                ORC|RE||PGN-TORONTO-1|PGN-TORONTO-1||||||||
                OBR|1||PGN-TORONTO-1|^^LN|||20261218021500||||||||^||||||||||P|||
                OBX|1|NM|2345-7^Glucose^LN|1|11.8|mmol/L|||||X|||20261218021500|
                """.replace('\n', '\r');
        storedMessages.getFirst().setBase64EncodedeMessage(
                Base64.getEncoder().encodeToString(earlierCopy.getBytes(StandardCharsets.UTF_8)));

        OlisIngestionResult again = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst();

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
    }

    @Test
    void shouldNotFileAReportAgain_whenItsStoredCopyNumberedAnUnnumberedResult() {
        OlisNormalizedReport report = firstOfTwoReports("20261222113000", String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1",
                "OBR|1||FAKE-FILL-1|TR10401-9^FAKE Culture^HL79901|||20261219090000||||||||||||||||||F",
                "OBX|1|ST|664-3^FAKE Gram stain^HL79902||FAKE-GRAM||||||F",
                "OBX|2|ST|630-4^FAKE Organism^HL79902|1|FAKE-ORGANISM||||||F"));
        int lab = service.ingestNormalizedReport(report, 501, null, "SYSTEM").labNumber();
        storeInstead("""
                MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261222113000||ORU^R01^ORU_R01|OLIS-1a490c8a8057d06b|P|2.5.1
                PID|1||9999999991^^^^JHN^HN||FAKE-PATIENT^FAKE-A^||19850101|F|||||||||||9999999991HN
                ORC|RE||FAKE-FILL-1|FAKE-PGN-1||||||||
                OBR|1||FAKE-FILL-1|TR10401-9^FAKE Culture^HL79901|||20261219090000||||||||||||||||||F|||
                OBX|1|ST|664-3^FAKE Gram stain^HL79902|1|FAKE-GRAM||||||F|||20261219090000|
                OBX|2|ST|630-4^FAKE Organism^HL79902|1|FAKE-ORGANISM||||||F|||20261219090000|
                """);

        OlisIngestionResult again = service.ingestNormalizedReport(report, 501, null, "SYSTEM");

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
    }

    @ParameterizedTest
    @CsvSource({
            "2, 2, 1, 20261219090000, F, F", "2, 2, '', 20261219090000, F, F", "2, 2, 1, 20261219, F, F",
            "2, 2, '', '', '', ''", "2, 2, '', 20261219, '', F", "2, 2, '', 202612190900-0500, F, F",
            "1, 1, '', 20261219, '', ''", "1, 1, '', '', '', ''",
            "1, 2, '', 20261219090000, F, F", "1, 2, '', 20261219, F, F", "1, 2, 1, 202612190900-0500, F, F",
            "1, 2, '', '', '', ''",
            "2, 1, '', 20261219090000, F, F", "2, 1, '', 20261219, F, F", "2, 1, 1, 202612190900-0500, F, F",
            "2, 1, '', '', '', ''"})
    void shouldNotStoreAReportAgain_whenItComesBackInALaterAnswer(
            int firstPage, int secondPage, String subId, String collected, String reportStatus, String resultStatus) {
        String order = String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1",
                "OBR|1||FAKE-FILL-1|TR10101-1^FAKE Panel^HL79901|||" + collected + "||||||||||||||||||" + reportStatus,
                "OBX|1|NM|2345-7^FAKE Glucose^HL79902|" + subId + "|5.2|mmol/L|3.6-6.0|N|||" + resultStatus,
                "OBX|2|NM|718-7^FAKE Hemoglobin^HL79902|" + subId + "|142|g/L|120-160||||" + resultStatus);
        OlisNormalizedReport first = firstOfAnswer("20261222113000", "FAKE-1", order, firstPage);
        OlisNormalizedReport later = firstOfAnswer("20261222121500", "FAKE-2", order, secondPage);
        int lab = service.ingestNormalizedReport(first, 501, "999998", "999998").labNumber();

        OlisIngestionResult again = service.ingestNormalizedReport(later, 501, "999998", "999998");

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
        assertThat(storedMessages).hasSize(1);
        assertThat(inbox(lab)).containsExactly("999998:N");
    }

    @Test
    void shouldNotFileAnOrderedTestAgain_whenItIsFetchedLater() {
        String ordered = String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1",
                "OBR|1||FAKE-FILL-1|TR10101-1^FAKE Panel^HL79901|||||||||||||||||||||O");
        int lab = service.ingestNormalizedReport(
                firstOfTwoReports("20261222113000", ordered), 501, null, "SYSTEM").labNumber();
        // The lists sort by this date, so they need one: the time at which OLIS answered.
        assertThat(storedInfos.getFirst().getObrDate()).isEqualTo("2026-12-22 11:30:00");

        OlisIngestionResult later = service.ingestNormalizedReport(
                firstOfTwoReports("20261223080000", ordered), 501, null, "SYSTEM");

        assertThat(later.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(later.labNumber()).isEqualTo(lab);
    }

    @Test
    void shouldNotFileAReportAgain_whenItsStoredCopyFilledInTimeAndStatus() {
        String bundle = """
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-report", "status": "final",
                  "issued": "2026-12-20T22:00:00Z", "identifier": [{"value": "FAKE-REPORT-1"}],
                  "contained": [{"resourceType": "Observation", "id": "result",
                     "code": {"coding": [{"code": "718-7", "display": "FAKE Hemoglobin"}]}, "valueString": "142"}],
                  "result": [{"reference": "#result"}]}}]}
                """;
        int lab = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst().labNumber();
        storeInstead("""
                MSH|^~\\&|OLIS||CARLOS|CARLOS|20261220220000||ORU^R01^ORU_R01|OLIS-379418d2824a533f|P|2.5.1
                PID|1||||^^||||||||||||||
                ORC|RE||FAKE-REPORT-1|FAKE-REPORT-1||||||||
                OBR|1||FAKE-REPORT-1|^^LN|||20261220220000||||||||^||||||||||F|||
                OBX|1|ST|718-7^FAKE Hemoglobin^LN|1|142||||||F|||20261220220000|
                """);

        OlisIngestionResult again = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst();

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
    }

    @Test
    void shouldRecogniseTheStoredCopy_whenATestHasOnlySomeOfItsResults() {
        String bundle = glucoseBundle("2026-12-17T21:15:00-05:00", "11.8")
                .replace("\"status\": \"final\"", "\"status\": \"partial\"")
                .replaceFirst("\"status\": \"partial\"", "\"status\": \"final\"");
        int lab = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst().labNumber();
        // What every copy so far says: P for the test, which already is the status of the whole report.
        assertThat(storedText(storedMessages.getFirst()))
                .containsPattern("OBR\\|1\\|[^\r]*\\|P\\|").doesNotContain("ZRS|");

        OlisIngestionResult again = service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst();

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(again.labNumber()).isEqualTo(lab);
    }

    @ParameterizedTest
    @CsvSource({"320", "920"})
    void shouldStoreAndFileTheReturnedResults_whenTheSearchCarriedAConsentWarning(String code) throws Exception {
        String bundle = glucoseBundle("2026-12-17T21:15:00-05:00", "11.8").replace("\"entry\": [", """
                "entry": [
                    {"resource": {"resourceType": "OperationOutcome", "issue": [{"severity": "warning",
                      "code": "suppressed", "details": {"coding": [{"code": "%s"}]}}]}},""".formatted(code));

        OlisIngestionResult result =
                service.ingestFhirBundle(bundle, false, 501, null, false, "999998").getFirst();

        assertThat(result.measurementsFiled()).isEqualTo(1);
        assertThat(storedMeasurements).singleElement()
                .satisfies(filed -> assertThat(filed.getDataField()).isEqualTo("11.8"));
        // The copy says that OLIS may have kept something back, so it never counts as complete.
        assertThat(storedText(storedMessages.getFirst()))
                .contains("|11.8|mmol/L|").contains("[OLIS " + code + "]")
                .doesNotContain(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
        // After a 920 the patient's block holds for every result of the answer: readable, and marked as blocked.
        OlisHl7DisplayHandler chart = new OlisHl7DisplayHandler();
        chart.init(storedText(storedMessages.getFirst()));
        assertThat(chart.isTestResultBlocked(0, 0)).isEqualTo("920".equals(code));
        assertThat(chart.getOBXResult(0, 0)).isEqualTo("11.8");
    }

    private static String storedText(Hl7TextMessage message) {
        return new String(Base64.getDecoder().decode(message.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
    }

    private static String glucoseBundle(String collected, String value) {
        return """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "entry": [
                    {
                      "fullUrl": "urn:uuid:obs-time",
                      "resource": {
                        "resourceType": "Observation",
                        "id": "obs-time",
                        "status": "final",
                        "code": {"coding": [{"system": "http://loinc.org", "code": "2345-7", "display": "Glucose"}]},
                        "effectiveDateTime": "%s",
                        "valueQuantity": {"value": %s, "unit": "mmol/L"}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:sp-time",
                      "resource": {
                        "resourceType": "Specimen",
                        "id": "sp-time",
                        "collection": {"collectedDateTime": "%s"}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:dr-time",
                      "resource": {
                        "resourceType": "DiagnosticReport",
                        "id": "dr-time",
                        "status": "final",
                        "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "PGN-TORONTO-1"}],
                        "issued": "2026-12-17T22:30:00-05:00",
                        "specimen": [{"reference": "urn:uuid:sp-time"}],
                        "result": [{"reference": "urn:uuid:obs-time"}]
                      }
                    }
                  ]
                }
                """.formatted(collected, value, collected);
    }

    @Test
    void shouldNeverPersistRawBlockedMeasurements_andShouldTagSensitiveOverrideMetadata() {
        String blockedJson = """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "entry": [
                    {
                      "fullUrl": "urn:uuid:obs-1",
                      "resource": {
                        "resourceType": "Observation",
                        "id": "obs-1",
                        "status": "final",
                        "code": {"coding": [{"code": "718-7", "display": "Hemoglobin"}]},
                        "valueString": "FAKE-SENSITIVE-VALUE",
                        "dataAbsentReason": {"coding": [{"code": "masked"}]}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:dr-1",
                      "resource": {
                        "resourceType": "DiagnosticReport",
                        "id": "dr-1",
                        "status": "final",
                        "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "PGN-BLK-1"}],
                        "result": [{"reference": "urn:uuid:obs-1"}]
                      }
                    }
                  ]
                }
                """;

        // Without override -> zero measurements written (blocked value isolated)
        List<OlisIngestionResult> withoutOverride = service.ingestFhirBundle(
                blockedJson, false, 601, "999998", false, "999998");
        assertThat(withoutOverride).hasSize(1);
        assertThat(withoutOverride.get(0).measurementsFiled()).isZero();
        assertThat(storedMeasurements).isEmpty();

        // With clinician consent override on an unblocked value -> sensitive_override = true
        String overriddenJson = """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "entry": [
                    {
                      "fullUrl": "urn:uuid:obs-2",
                      "resource": {
                        "resourceType": "Observation",
                        "id": "obs-2",
                        "status": "final",
                        "code": {"coding": [{"code": "718-7", "display": "Hemoglobin"}]},
                        "effectiveDateTime": "2026-12-18T09:30:00-05:00",
                        "valueQuantity": {"value": 132, "unit": "g/L"}
                      }
                    },
                    {
                      "fullUrl": "urn:uuid:dr-2",
                      "resource": {
                        "resourceType": "DiagnosticReport",
                        "id": "dr-2",
                        "status": "final",
                        "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "PGN-OVR-1"}],
                        "result": [{"reference": "urn:uuid:obs-2"}]
                      }
                    }
                  ]
                }
                """;

        List<OlisIngestionResult> withOverride = service.ingestFhirBundle(
                overriddenJson, false, 601, "999998", true, "999998");
        assertThat(withOverride).hasSize(1);
        assertThat(withOverride.get(0).measurementsFiled()).isEqualTo(1);
        assertThat(storedMeasurementsExts)
                .anyMatch(ext -> "sensitive_override".equals(ext.getKeyVal()) && "true".equals(ext.getVal()));
    }

    @Test
    void shouldIngestPolledRspK11PageAndReturnContinuationPointer_viaPollCallbackSeam() {
        String polledRsp = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220110000||RSP^K11|POLL-1|P|2.5.1",
                "MSA|AA|QRY-POLL-1",
                "QAK|QRY-POLL-1|OK",
                "PID|1||9999999993^^^ON^JHN||FAKE-POLL^ONE||19900101|F",
                "ORC|RE||FILL-POLL-1|PGN-POLL-1",
                "OBR|1||FILL-POLL-1|TR10101-1^Panel^LN|||202612201000||||||||||||||||||F",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|130|g/L|120-160|N|||F",
                "DSC|FAKE-NEXT-PAGE-99|I");

        OlisProviderPollState target = new OlisProviderPollState();
        target.setScopeType(OlisProviderPollState.SCOPE_PROVIDER_Z04);
        target.setProviderNo("999997");

        OlisPollIngestionCallback.IngestionPageSummary first = service.ingestResponsePage(polledRsp, target, "SYSTEM");
        assertThat(first.reportsReceived()).isEqualTo(1);
        assertThat(first.reportsIngested()).isEqualTo(1);
        assertThat(first.reportsDuplicate()).isZero();
        assertThat(first.continuationPointer()).isEqualTo("FAKE-NEXT-PAGE-99");
        assertThat(storedProviderRoutings.get(0).getProviderNo()).isEqualTo("999997");
        assertThat(storedProviderRoutings.get(0).getLabType()).isEqualTo("HL7");

        // Re-polling identical page reports duplicate cleanly
        OlisPollIngestionCallback.IngestionPageSummary second = service.ingestResponsePage(polledRsp, target, "SYSTEM");
        assertThat(second.reportsReceived()).isEqualTo(1);
        assertThat(second.reportsIngested()).isZero();
        assertThat(second.reportsDuplicate()).isEqualTo(1);
    }

    @Test
    void shouldStoreRedactedEr7InsteadOfRawHl7_whenIngestingBlockedHl7WithoutOverride() {
        String blockedHl7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|BLK-RAW-1|P|2.5.1",
                "PID|1||9999999994^^^ON^JHN||FAKE-BLK^PATIENT||19820304|F",
                "ZPD|1|Y|N",
                "ORC|RE||FILL-BLK-RAW|PGN-BLK-RAW",
                "OBR|1||FILL-BLK-RAW|TR10101-1^Sensitive^LN|||202612201100||||||||||||||||||F",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|FAKE-LEAK-999|g/L|120-160|HH|||F");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisNormalizedReport report = parser.parseSingleReport(blockedHl7);
        assertThat(report.containsBlockedData()).isTrue();
        assertThat(report.overrideApplied()).isFalse();

        OlisIngestionResult res = service.ingestNormalizedReport(report, 701, "999998", "999998");
        assertThat(res.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(res.measurementsFiled()).isZero();

        String storedEr7 = new String(
                java.util.Base64.getMimeDecoder().decode(storedMessages.get(0).getBase64EncodedeMessage()),
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(storedEr7)
                .contains(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER)
                .doesNotContain("FAKE-LEAK-999")
                .doesNotContain("|g/L|")
                .doesNotContain("|120-160|")
                .doesNotContain("|HH|");
    }

    @Test
    void shouldLeaveOutTheCopiedToNumber_whenOnlyABillingNumberEqualsIt() {
        when(labRoutingLookupDao.findProvidersByLicence(eq("55555"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999998"));
        when(labRoutingLookupDao.findProviders(eq("ohip_no"), eq("888888"), eq(true), any(), eq(false)))
                .thenReturn(List.of("999999"));

        String hl7WithCc = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|FAKE-CC-1|P|2.5.1",
                "PID|1||9999999995^^^ON^JHN||FAKE-CC^PATIENT||19850606|M",
                "ORC|RE||FILL-CC-1|PGN-CC-1||||||||55555^FAKE-ORDER^DOC",
                "OBR|1||FILL-CC-1|TR10101-1^CBC^LN|||202612201100|||||||||55555^FAKE-ORDER^DOC||||||||CH|F|||888888^FAKE-CC^DOC",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|135|g/L|120-160|N|||F");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisIngestionResult res = service.ingestNormalizedReport(
                parser.parseSingleReport(hl7WithCc), 702, null, "SYSTEM");

        assertThat(res.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(res.routedProviderNos()).containsExactly("999998");
    }

    @ParameterizedTest
    @CsvSource({
            "2025-03-04T10:20:00-05:00, 2025-03-04T15:20:00Z",
            "2025-03-04T15:20:00Z, 2025-03-04T15:20:00Z",
            "2025-03-04T15:20:00.250Z, 2025-03-04T15:20:00Z"})
    void shouldFileFhirResultUnderItsCollectionTime_whenTheTimeCarriesAnOffset(String collected, String instant) {
        service.ingestFhirBundle(a1cBundle("PGN-TIME-1", "final", "9.1", collected, "2025-03-05T08:00:00-05:00"),
                false, 601, "999998", false, "999998");

        Date expected = Date.from(Instant.parse(instant));
        assertThat(storedMeasurements).singleElement()
                .satisfies(m -> assertThat(m.getDateObserved()).isEqualTo(expected));
        // The layout every reader of this extension knows, in the server's own time zone.
        assertThat(extension("datetime")).isEqualTo(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(expected));
    }

    @ParameterizedTest
    @CsvSource({"2025-03-04, 2025-03-04", "2025-03, 2025-03-01", "2025, 2025-01-01"})
    void shouldFileFhirResultUnderItsStatedDay_whenTheTimeIsPartial(String collected, String day) throws Exception {
        service.ingestFhirBundle(a1cBundle("PGN-TIME-2", "final", "9.1", collected, "2025-03-05T08:00:00-05:00"),
                false, 601, "999998", false, "999998");

        assertThat(storedMeasurements).singleElement().satisfies(m ->
                assertThat(m.getDateObserved()).isEqualTo(new SimpleDateFormat("yyyy-MM-dd").parse(day)));
        assertThat(extension("datetime")).isEqualTo(collected);
    }

    @ParameterizedTest
    @CsvSource({"9.1,true", "6.1,false"})
    void shouldRecogniseOnlyAnExactRepeat_whenAnUndatedReportIsImportedMonthsLater(String value, boolean repeat) {
        String original = a1cBundle("PGN-UNDATED", "final", "9.1", "", "")
                .replace("\"effectiveDateTime\": \"\",", "").replace("\"issued\": \"\",", "");
        var first = service.ingestFhirBundle(original, false, 601, "999998", false, "999998").getFirst();
        // With no reported date, the stored date is the day of import. The clock is fixed in December.
        storedInfos.getFirst().setObrDate("2026-01-01 12:00:00");

        var later = service.ingestFhirBundle(original.replace("9.1", value),
                false, 601, "999998", false, "999998").getFirst();

        if (repeat) {
            assertThat(later.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
            assertThat(later.labNumber()).isEqualTo(first.labNumber());
            assertThat(storedMessages).hasSize(1);
            assertThat(storedProviderRoutings).hasSize(1);
        } else {
            assertThat(later.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
            assertThat(later.priorVersionLabNumbers()).isEmpty();
            assertThat(storedMessages).hasSize(2);
        }
    }

    @Test
    void shouldNotFileResult_whenNoDateOfTheReportCanBeRead() {
        String er7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|||ORU^R01|FAKE-NODATE|P|2.5.1",
                "PID|1||9999999992^^^ON^JHN||FAKE-NODATE^PATIENT||19800202|M",
                "ORC|RE||FILL-NODATE|PGN-NODATE",
                "OBR|1||FILL-NODATE|TR10101-1^Chemistry^LN|||99999999||||||||||||||||||F",
                "OBX|1|NM|4548-4^Hemoglobin A1c^LN|1|9.1|%|4.0-6.0|H|||F");

        OlisIngestionResult result = service.ingestNormalizedReport(
                new OlisHl7v251ResponseParser().parseSingleReport(er7), 601, "999998", "999998");

        // The report is stored for the doctor to read; the undated value is not placed on a graph.
        assertThat(result.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(result.measurementsFiled()).isZero();
        assertThat(storedMeasurements).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"F,1", "C,1", "P,1", "X,0", "W,0", "N,0", "Z,0"})
    void shouldFileOnlyReadingsTheLaboratoryStandsBehind_byResultStatus(String status, int filed) {
        String er7 = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20250305080000||ORU^R01|FAKE-STATUS|P|2.5.1",
                "PID|1||9999999992^^^ON^JHN||FAKE-STATUS^PATIENT||19800202|M",
                "ORC|RE||FILL-STATUS|PGN-STATUS",
                "OBR|1||FILL-STATUS|TR10101-1^Chemistry^LN|||20250304102000||||||||||||||||||F",
                "OBX|1|NM|4548-4^Hemoglobin A1c^LN|1|9.1|%|4.0-6.0|H|||" + status);

        OlisIngestionResult result = service.ingestNormalizedReport(
                new OlisHl7v251ResponseParser().parseSingleReport(er7), 601, "999998", "999998");

        // Every result stays in the stored report, whatever its status.
        assertThat(result.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(result.measurementsFiled()).isEqualTo(filed);
        assertThat(storedMeasurements).hasSize(filed);
    }

    @ParameterizedTest
    @CsvSource({
            "3.6-6.0, 3.6, 6.0, ''", "3.6 - 6.0, 3.6, 6.0, ''", "<6.1, '', 6.1, ''", "> 60, 60, '', ''",
            "FAKE-Negative, '', '', FAKE-Negative", "'', '', '', ''"})
    void shouldStoreTheReferenceLimitsLikeOtherLabs_forTheMeasurementGraph(
            String printed, String minimum, String maximum, String text) {
        service.ingestNormalizedReport(new OlisHl7v251ResponseParser().parseSingleReport(
                namedReport("", "").rawHl7Message().replace("|3.6-6.0|", "|" + printed + "|")), 501, null, "SYSTEM");

        assertThat(storedMeasurements).hasSize(1);
        assertThat(extension("minimum")).isEqualTo(minimum);
        assertThat(extension("maximum")).isEqualTo(maximum);
        assertThat(extension("range")).isEqualTo(text);
    }

    @Test
    void shouldDeliverTheStoredReportToASecondDoctor_whenItIsFetchedAgain() {
        OlisNormalizedReport report = namedReport("", "");
        int lab = service.ingestNormalizedReport(report, 501, "999998", "999998").labNumber();
        storedProviderRoutings.getFirst().setStatus("A");

        OlisIngestionResult second = service.ingestNormalizedReport(report, 501, "999997", "999997");

        assertThat(second.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(second.labNumber()).isEqualTo(lab);
        assertThat(second.matchedDemographicNo()).isEqualTo(501);
        assertThat(second.routedProviderNos()).containsExactly("999997");
        assertThat(inbox(lab)).containsExactlyInAnyOrder("999998:A", "999997:N");

        // Neither the doctor who signed it off nor the one who has it unread gets it a second time.
        assertThat(service.ingestNormalizedReport(report, 501, "999998", "999998").routedProviderNos()).isEmpty();
        assertThat(service.ingestNormalizedReport(report, 501, "999997", "999997").routedProviderNos()).isEmpty();
        assertThat(inbox(lab)).containsExactlyInAnyOrder("999998:A", "999997:N");
        assertThat(storedMessages).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"N, 999997:N", "F, 0:F 999997:N", "A, 0:A 999997:N"})
    void shouldTakeTheReportOutOfTheUnclaimedList_whenADoctorFetchesIt(String unclaimed, String after) {
        OlisNormalizedReport report = namedReport("", "");
        int lab = service.ingestNormalizedReport(report, 501, null, "SYSTEM").labNumber();
        assertThat(inbox(lab)).containsExactly("0:N");
        storedProviderRoutings.getFirst().setStatus(unclaimed);

        service.ingestNormalizedReport(report, 501, "999997", "999997");

        assertThat(inbox(lab)).containsExactlyInAnyOrder(after.split(" "));
    }

    @Test
    void shouldDeliverTheNewestStoredCopyOnce_whenAnOlderOneIsFetchedAgain() {
        OlisNormalizedReport first = namedReport("", "");
        int older = service.ingestNormalizedReport(first, 501, "999998", "999998").labNumber();
        OlisNormalizedReport amended = new OlisHl7v251ResponseParser().parseSingleReport(
                first.rawHl7Message().replace("|5.2|", "|11.8|").replace("|||F", "|||C"));
        int newer = service.ingestNormalizedReport(amended, 501, "999998", "999998").labNumber();
        assertThat(newer).isNotEqualTo(older);
        service.ingestNormalizedReport(amended, 501, "999997", "999997");
        assertThat(inbox(newer)).containsExactlyInAnyOrder("999998:N", "999997:N");

        // The colleague already has the amended copy, so the superseded one does not come back as unread.
        service.ingestNormalizedReport(first, 501, "999997", "999997");
        assertThat(inbox(older)).containsExactly("999998:N");

        // A third doctor who fetched only the superseded copy must learn about the amended one.
        service.ingestNormalizedReport(first, 501, "999996", "999996");
        assertThat(inbox(newer)).contains("999996:N");
    }

    @Test
    void shouldDeliverTheCorrectedCopy_whenTheSupersededOneWasStoredAfterIt() {
        OlisNormalizedReport superseded = namedReport("", "");
        OlisNormalizedReport corrected = new OlisHl7v251ResponseParser().parseSingleReport(superseded.rawHl7Message()
                .replace("|20261220100000|", "|20261220140000|").replace("|5.2|", "|11.8|").replace("|||F", "|||C"));
        int current = service.ingestNormalizedReport(corrected, 501, "999998", "999998").labNumber();
        // A colleague imports the first release from a search page that was still open.
        int late = service.ingestNormalizedReport(superseded, 501, "999997", "999997").labNumber();
        assertThat(late).isGreaterThan(current);
        // No second search is needed for this doctor to learn about the correction.
        assertThat(inbox(current)).containsExactlyInAnyOrder("999998:N", "999997:N");
        assertThat(inbox(late)).containsExactly("999997:N");
        var locks = inOrder(providerLabRoutingDao);
        locks.verify(providerLabRoutingDao).lockRoutingReport(current);
        locks.verify(providerLabRoutingDao).lockRoutingReport(late);

        assertThat(service.ingestNormalizedReport(corrected, 501, "999997", "999997").routedProviderNos()).isEmpty();
        service.ingestNormalizedReport(corrected, 501, "999996", "999996");

        assertThat(inbox(current)).contains("999997:N", "999996:N");
        // Nobody who asked for the corrected copy gets the superseded one as unread.
        assertThat(inbox(late)).doesNotContain("999996:N");

        // Fetching the old release again also delivers its correction, even with a lower lab number.
        service.ingestNormalizedReport(superseded, 501, "999995", "999995");
        assertThat(inbox(current)).contains("999995:N");
        // A doctor who already has the correction must not receive an obsolete unread result.
        service.ingestNormalizedReport(superseded, 501, "999996", "999996");
        assertThat(inbox(late)).doesNotContain("999996:N");
    }

    @Test
    void shouldKeepTheSignedOffCorrection_whenAnEarlierAmendmentIsFirstImported() {
        var original = namedReport("", "");
        var parser = new OlisHl7v251ResponseParser();
        var corrected = parser.parseSingleReport(original.rawHl7Message()
                .replace("|20261220100000|", "|20261220140000|").replace("|5.2|", "|11.8|").replace("|||F", "|||C"));
        var amendment = parser.parseSingleReport(original.rawHl7Message().replace("|||F", "|||C"));
        int current = service.ingestNormalizedReport(corrected, 501, "999998", "999998").labNumber();
        storedProviderRoutings.getFirst().setStatus("A");

        var late = service.ingestNormalizedReport(amendment, 501, "999997", "999997");

        assertThat(late.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(late.reopenedForAmendmentOrCancellation()).isFalse();
        assertThat(inbox(current)).containsExactlyInAnyOrder("999998:A", "999997:N");
        assertThat(inbox(late.labNumber())).containsExactly("999997:N");
    }

    @Test
    void shouldRouteToTheAttendingAndAdmittingPractitioners_whenTheReportIsFirstStored() {
        when(labRoutingLookupDao.findProvidersByLicence(eq("60001"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999995"));
        when(labRoutingLookupDao.findProvidersByLicence(eq("60002"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999994"));

        int lab = service.ingestNormalizedReport(namedReport("60001^FAKE-ATTENDING^DOC^^^^^^^^^^MDL^^^^^^^^^ON&Ontario&HL70347",
                "60002^FAKE-ADMITTING^DOC"), 501, null, "SYSTEM").labNumber();

        assertThat(inbox(lab)).containsExactlyInAnyOrder("999995:N", "999994:N");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "60003^FAKE-ATTENDING^DOC",
            "60004^FAKE-ATTENDING^NURSE^^^^^^^^^^NPL^^^^^^^^^ON&Ontario&HL70347",
            "60004^FAKE-ATTENDING^MIDWIFE^^^^^^^^^^ML^^^^^^^^^ON&Ontario&HL70347",
            "60004^FAKE-ATTENDING^DOC^^^^^^^^^^MDL^^^^^^^^^MB&Manitoba&HL70347"})
    void shouldNotRouteToAnUnrelatedProvider_whenAnAttendingPractitionersNumberOnlyLooksAlike(String attending) {
        // A billing number, and an Ontario physician's licence number, that equal this practitioner's own licence number.
        when(labRoutingLookupDao.findProviders(eq("ohip_no"), eq("60003"), eq(true), any(), eq(false)))
                .thenReturn(List.of("999993"));
        when(labRoutingLookupDao.findProvidersByLicence(eq("60004"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999993"));

        int lab = service.ingestNormalizedReport(namedReport(attending, ""), 501, null, "SYSTEM").labNumber();

        assertThat(inbox(lab)).containsExactly("0:N");
    }

    @ParameterizedTest
    @CsvSource({
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-physician, 999995:N",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-nurse, 999994:N",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-dental-surgeon, 0:N",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-mb-license-physician, 0:N",
            "http://ehealthontario.ca/fhir/NamingSystem/lab/us-ny-provider-physician-id, 0:N",
            "https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-provider-upi, 0:N"})
    void shouldRouteFhirAttendingAndAdmittingOnlyWithinTheirCollege_byLicenceNamingSystem(String system, String inbox) {
        when(labRoutingLookupDao.findProvidersByLicence(eq("60001"), argThat(types -> types.contains("CPSO"))))
                .thenReturn(List.of("999995"));
        when(labRoutingLookupDao.findProvidersByLicence(eq("60001"), argThat(types -> types.contains("CNORNP"))))
                .thenReturn(List.of("999994"));

        for (String role : List.of("ATND", "ADM")) {
            int lab = service.ingestFhirBundle(encounterBundle("PGN-" + role, role, system, "60001"),
                    false, 501, null, false, "SYSTEM").getFirst().labNumber();

            assertThat(inbox(lab)).as(role).containsExactly(inbox);
        }
    }

    @Test
    void shouldLogTheRejectedCopy_whenTheReportIsAlreadyStored() {
        OlisNormalizedReport report = namedReport("", "");
        int lab = service.ingestNormalizedReport(report, 501, "999998", "999998").labNumber();
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            service.ingestNormalizedReport(report, 501, "999997", "999997");

            var details = ArgumentCaptor.forClass(String.class);
            log.verify(() -> LogAction.addLog(eq("999997"), eq("reject duplicate"), eq("lab"), eq(String.valueOf(lab)),
                    isNull(), eq("501"), details.capture()));
            assertThat(details.getValue())
                    .contains("PGN-NAMED-1", "TR10101-1", "2026-12-20 09:00:00", "2026-12-20 10:00:00", "999997", "HL7_SOAP")
                    .doesNotContain("FAKE-NAMED", "9999999996", "5.2");
        }
    }

    @Test
    void shouldLogTheRejectedCopyOnce_whenEveryPollReturnsIt() {
        List<String> logged = new ArrayList<>();
        when(auditLog.findByActionAndData(eq("reject duplicate"), anyString())).thenAnswer(inv ->
                logged.contains(inv.<String>getArgument(1)) ? List.of(new OscarLog()) : List.of());
        OlisNormalizedReport report = namedReport("", "");
        service.ingestNormalizedReport(report, null, "999998", "SYSTEM");
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            log.when(() -> LogAction.addLog(anyString(), anyString(), anyString(), anyString(), any(), any(), anyString()))
                    .thenAnswer(inv -> logged.add(inv.getArgument(6)));
            for (String doctor : List.of("999998", "999998", "999997", "999997", "999998")) {
                service.ingestNormalizedReport(report, null, doctor, "SYSTEM");
            }
        }
        assertThat(logged).hasSize(2);
        assertThat(logged.getFirst()).contains("requesting provider=999998");
        assertThat(logged.getLast()).contains("requesting provider=999997");
    }

    @Test
    void shouldRecogniseItsOwnCopies_whenAReportHasNeitherChartNorHealthNumber() {
        OlisNormalizedReport newborn = newborn("", "");
        int lab = service.ingestNormalizedReport(newborn, null, "999998", "SYSTEM").labNumber();

        OlisIngestionResult again = service.ingestNormalizedReport(newborn, null, "999997", "SYSTEM");
        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(inbox(lab)).containsExactlyInAnyOrder("999998:N", "999997:N");

        // The first doctor signs it off; the correction is then fetched for the other one.
        storedProviderRoutings.getFirst().setStatus("A");
        OlisIngestionResult corrected = service.ingestNormalizedReport(
                newborn("5.2|mmol/L|3.6-6.0|N|||F", "11.8|mmol/L|3.6-6.0|H|||C"), null, "999997", "SYSTEM");
        assertThat(corrected.priorVersionLabNumbers()).containsExactly(lab);
        assertThat(corrected.reopenedForAmendmentOrCancellation()).isTrue();
        assertThat(inbox(corrected.labNumber())).containsExactlyInAnyOrder("999998:N", "999997:N");
    }

    @ParameterizedTest
    @CsvSource({
            "FAKE-BABY, fake baby, true", "FAKE-MRN-1, '', true", "^^2.16.840.1.113883.3.59.1:4004^ISO, '', true",
            "PID|1||, PID|1||9999999996^^^ON^JHN~, true",
            "FAKE-BABY, FAKE-OTHER, false", "20261218|F, 20261217|F, false", "20261218|F, 20261218|M, false",
            "FAKE-MRN-1, FAKE-MRN-2, false", ":4004^ISO, :5407^ISO, false"})
    void shouldCountAsTheSameReport_onlyWhenNumberAndPatientAgree(String what, String with, boolean same) {
        int lab = service.ingestNormalizedReport(newborn("", ""), null, "999998", "SYSTEM").labNumber();

        OlisIngestionResult later = service.ingestNormalizedReport(newborn(what, with), null, "999998", "SYSTEM");

        assertThat(later.priorVersionLabNumbers()).isEqualTo(same ? List.of(lab) : List.of());
    }

    @Test
    void shouldKnowWhoseOrderNumberItIs_whenTheReportCameWithOthers() {
        String message = newborn("", "").rawHl7Message();
        String order = message.substring(message.indexOf("ORC|"));
        // More than one report in an answer: each is stored as CARLOS writes it, not as it came.
        for (OlisNormalizedReport report : new OlisHl7v251ResponseParser().parse(message + "\r"
                + order.replace("FAKE-PGN-7", "FAKE-PGN-8").replace("FAKE-FILL-7", "FAKE-FILL-8")).reports()) {
            service.ingestNormalizedReport(report, null, "999998", "SYSTEM");
        }

        OlisIngestionResult other = service.ingestNormalizedReport(newborn(":4004^ISO", ":5407^ISO"), null, "999998", "SYSTEM");

        assertThat(storedMessages).hasSize(3);
        assertThat(other.priorVersionLabNumbers()).isEmpty();
    }

    /** A report without a health number, with one part of its message replaced. */
    private static OlisNormalizedReport newborn(String what, String with) {
        return new OlisHl7v251ResponseParser().parseSingleReport(String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220100000||ORU^R01|FAKE-NEWBORN-1|P|2.5.1",
                "PID|1||FAKE-MRN-1^^^&2.16.840.1.113883.3.59.1:4004&ISO^MR||FAKE-BABY^GIRL||20261218|F|||",
                "ORC|RE||FAKE-FILL-7|FAKE-PGN-7^^2.16.840.1.113883.3.59.1:4004^ISO",
                "OBR|1||FAKE-FILL-7|TR10101-1^Chemistry^LN|||20261220090000||||||||||||||||||F",
                "OBX|1|NM|2345-7^Glucose^LN|1|5.2|mmol/L|3.6-6.0|N|||F").replace(what, with));
    }

    /** A report that names the given attending and admitting practitioners (PV1-7 and PV1-17). */
    private static OlisNormalizedReport namedReport(String attending, String admitting) {
        return new OlisHl7v251ResponseParser().parseSingleReport(String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220100000||ORU^R01|FAKE-NAMED-1|P|2.5.1",
                "PID|1||9999999996^^^ON^JHN||FAKE-NAMED^PATIENT||19800202|M",
                "PV1|1|O|||||" + attending + "||||||||||" + admitting,
                "ORC|RE||FILL-NAMED-1|PGN-NAMED-1",
                "OBR|1||FILL-NAMED-1|TR10101-1^Chemistry^LN|||20261220090000||||||||||||||||||F",
                "OBX|1|NM|2345-7^Glucose^LN|1|5.2|mmol/L|3.6-6.0|N|||F"));
    }

    /** A report whose encounter names one practitioner; the naming system says whose number the identifier is. */
    private static String encounterBundle(String report, String role, String system, String number) {
        return """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"fullUrl": "urn:uuid:prac-1", "resource": {
                    "resourceType": "Practitioner", "id": "prac-1",
                    "identifier": [{"system": "%3$s", "value": "%4$s"}],
                    "name": [{"family": "FAKE-ENCOUNTER", "given": ["FAKE-DOC"]}]}},
                  {"fullUrl": "urn:uuid:enc-1", "resource": {
                    "resourceType": "Encounter", "id": "enc-1", "status": "finished",
                    "participant": [{"type": [{"coding": [{"code": "%2$s"}]}],
                                     "individual": {"reference": "urn:uuid:prac-1"}}]}},
                  {"fullUrl": "urn:uuid:obs-1", "resource": {
                    "resourceType": "Observation", "id": "obs-1", "status": "final",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "2345-7", "display": "Glucose"}]},
                    "effectiveDateTime": "2026-12-20T09:00:00-05:00", "valueQuantity": {"value": 5.2, "unit": "mmol/L"}}},
                  {"fullUrl": "urn:uuid:dr-1", "resource": {
                    "resourceType": "DiagnosticReport", "id": "dr-1", "status": "final",
                    "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "%1$s"}],
                    "encounter": {"reference": "urn:uuid:enc-1"},
                    "result": [{"reference": "urn:uuid:obs-1"}]}}
                ]}
                """.formatted(report, role, system, number);
    }

    /** The first of two reports in one HL7 answer. CARLOS cannot store the answer as it came and writes a copy. */
    private static OlisNormalizedReport firstOfTwoReports(String answeredAt, String first) {
        OlisNormalizedReport report = firstOfAnswer(answeredAt, "FAKE-1", first, 2);
        assertThat(report.rawHl7Message()).isEmpty();
        return report;
    }

    /** The first report of an HL7 answer that holds one or two. */
    private static OlisNormalizedReport firstOfAnswer(String answeredAt, String controlId, String first, int reports) {
        String second = String.join("\r", "",
                "ORC|RE||FAKE-FILL-2|FAKE-PGN-2",
                "OBR|1||FAKE-FILL-2|TR10101-1^FAKE Panel^HL79901|||20261219090000||||||||||||||||||F",
                "OBX|1|NM|718-7^FAKE Hemoglobin^HL79902||142|g/L|120-160||||F");
        return new OlisHl7v251ResponseParser().parse(String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|" + answeredAt + "||ERP^R09|" + controlId + "|P|2.3.1",
                "PID|1||9999999991^^^^JHN^^^^^^HN||FAKE-PATIENT^FAKE-A||19850101|F",
                first) + (reports == 2 ? second : "")).reports().getFirst();
    }

    /** Puts what an earlier build stored of the first lab in its place. */
    private void storeInstead(String earlierCopy) {
        storedMessages.getFirst().setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                earlierCopy.replace('\n', '\r').getBytes(StandardCharsets.UTF_8)));
    }

    private List<String> inbox(int lab) {
        return storedProviderRoutings.stream().filter(row -> row.getLabNo() == lab)
                .map(row -> row.getProviderNo() + ":" + row.getStatus()).toList();
    }

    /** One A1c as an OLIS patient query returns it: collection, release and report times are separate. */
    private static String a1cBundle(String report, String status, String value, String collected, String issued) {
        return """
                {"resourceType": "Bundle", "type": "searchset", "entry": [
                  {"fullUrl": "urn:uuid:obs-1", "resource": {
                    "resourceType": "Observation", "id": "obs-1", "status": "%2$s",
                    "code": {"coding": [{"system": "http://loinc.org", "code": "4548-4", "display": "Hemoglobin A1c"}]},
                    "effectiveDateTime": "%4$s", "issued": "%5$s",
                    "valueQuantity": {"value": %3$s, "unit": "%%"}}},
                  {"fullUrl": "urn:uuid:dr-1", "resource": {
                    "resourceType": "DiagnosticReport", "id": "dr-1", "status": "%2$s", "issued": "%5$s",
                    "identifier": [{"type": {"coding": [{"code": "PGN"}]}, "value": "%1$s"}],
                    "result": [{"reference": "urn:uuid:obs-1"}]}}
                ]}
                """.formatted(report, status, value, collected, issued);
    }

    private String extension(String key) {
        return storedMeasurementsExts.stream().filter(ext -> key.equals(ext.getKeyVal()))
                .map(MeasurementsExt::getVal).collect(Collectors.joining(","));
    }

    private static void setField(Object target, String fieldName, Object value) {
        try {
            Field f = target.getClass().getDeclaredField(fieldName);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BC", "ON"})
    void shouldNotFollowANewMerge_whenImportingTheNextReportOfASearch(String issuer) {
        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin("9999999996");
        chart.setHcType("ON");
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        var first = namedReport("", "");
        var second = new OlisHl7v251ResponseParser().parseSingleReport(
                first.rawHl7Message().replace("NAMED-1", "NAMED-2"));
        service.importIntoChart(first, 420, 420, "999997");

        var destination = new Demographic();
        destination.setDemographicNo(421);
        destination.setHin(chart.getHin());
        destination.setHcType(issuer);
        when(demographicDao.getDemographicById(421)).thenReturn(destination);
        var link = new DemographicMerged();
        link.setDemographicNo(420);
        link.setMergedTo(421);
        when(merges.findCurrentByDemographicNo(420)).thenReturn(List.of(link));
        when(merges.findCurrentByMergedTo(421)).thenReturn(List.of(link));

        assertThatThrownBy(() -> service.importIntoChart(second, 420, 420, "999997"))
                .isInstanceOf(OlisInboxIngestionService.ChartChangedException.class);
        assertThat(storedMessages).hasSize(1);
        assertThat(storedPatientRoutings).extracting(PatientLabRouting::getDemographicNo).containsExactly(420);
        assertThat(storedProviderRoutings).hasSize(1);
    }

    @Test
    void shouldRecheckTheCard_whenTheApprovedDestinationHasNotChanged() {
        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin("9999999996");
        chart.setHcType("BC");
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        var report = namedReport("", "");

        assertThatThrownBy(() -> service.importIntoChart(report, 420, 420, "999997"))
                .isInstanceOf(OlisInboxIngestionService.ChartChangedException.class);
        assertThat(storedMessages).isEmpty();
        assertThat(storedPatientRoutings).isEmpty();
        assertThat(storedProviderRoutings).isEmpty();
    }

    @Test
    void shouldNotLookUpUnrelatedOrders_whenLegacyRowsHaveBlankAccessionAndFiller() {
        var unknown = new OlisHl7v251ResponseParser().parseSingleReport(
                namedReport("", "").rawHl7Message().replace("^^^ON^JHN", "^^^^JHN"));
        var byAccession = new Hl7TextInfo();
        byAccession.setLabNumber(100);
        byAccession.setAccessionNumber("ACC");
        byAccession.setFillerOrderNum(null);
        var byFiller = new Hl7TextInfo();
        byFiller.setLabNumber(101);
        byFiller.setAccessionNumber(" ");
        byFiller.setFillerOrderNum("FILL");
        var index = mock(Hl7TextInfoDao.class);

        OlisOrderEvidence.checkIssuers(index, unknown, "ACC", "FILL", List.of(byAccession, byFiller),
                Map.of(100, unknown, 101, unknown), rows -> { throw new AssertionError("Unexpected indirect lookup"); });

        verifyNoInteractions(index);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OT", ""})
    void shouldKeepReportsFromDifferentCardIssuersSeparate_whenTheSameChartOmitsTheIssuer(String cardType) {
        var ontario = namedReport("", "");
        var bc = new OlisHl7v251ResponseParser().parseSingleReport(
                ontario.rawHl7Message().replace("^^^ON^JHN", "^^^BC^JHN"));
        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin(ontario.patient().hin());
        chart.setHcType(cardType);
        when(demographicDao.getDemographicById(420)).thenReturn(chart);

        var first = service.importIntoChart(ontario, 420, 420, "999997");
        var second = service.importIntoChart(bc, 420, 420, "999997");

        assertThat(second.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(second.labNumber()).isNotEqualTo(first.labNumber());
        assertThat(second.priorVersionLabNumbers()).isEmpty();

        var repeated = service.importIntoChart(bc, 420, 420, "999997");
        assertThat(repeated.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(repeated.labNumber()).isEqualTo(second.labNumber());
        assertThat(repeated.priorVersionLabNumbers()).containsExactly(second.labNumber());
        assertThat(storedMessages).hasSize(2);
        assertThat(storedPatientRoutings).extracting(PatientLabRouting::getDemographicNo).containsExactly(420, 420);

        // A third copy with no issuer cannot safely stand for either province or join their chains.
        var unspecified = new OlisHl7v251ResponseParser().parseSingleReport(
                ontario.rawHl7Message().replace("^^^ON^JHN", "^^^^JHN"));
        var third = service.importIntoChart(unspecified, 420, 420, "999997");
        assertThat(third.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(third.priorVersionLabNumbers()).isEmpty();
        assertThat(service.importIntoChart(bc, 420, 420, "999997").priorVersionLabNumbers())
                .containsExactly(second.labNumber());
    }

    @Test
    void shouldKeepNewfoundlandCorrectionsTogether_whenAStoredCardUsesTheOlderCode() {
        var parser = new OlisHl7v251ResponseParser();
        String original = namedReport("", "").rawHl7Message()
                .replace("9999999996^^^ON^JHN", "999999994112^^^NF^JHN");
        int first = service.ingestNormalizedReport(parser.parseSingleReport(original), 420, "999997", "999997")
                .labNumber();
        var correction = parser.parseSingleReport(original.replace("^^^NF^JHN", "^^^NL^JHN")
                .replace("|5.2|", "|6.1|"));
        var next = service.ingestNormalizedReport(correction, 420, "999997", "999997");

        assertThat(next.priorVersionLabNumbers()).containsExactly(first);
        assertThat(next.labNumber()).isNotEqualTo(first);
    }

    @Test
    void shouldLinkOnlyTheOntarioCopy_whenUnmatchedReportsDisagreeOnTheIssuer() {
        var ontario = namedReport("", "");
        var parser = new OlisHl7v251ResponseParser();
        var bc = parser.parseSingleReport(ontario.rawHl7Message().replace("^^^ON^JHN", "^^^BC^JHN"));
        var unknown = parser.parseSingleReport(ontario.rawHl7Message()
                .replace("^^^ON^JHN", "^^^^JHN").replace("|5.2|", "|3.9|"));

        // All three arrived before a chart existed. Neither province can claim the third reading.
        var first = service.ingestNormalizedReport(ontario, null, "999998", "SYSTEM");
        var second = service.ingestNormalizedReport(bc, null, "999998", "SYSTEM");
        var third = service.ingestNormalizedReport(unknown, null, "999998", "SYSTEM");
        assertThat(storedMessages).hasSize(3);
        assertThat(second.priorVersionLabNumbers()).isEmpty();
        assertThat(third.priorVersionLabNumbers()).isEmpty();
        assertThat(storedPatientRoutings).extracting(PatientLabRouting::getDemographicNo)
                .containsOnly(PatientLabRoutingDao.UNMATCHED);

        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin(ontario.patient().hin());
        chart.setHcType("ON");
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        var imported = service.importIntoChart(ontario, 420, 420, "999997");

        assertThat(imported.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(imported.labNumber()).isEqualTo(first.labNumber());
        assertThat(storedPatientRoutings).filteredOn(route -> route.getDemographicNo() > 0)
                .extracting(PatientLabRouting::getLabNo).containsExactly(first.labNumber());
        assertThat(imported.priorVersionLabNumbers()).containsExactly(first.labNumber());
    }

    @ParameterizedTest
    @CsvSource({"BC, ON, false", "ON, ON, true"})
    void shouldCheckStoredIssuerBeforeLinking_whenAnImportOmitsIt(String storedIssuer, String cardType, boolean same) {
        String original = namedReport("", "").rawHl7Message();
        var parser = new OlisHl7v251ResponseParser();
        var stored = parser.parseSingleReport(original.replace("^^^ON^JHN", "^^^" + storedIssuer + "^JHN"));
        int oldLab = service.ingestNormalizedReport(stored, null, "999998", "SYSTEM").labNumber();

        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin("9999999996");
        chart.setHcType(cardType);
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        var imported = parser.parseSingleReport(original.replace("9999999996^^^ON^JHN", "9999-999-996^^^^JHN"));
        var result = service.ingestNormalizedReport(imported, 420, "999997", "999997");

        assertThat(result.priorVersionLabNumbers()).isEqualTo(same ? List.of(oldLab) : List.of());
        assertThat(storedPatientRoutings).filteredOn(r -> r.getLabNo() == oldLab && r.getDemographicNo() > 0)
                .hasSize(same ? 1 : 0);
    }

    @ParameterizedTest
    @CsvSource({"ON, OT, false", "OT, ON, true", "ON, BC, false", "OT, ON, false"})
    void shouldCheckBothChartsBeforeLinking_whenAMergeAndOneCopyHideTheIssuer(
            String oldIssuer, String currentIssuer, boolean alreadyFiled) {
        String raw = namedReport("", "").rawHl7Message();
        var parser = new OlisHl7v251ResponseParser();
        var bare = parser.parseSingleReport(raw.replace("^^^ON^JHN", "^^^^JHN"));
        var bc = parser.parseSingleReport(raw.replace("^^^ON^JHN", "^^^BC^JHN"));
        var old = new Demographic();
        old.setDemographicNo(420);
        old.setHin("9999999996");
        old.setHcType(oldIssuer);
        when(demographicDao.getDemographicById(420)).thenReturn(old);
        var current = new Demographic();
        current.setDemographicNo(421);
        current.setHin("9999999996");
        current.setHcType(currentIssuer);
        when(demographicDao.getDemographicById(421)).thenReturn(current);
        int first = (alreadyFiled ? service.ingestNormalizedReport(bare, 420, "999997", "999997")
                : service.ingestNormalizedReport(bc, null, "999998", "SYSTEM")).labNumber();
        var link = new DemographicMerged();
        link.setDemographicNo(420);
        link.setMergedTo(421);
        when(merges.findCurrentByDemographicNo(420)).thenReturn(List.of(link));
        when(merges.findCurrentByMergedTo(421)).thenReturn(List.of(link));

        var next = alreadyFiled ? service.ingestNormalizedReport(bc, null, "999998", "SYSTEM")
                : service.ingestNormalizedReport(bare, 420, "999997", "999997");

        assertThat(next.priorVersionLabNumbers()).isEmpty();
        assertThat(next.labNumber()).isNotEqualTo(first);
        assertThat(storedPatientRoutings).filteredOn(route -> route.getLabNo() == first)
                .extracting(PatientLabRouting::getDemographicNo).containsExactly(alreadyFiled ? 420 : 0);
    }

    @Test
    void shouldKeepTheUnmatchedCopySeparate_whenTheFiledReportOmittedItsIssuer() {
        String original = namedReport("", "").rawHl7Message();
        var parser = new OlisHl7v251ResponseParser();
        var chart = new Demographic();
        chart.setDemographicNo(420);
        chart.setHin("9999999996");
        chart.setHcType("ON");
        when(demographicDao.getDemographicById(420)).thenReturn(chart);
        var filed = parser.parseSingleReport(original.replace("^^^ON^JHN", "^^^^JHN"));
        service.ingestNormalizedReport(filed, 420, "999997", "999997");
        var other = parser.parseSingleReport(original.replace("^^^ON^JHN", "^^^BC^JHN"));
        var result = service.ingestNormalizedReport(other, null, "999998", "SYSTEM");

        assertThat(result.priorVersionLabNumbers()).isEmpty();
        assertThat(result.matchedDemographicNo()).isNull();
        assertThat(other.searchResultKey()).isNotEqualTo(namedReport("", "").searchResultKey());
    }

    @ParameterizedTest
    @CsvSource({
            "PGN-NAMED-1, PGN-OTHER-1",
            "19800202, 19930503",
            "19800202|M, 19800202|F",
            "FAKE-NAMED, FAKE-OTHER",
            "9999999996, 999999999611",
            "9999999996^^^ON, 9999999996^^^MB"
    })
    void shouldLeaveConflictingReportUnmatched_whenAnImportIsRepeated(String original, String different) {
        OlisNormalizedReport good = namedReport("", "");
        String other = good.rawHl7Message().replace(original, different).replace("|5.2|", "|3.9|");
        var unrelated = new OlisHl7v251ResponseParser().parseSingleReport(other);
        int oldLab = service.ingestNormalizedReport(unrelated, null, "999998", "SYSTEM").labNumber();
        var first = service.ingestNormalizedReport(good, 420, "999997", "999997");
        assertThat(first.priorVersionLabNumbers()).isEmpty();

        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            var repeated = service.ingestNormalizedReport(good, 420, "999997", "999997");
            assertThat(repeated.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
            assertThat(repeated.priorVersionLabNumbers()).containsExactly(first.labNumber());
        }

        assertThat(storedPatientRoutings).filteredOn(r -> r.getLabNo() == oldLab)
                .extracting(PatientLabRouting::getDemographicNo).containsExactly(0);
    }
}
