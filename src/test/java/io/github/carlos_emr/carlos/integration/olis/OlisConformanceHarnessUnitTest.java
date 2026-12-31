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
package io.github.carlos_emr.carlos.integration.olis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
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
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.MeasurementsExt;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OpenInboxes;
import io.github.carlos_emr.carlos.integration.olis.ingest.RecordedMeasurementFiling;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapEnvelopeCodec;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapReply;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Configuration;
import org.apache.logging.log4j.core.config.LoggerConfig;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Offline synthetic Stage 4 conformance harness exercising end-to-end FHIR R4 and HL7 v2.5.1
 * SOAP OLIS workflows using {@code FAKE-*} fixtures under
 * {@code src/test/resources/olis/conformance/}, including explicit PHI/secret zero-leakage log
 * capture verification across {@code INFO}/{@code WARN}/{@code ERROR}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10c — Offline Stage 4 Conformance Harness & Zero-PHI Log Verification")
@ExtendWith(MockInvocationReleaseExtension.class)
class OlisConformanceHarnessUnitTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-20T18:00:00Z"), ZoneOffset.UTC);

    private Hl7TextMessageDao hl7TextMessageDao;
    private Hl7TextInfoDao hl7TextInfoDao;
    private ProviderLabRoutingDao providerLabRoutingDao;
    private PatientLabRoutingDao patientLabRoutingDao;
    private LabRoutingLookupDao labRoutingLookupDao;
    private MeasurementMapDao measurementMapDao;

    private AtomicInteger nextLabId;
    private List<Hl7TextMessage> storedMessages;
    private List<Hl7TextInfo> storedInfos;
    private List<ProviderLabRoutingModel> storedProviderRoutings;
    private List<PatientLabRouting> storedPatientRoutings;
    private List<MeasurementsExt> storedMeasurementsExts;

    private OlisFhirBundleParser fhirBundleParser;
    private OlisFhirToHl7Converter fhirToHl7Converter;
    private OlisHl7v251ResponseParser hl7ResponseParser;
    private OlisInboxIngestionService ingestionService;
    private OlisLabPdfComposer pdfComposer;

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
        storedMeasurementsExts = new ArrayList<>();

        doAnswer(inv -> {
            Hl7TextMessage msg = inv.getArgument(0);
            int id = nextLabId.incrementAndGet();
            setPrivateField(msg, "id", id);
            storedMessages.add(msg);
            when(hl7TextMessageDao.find(id)).thenReturn(msg);
            return null;
        }).when(hl7TextMessageDao).persist(any(Hl7TextMessage.class));

        doAnswer(inv -> {
            storedInfos.add(inv.getArgument(0));
            return null;
        }).when(hl7TextInfoDao).persist(any(Hl7TextInfo.class));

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

        doAnswer(inv -> {
            storedProviderRoutings.add(inv.getArgument(0));
            return null;
        }).when(providerLabRoutingDao).persist(any(ProviderLabRoutingModel.class));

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

        doAnswer(inv -> {
            storedPatientRoutings.add(inv.getArgument(0));
            return null;
        }).when(patientLabRoutingDao).persist(any(PatientLabRouting.class));

        when(patientLabRoutingDao.findByLabNoAndLabType(anyInt(), anyString())).thenAnswer(inv -> {
            int labNo = inv.getArgument(0);
            String type = inv.getArgument(1);
            return storedPatientRoutings.stream()
                    .filter(r -> Integer.valueOf(labNo).equals(r.getLabNo()) && type.equals(r.getLabType()))
                    .toList();
        });

        when(measurementMapDao.getMapsByIdent(anyString())).thenReturn(List.of());

        fhirBundleParser = new OlisFhirBundleParser();
        fhirToHl7Converter = new OlisFhirToHl7Converter();
        hl7ResponseParser = new OlisHl7v251ResponseParser();
        ingestionService = new OlisInboxIngestionService(
                hl7ResponseParser, fhirBundleParser, fhirToHl7Converter,
                hl7TextMessageDao, hl7TextInfoDao, providerLabRoutingDao,
                patientLabRoutingDao, labRoutingLookupDao, new OlisPatientResolver(labRoutingLookupDao, mock(DemographicDao.class),
                        new DemographicMergeResolver(mock(DemographicMergedDao.class))), OpenInboxes.ofEveryone(), measurementMapDao,
                RecordedMeasurementFiling.into(new ArrayList<>(), storedMeasurementsExts), mock(OscarLogDao.class), FIXED_CLOCK,
                mock(PlatformTransactionManager.class));
        pdfComposer = new OlisLabPdfComposer();
    }

    @Test
    void shouldCompleteEndToEndFhirPipeline_fromBundleToDisplayHandlerAttachmentAndPdf() throws Exception {
        String chemJson = readFixture("fhir-chemistry-final.json");
        String microJson = readFixture("fhir-microbiology-tree.json");
        String page1Json = readFixture("fhir-paginated-page1.json");
        String page2Json = readFixture("fhir-paginated-page2.json");
        String cancelJson = readFixture("fhir-version-chain-cancelled.json");

        try (LogCapture capture = LogCapture.attach("io.github.carlos_emr.carlos.integration.olis")) {
            List<OlisIngestionResult> chemResults =
                    ingestionService.ingestFhirBundle(chemJson, false, 2001, "999998", false, "999998");
            assertThat(chemResults).hasSize(1);
            OlisIngestionResult chem = chemResults.getFirst();
            assertThat(chem.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
            assertThat(chem.labAttachmentReference())
                    .isEqualTo(LabAttachmentReference.stored("HL7", chem.labNumber()));

            Hl7TextMessage persisted = storedMessages.getFirst();
            assertThat(persisted.getType()).isEqualTo("OLIS_HL7");
            assertThat(storedProviderRoutings).allMatch(r -> "HL7".equals(r.getLabType()));
            assertThat(storedPatientRoutings).allMatch(r -> "HL7".equals(r.getLabType()));

            String decodedHl7 = new String(
                    Base64.getDecoder().decode(persisted.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
            MessageHandler handler = Factory.getHandler("OLIS_HL7", decodedHl7);
            assertThat(handler).isInstanceOf(OlisHl7DisplayHandler.class);

            byte[] pdfBytes = pdfComposer.composeFromHandler((OlisHl7DisplayHandler) handler, FIXED_CLOCK.instant());
            assertThat(pdfBytes).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
            try (PdfReader reader = new PdfReader(pdfBytes)) {
                assertThat(reader.getNumberOfPages()).isGreaterThanOrEqualTo(1);
            }

            // Microbiology parent-child tree
            List<OlisIngestionResult> microResults =
                    ingestionService.ingestFhirBundle(microJson, false, 2002, "999998", false, "999998");
            assertThat(microResults).hasSize(1);
            assertThat(microResults.getFirst().status()).isEqualTo(OlisIngestionResult.Status.INGESTED);

            // Preliminary -> Amended -> Cancelled version chain
            OlisIngestionResult prelim =
                    ingestionService.ingestFhirBundle(page1Json, false, 2003, "999998", false, "999998").getFirst();
            OlisIngestionResult amended =
                    ingestionService.ingestFhirBundle(page2Json, false, 2003, "999998", false, "999998").getFirst();
            OlisIngestionResult cancelled =
                    ingestionService.ingestFhirBundle(cancelJson, false, 2003, "999998", false, "999998").getFirst();
            assertThat(prelim.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
            assertThat(amended.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
            assertThat(amended.priorVersionLabNumbers()).contains(prelim.labNumber());
            assertThat(cancelled.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
            assertThat(cancelled.priorVersionLabNumbers()).contains(prelim.labNumber(), amended.labNumber());

            // Verify olis_status preserved in measurementsExt
            assertThat(storedMeasurementsExts)
                    .anySatisfy(ext -> assertThat(ext.getKeyVal()).isEqualTo("olis_status"));

            // Zero PHI leakage in INFO/WARN/ERROR logs
            capture.assertNoSensitiveLeakage(List.of(
                    "FAKE-TREMBLAY", "FAKE-ÉLODIE", "9999999901", "9999999902",
                    "FAKE-KEYSTORE-PASS-SECRET", "MSH|^~\\&", "DiagnosticReport"));
        }
    }

    @Test
    void shouldDetectFhirAndHl7ConsentBlocks_andIsolateBlockedData() throws Exception {
        OlisFhirBundleParser.OlisFhirBundleParseResult r320 =
                fhirBundleParser.parseJson(readFixture("fhir-consent-block-320.json"));
        assertThat(r320.consentDetection().blocked320()).isTrue();
        assertThat(r320.consentDetection().blocked920()).isFalse();

        OlisFhirBundleParser.OlisFhirBundleParseResult r920 =
                fhirBundleParser.parseJson(readFixture("fhir-consent-block-920.json"));
        assertThat(r920.consentDetection().blocked920()).isTrue();

        OlisHl7v251ResponseParser.OlisHl7ParseResult hl7Block320 =
                hl7ResponseParser.parse(readFixture("hl7-consent-block-320.hl7"));
        assertThat(hl7Block320.consentWarnings()).anyMatch(w -> "320".equals(w.code()));
        assertThat(hl7Block320.errorCodes()).containsExactly("320");
        assertThat(hl7Block320.reports()).isEmpty();

        OlisNormalizedReport blockedReport =
                hl7ResponseParser.parseSingleReport(readFixture("hl7-earlier-copy-consent-block.hl7"));
        assertThat(blockedReport.consentWarnings()).anyMatch(w -> "320".equals(w.code()));
        assertThat(blockedReport.testRequests().getFirst().observations().getFirst().blocked()).isTrue();

        int beforeExt = storedMeasurementsExts.size();
        ingestionService.ingestNormalizedReport(blockedReport, 2004, "999998", "999998");
        assertThat(storedMeasurementsExts).hasSize(beforeExt);

        OlisHl7v251ResponseParser.OlisHl7ParseResult hl7Block920 =
                hl7ResponseParser.parse(readFixture("hl7-consent-block-920.hl7"));
        assertThat(hl7Block920.consentWarnings()).anyMatch(w -> "920".equals(w.code()));
        assertThat(hl7Block920.errorCodes()).containsExactly("920");
        assertThat(hl7Block920.reports()).isEmpty();
    }

    @Test
    void shouldTraverseDscContinuationAndChainVersions_duringScheduledSoapPoll() throws Exception {
        String page1Hl7 = readFixture("hl7-rsp-k11-dsc.hl7");
        String amendedHl7 = asPollingAnswer(readFixture("hl7-oru-r01-amended.hl7"));
        String cancelledHl7 = asPollingAnswer(readFixture("hl7-oru-r01-cancelled.hl7"));

        OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);

        OlisConfig cfg = new OlisConfig();
        cfg.setEnabled(true);
        cfg.setHl7SoapEnabled(true);
        cfg.setOutageAlertThreshold(2);
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));

        OlisProviderPollState target = new OlisProviderPollState();
        target.setId(1L);
        target.setScopeType(OlisProviderPollState.SCOPE_PROVIDER_Z04);
        target.setProviderNo("999998");
        target.setLicenseType("MDL");
        target.setLicenseNumber("FAKE-LIC-101");
        target.setEnabled(true);
        target.setLastPollTimestamp(FIXED_CLOCK.instant().minusSeconds(86_400));
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        when(stateDao.findEnabledTargets()).thenReturn(List.of(target));
        when(stateDao.findForUpdate(1L)).thenReturn(target);

        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        when(lockDao.tryAcquireLease(anyString(), anyString(), any(), any(), anyString())).thenReturn(true);
        when(lockDao.renewLease(anyString(), anyString(), any(), any(), anyString())).thenReturn(true);

        OlisPollRunDao pollRunDao = mock(OlisPollRunDao.class);
        AtomicInteger runSeq = new AtomicInteger(1);
        when(pollRunDao.saveOrUpdate(any())).thenAnswer(inv -> {
            io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun run = inv.getArgument(0);
            if (run.getId() == null) {
                setPrivateField(run, "id", (long) runSeq.getAndIncrement());
            }
            return run;
        });
        OlisAuditLogService auditLogService = mock(OlisAuditLogService.class);
        SecurityInfoManager sim = mock(SecurityInfoManager.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        when(gateway.executeSystemPollQuery(any(), anyString()))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-TX-1", page1Hl7, null, null, 10L))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-TX-2", amendedHl7, null, null, 10L))
                .thenReturn(new OlisSoapResponse(true, 200, "FAKE-TX-3", cancelledHl7, null, null, 10L));

        OlisPollingOrchestrator orchestrator = new OlisPollingOrchestrator(
                availability, configDao, stateDao, lockDao, pollRunDao,
                gateway, auditLogService, sim, txMgr, FIXED_CLOCK);
        orchestrator.setIngestionCallback(ingestionService);

        try (LogCapture capture = LogCapture.attach("io.github.carlos_emr.carlos.integration.olis")) {
            orchestrator.runScheduledPoll();
            orchestrator.runScheduledPoll();

            assertThat(storedMessages).hasSize(3);
            assertThat(storedMessages).allMatch(m -> "OLIS_HL7".equals(m.getType()));
            verify(lockDao, org.mockito.Mockito.times(2))
                    .tryAcquireLease(anyString(), anyString(), any(), any(), anyString());

            when(gateway.executeSystemPollQuery(any(), anyString()))
                    .thenThrow(new OlisTransportException("SOAP_HTTP_ERROR", "HTTP_503", "Upstream unavailable"));
            orchestrator.runScheduledPoll();
            orchestrator.runScheduledPoll();
            verify(auditLogService).recordAlertOnce(
                    eq(io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent.AlertType.POLL_OUTAGE),
                    eq(io.github.carlos_emr.carlos.integration.olis.model.OlisAlertEvent.Severity.CRITICAL),
                    anyString(), anyString());

            capture.assertNoSensitiveLeakage(List.of(
                    "FAKE-BEAULIEU", "FAKE-MARC", "9999999903", "MSH|^~\\&"));
        }
    }

    @Test
    void shouldRejectXxeSoapPayload_andMapSoapFaultWithoutLeakingXml() throws Exception {
        byte[] xxeBytes = readFixture("negative-xxe-soap.xml").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.parseSoap11Response(xxeBytes, 4_194_304))
                .isInstanceOf(OlisTransportException.class)
                .hasMessageContaining("parsed safely");

        byte[] faultBytes = readFixture("negative-soap-fault.xml").getBytes(StandardCharsets.UTF_8);
        OlisSoapReply fault = OlisSoapEnvelopeCodec.parseSoap11Response(faultBytes, 4_194_304);
        assertThat(fault.faultCode()).isEqualTo("Server");
        assertThat(fault.toString()).doesNotContain("FAKE-HIAL-FAULT");
    }

    @Test
    void shouldNameLaboratoriesAndShowConsentMark_fromPublishedZbrPositions() throws Exception {
        String published = readFixture("hl7-published-request-mark.hl7");

        OlisNormalizedReport report = hl7ResponseParser.parseSingleReport(published);

        assertThat(report.collectingLab().displayLabel()).isEqualTo("FAKE Collection Centre");
        assertThat(report.reportingLab().displayLabel()).isEqualTo("FAKE Reporting Lab");
        assertThat(report.performingLab().displayLabel()).isEqualTo("FAKE Performing Lab");
        assertThat(report.destinationLab().displayLabel()).isEqualTo("FAKE Destination Lab");
        assertThat(report.performingLab().identifier()).isEqualTo("2.16.840.1.113883.3.59.1:9004");
        assertThat(report.overrideApplied()).isFalse();
        assertThat(report.containsBlockedData()).isFalse();
        // Only a copy written by CARLOS can say that an override was applied.
        assertThat(hl7ResponseParser.parseSingleReport(published + "ZCO|1|Y|Y\n").overrideApplied()).isFalse();

        // OLIS released the marked request, so it is stored as received and stays readable.
        ingestionService.ingestNormalizedReport(report, 2101, "999998", "999998");
        String stored = decode(storedMessages.getLast());
        assertThat(stored).contains("|88|ug/L|");
        OlisHl7DisplayHandler page = (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", stored);
        assertThat(page.getOBXResult(0, 0)).isEqualTo("135");
        assertThat(page.isTestResultBlocked(0, 0)).isFalse();
        assertThat(page.getOBRCommentCount(0)).isZero();
        assertThat(page.getOBXResult(1, 0)).isEqualTo("88");
        assertThat(page.getOBXReferenceRange(1, 0)).isEqualTo("11-307");
        assertThat(page.isTestResultBlocked(1, 0)).isTrue();
        assertThat(page.getOBRComment(1, 0)).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);

        String pdf = pdfText(page);
        assertThat(pdf)
                .contains(squeeze("Reporting Lab: FAKE Reporting Lab"))
                .contains(squeeze("Performing Lab: FAKE Performing Lab"))
                .contains(squeeze("Collecting Lab: FAKE Collection Centre"))
                .contains(squeeze("88 ug/L"))
                .containsOnlyOnce(squeeze(OlisNormalizedReport.CONSENT_BLOCK_MARK))
                .doesNotContain(squeeze(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER));
    }

    @Test
    void shouldMarkOnlyTheirOwnReport_forPatientsWithPublishedZpdBlock() throws Exception {
        OlisHl7v251ResponseParser.OlisHl7ParseResult result =
                hl7ResponseParser.parse(readFixture("hl7-published-patient-mark.hl7"));

        assertThat(result.reports()).hasSize(2);
        assertThat(result.consentWarnings()).extracting(w -> w.code()).containsExactly("920");
        OlisNormalizedReport marked = result.reports().getFirst();
        OlisNormalizedReport unmarked = result.reports().getLast();
        assertThat(marked.consentWarnings()).extracting(w -> w.code()).containsExactly("920");
        assertThat(marked.containsBlockedData()).isFalse();
        assertThat(marked.overrideApplied()).isFalse();
        assertThat(unmarked.consentWarnings()).isEmpty();

        // A message with two patients is stored as one copy per report, written by the converter.
        ingestionService.ingestNormalizedReport(marked, 2102, "999998", "999998");
        OlisHl7DisplayHandler markedPage =
                (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", decode(storedMessages.getLast()));
        assertThat(markedPage.getOBXResult(0, 0)).isEqualTo("141");
        assertThat(markedPage.isTestResultBlocked(0, 0)).isTrue();
        assertThat(markedPage.isSensitiveOverride()).isFalse();
        assertThat(markedPage.getNteForPID()).contains("[OLIS 920]");
        assertThat(markedPage.getReportingLabName()).isEqualTo("FAKE Reporting Lab");
        assertThat(markedPage.getPerformingLabName(0, 0)).isEqualTo("FAKE Performing Lab");
        assertThat(pdfText(markedPage))
                .contains(squeeze("141 g/L"))
                .contains(squeeze(OlisNormalizedReport.CONSENT_BLOCK_MARK));

        ingestionService.ingestNormalizedReport(unmarked, 2103, "999998", "999998");
        OlisHl7DisplayHandler unmarkedPage =
                (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", decode(storedMessages.getLast()));
        assertThat(unmarkedPage.getOBXResult(0, 0)).isEqualTo("150");
        assertThat(unmarkedPage.isTestResultBlocked(0, 0)).isFalse();
        assertThat(unmarkedPage.getNteForPID()).doesNotContain("920");
    }

    @Test
    void shouldStoreFhirReportInPublishedPositions_withTheMarkOfABlockedRequest() throws Exception {
        String bundle = readFixture("fhir-request-block-two-requests.json");
        for (boolean override : new boolean[] {false, true}) {
            OlisNormalizedReport report = fhirBundleParser.parseJson(bundle, override).reports().getFirst();

            String copy = fhirToHl7Converter.toHl7v251OruR01(report);

            assertThat(copy.split("\\r"))
                    .contains("ZBR|||FAKE Collection Centre|FAKE Reporting Lab||FAKE Performing Lab")
                    .contains("ZBR|Y||FAKE Collection Centre|FAKE Reporting Lab||FAKE Performing Lab");
            OlisHl7DisplayHandler page = (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", copy);
            assertThat(page.isSensitiveOverride()).isEqualTo(override);
            assertThat(page.getOBXResult(0, 0)).isEqualTo("135");
            assertThat(page.isTestResultBlocked(0, 0)).isFalse();
            // OLIS released the marked result, with and without an override: readable, and marked as blocked.
            assertThat(page.getOBXResult(1, 0)).isEqualTo("88");
            assertThat(page.isTestResultBlocked(1, 0)).isTrue();
            assertThat(page.getOBRComment(1, 0)).isEqualTo(OlisNormalizedReport.CONSENT_BLOCK_MARK);
            assertThat(page.getPerformingLabName(0, 0)).isEqualTo("FAKE Performing Lab");
            assertThat(page.getNormalizedReport().collectingLab().displayLabel()).isEqualTo("FAKE Collection Centre");
        }
    }

    @Test
    void shouldStillOpenLabsStoredInTheEarlierLayout_withConsentStateAndLaboratories() throws Exception {
        for (boolean override : new boolean[] {false, true}) {
            OlisHl7DisplayHandler page = (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7",
                    readFixture(override ? "hl7-stored-copy-override.hl7" : "hl7-stored-copy-blocked.hl7"));

            assertThat(page.isSensitiveOverride()).isEqualTo(override);
            assertThat(page.getOBXResult(0, 0)).isEqualTo("135");
            assertThat(page.getOBXResult(1, 0))
                    .isEqualTo(override ? "88" : OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER);
            assertThat(page.isTestResultBlocked(1, 0)).isEqualTo(!override);
            assertThat(pdfText(page))
                    .contains(squeeze("Reporting Lab: FAKE Reporting Lab"))
                    .contains(squeeze("Performing Lab: FAKE Performing Lab"))
                    .contains(squeeze("Collecting Lab: FAKE Collection Centre"));
        }
    }

    @Test
    void shouldRecogniseReportAlreadyStored_inTheEarlierLayout() throws Exception {
        ingestionService.ingestNormalizedReport(hl7ResponseParser.parseSingleReport(
                readFixture("hl7-stored-copy-override.hl7").replace("|REQ_BLOCK|Y|Y", "|REQ_BLOCK|N|Y")
                        .replace("ZBX|1|2|Y|Y", "ZBX|1|2|N|Y")), 2104, "999998", "999998");
        assertThat(storedMessages).hasSize(1);
        assertThat(decode(storedMessages.getFirst())).contains("ZBR|1|FAKE Collection Centre|FAKE Performing Lab|");

        OlisIngestionResult again = ingestionService.ingestFhirBundle(
                readFixture("fhir-request-block-two-requests.json").replace("\"valueBoolean\": true", "\"valueBoolean\": false"),
                false, 2104, "999998", true, "999998").getFirst();

        assertThat(again.status()).isEqualTo(OlisIngestionResult.Status.DUPLICATE_SKIPPED);
        assertThat(storedMessages).hasSize(1);
    }

    private String pdfText(OlisHl7DisplayHandler page) throws IOException {
        StringBuilder text = new StringBuilder();
        try (PdfReader reader = new PdfReader(pdfComposer.composeFromHandler(page, FIXED_CLOCK.instant()))) {
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int number = 1; number <= reader.getNumberOfPages(); number++) {
                text.append(extractor.getTextFromPage(number)).append(' ');
            }
        }
        return squeeze(text.toString());
    }

    /** Table cells carry no reliable spacing in extracted PDF text, so compare it without white space. */
    private static String squeeze(String text) {
        return text.replaceAll("\\s+", "");
    }

    private static String decode(Hl7TextMessage stored) {
        return new String(Base64.getDecoder().decode(stored.getBase64EncodedeMessage()), StandardCharsets.UTF_8);
    }

    /** OLIS answers a poll with the acknowledgement of the query in front of the report. */
    private static String asPollingAnswer(String report) {
        return report.replaceFirst("\\R", "\rMSA|AA|FAKE-Q\rQAK|FAKE-Q|OK\r");
    }

    private static String readFixture(String name) throws IOException {
        try (InputStream in = OlisConformanceHarnessUnitTest.class
                .getResourceAsStream("/olis/conformance/" + name)) {
            assertThat(in).as("conformance fixture %s must exist", name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static void setPrivateField(Object target, String fieldName, Object value) {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
        throw new IllegalStateException("Field not found: " + fieldName);
    }

    /** Captures INFO/WARN/ERROR log events for zero-PHI verification. */
    private static final class LogCapture extends AbstractAppender implements AutoCloseable {

        private final String loggerName;
        private final List<String> messages = new CopyOnWriteArrayList<>();

        private LogCapture(String loggerName) {
            super("OlisConformanceLogCapture", null, PatternLayout.createDefaultLayout(), false, null);
            this.loggerName = loggerName;
        }

        static LogCapture attach(String loggerName) {
            LogCapture appender = new LogCapture(loggerName);
            appender.start();
            LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
            Configuration config = ctx.getConfiguration();
            LoggerConfig lc = config.getLoggerConfig(loggerName);
            lc.addAppender(appender, Level.INFO, null);
            ctx.updateLoggers();
            return appender;
        }

        @Override
        public void append(LogEvent event) {
            if (event.getLevel().isMoreSpecificThan(Level.INFO) && event.getMessage() != null) {
                messages.add(event.getMessage().getFormattedMessage());
            }
        }

        void assertNoSensitiveLeakage(List<String> forbiddenTokens) {
            for (String msg : messages) {
                for (String token : forbiddenTokens) {
                    assertThat(msg)
                            .as("OLIS INFO/WARN/ERROR log must never contain sensitive token %s", token)
                            .doesNotContain(token);
                }
            }
        }

        @Override
        public void close() {
            LoggerContext ctx = (LoggerContext) LogManager.getContext(false);
            ctx.getConfiguration().getLoggerConfig(loggerName).removeAppender(getName());
            ctx.updateLoggers();
            stop();
        }
    }
}
