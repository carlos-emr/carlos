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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.LabRoutingLookupDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback;
import java.lang.reflect.Field;
import java.text.SimpleDateFormat;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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
class OlisInboxIngestionServiceUnitTest {

    private Hl7TextMessageDao hl7TextMessageDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private LabRoutingLookupDao labRoutingLookupDao;
    private MeasurementMapDao measurementMapDao;
    private OlisInboxIngestionService service;

    private AtomicInteger nextLabId;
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
        measurementMapDao = mock(MeasurementMapDao.class);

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
            storedProviderRoutings.add(row);
            return null;
        }).when(providerLabRoutingDao).persist(any(ProviderLabRoutingModel.class));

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
        when(measurementMapDao.findOntarioFlowsheet(anyString(), any(), anyBoolean())).thenReturn(List.of());
        when(measurementMapDao.findMeasurements(anyString(), anyString(), anyString())).thenReturn(List.of());

        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-20T12:00:00Z"), ZoneOffset.UTC);
        service = new OlisInboxIngestionService(
                new OlisHl7v251ResponseParser(),
                new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(),
                hl7TextMessageDao,
                hl7TextInfoDao,
                providerLabRoutingDao,
                patientLabRoutingDao,
                labRoutingLookupDao,
                measurementMapDao,
                RecordedMeasurementFiling.into(storedMeasurements, storedMeasurementsExts),
                fixedClock);
    }

    @Test
    void shouldPersistOscar19InvariantsAndMeasurementsWithOlisStatus_whenIngestingAbnormalReport() {
        when(labRoutingLookupDao.findHl7Patients(anyString(), anyString(), anyString(), anyString(), anyString(), eq(true)))
                .thenReturn(List.of(new LabRoutingLookupDao.Patient(420, "999998")));
        when(labRoutingLookupDao.findProviders(eq("practitionerno"), eq("55555"), eq(true), any(), eq(false)))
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
    void shouldChainVersionsAndReopenAcknowledgedProviderUnread_whenAmendmentOrCancellationArrives() {
        when(labRoutingLookupDao.findProviders(eq("practitionerno"), eq("55555"), eq(true), any(), eq(false)))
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
                        "extension": [
                          {"url": "http://ehealthontario.ca/fhir/StructureDefinition/ca-on-olis-ext-block", "valueBoolean": true}
                        ]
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
    void shouldResolveCopiedToProviderByOhipNo_whenOrderingProviderMatchedByPractitionerNo() {
        when(labRoutingLookupDao.findProviders(eq("practitionerno"), eq("55555"), eq(true), any(), eq(false)))
                .thenReturn(List.of("999998"));
        when(labRoutingLookupDao.findProviders(eq("practitionerno"), eq("888888"), eq(true), any(), eq(false)))
                .thenReturn(List.of());
        when(labRoutingLookupDao.findProviders(eq("ohip_no"), eq("888888"), eq(true), any(), eq(false)))
                .thenReturn(List.of("999999"));

        String hl7WithCc = String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261220120000||ORU^R01|CC-OHIP-1|P|2.5.1",
                "PID|1||9999999995^^^ON^JHN||FAKE-CC^PATIENT||19850606|M",
                "ORC|RE||FILL-CC-1|PGN-CC-1||||||||55555^FAKE-ORDER^DOC",
                "OBR|1||FILL-CC-1|TR10101-1^CBC^LN|||202612201100|||||||||55555^FAKE-ORDER^DOC||||||||CH|F|||888888^FAKE-CC^DOC",
                "OBX|1|NM|718-7^Hemoglobin^LN|1|135|g/L|120-160|N|||F");

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        OlisIngestionResult res = service.ingestNormalizedReport(
                parser.parseSingleReport(hl7WithCc), 702, null, "SYSTEM");

        assertThat(res.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(res.routedProviderNos()).containsExactlyInAnyOrder("999998", "999999");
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
}
