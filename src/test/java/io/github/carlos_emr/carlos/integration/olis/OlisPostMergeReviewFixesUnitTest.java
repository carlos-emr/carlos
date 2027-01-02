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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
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
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollLockDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryCriteria;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisPatientResolver;
import io.github.carlos_emr.carlos.integration.olis.ingest.OpenInboxes;
import io.github.carlos_emr.carlos.integration.olis.ingest.RecordedMeasurementFiling;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisPollRun;
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirToHl7Converter;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollIngestionCallback;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.olis.soap.OlisSoapResponse;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayClient;
import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayResponse;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Post-merge review and CI regression tests for Track 2 OLIS v4.4 follow-up fixes.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("OLIS Post-Merge Review & CI Regression Fixes")
@ExtendWith(MockInvocationReleaseExtension.class)
class OlisPostMergeReviewFixesUnitTest {

    private static final Instant T0 = Instant.parse("2026-12-21T01:00:00Z");
    private static final Instant T1 = Instant.parse("2026-12-21T01:30:00Z");
    private static final Instant T2 = Instant.parse("2026-12-21T02:00:00Z");

    @Test
    void shouldRejectHl7ApplicationErrorAndPreserveWatermark_whenPollingReturnsMsaAeOrQakAr() {
        OlisInboxIngestionService service = createIngestionService(
                mock(Hl7TextMessageDao.class),
                mock(Hl7TextInfoDao.class),
                mock(ProviderLabRoutingDao.class),
                mock(PatientLabRoutingDao.class),
                mock(LabRoutingLookupDao.class));

        String msaAe = "MSH|^~\\&|OLIS|ON|CARLOS|CLINIC|20261221010000||RSP^K11^RSP_K11|FAKE-AE-1|P|2.5.1\r"
                + "MSA|AE|FAKE-REQ-1\r"
                + "QAK|FAKE-Q1|AE\r"
                + "ERR|||207^Application internal error^HL70357|E\r";

        OlisProviderPollState target = new OlisProviderPollState();
        target.setId(1L);
        target.setScopeType(OlisProviderPollState.SCOPE_PROVIDER_Z04);
        target.setProviderNo("999998");

        assertThatThrownBy(() -> service.ingestResponsePage(msaAe, target, "SYSTEM"))
                .isInstanceOf(OlisTransportException.class);

        String qakNf = "MSH|^~\\&|OLIS|ON|CARLOS|CLINIC|20261221010000||RSP^K11^RSP_K11|FAKE-NF-1|P|2.5.1\r"
                + "MSA|AA|FAKE-REQ-2\r"
                + "QAK|FAKE-Q2|NF\r";

        OlisPollIngestionCallback.IngestionPageSummary nfSummary =
                service.ingestResponsePage(qakNf, target, "SYSTEM");
        assertThat(nfSummary.reportsReceived()).isZero();
        assertThat(nfSummary.continuationPointer()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("answersOlisDidNotAccept")
    void shouldFailThePoll_forEveryAnswerOlisDidNotAccept(String description, String answer, String category) {
        OlisInboxIngestionService service = createIngestionService(
                mock(Hl7TextMessageDao.class),
                mock(Hl7TextInfoDao.class),
                mock(ProviderLabRoutingDao.class),
                mock(PatientLabRoutingDao.class),
                mock(LabRoutingLookupDao.class));

        assertThatThrownBy(() -> service.ingestResponsePage(answer, new OlisProviderPollState(), "SYSTEM"))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        refused -> assertThat(refused.getErrorCategory()).isEqualTo(category));
    }

    private static Stream<Arguments> answersOlisDidNotAccept() {
        String header = "MSH|^~\\&|^OLIS^X500||CARLOS|CLINIC|20261221010000-0500||ERP^Z99^ERP_R09|FAKE-1|P|2.3.1\r";
        String error = "ERR|||207^Application internal error^HL70357|E\r";
        return Stream.of(
                Arguments.of("commit error", header + "MSA|CE|FAKE-Q\r", "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("commit reject", header + "MSA|CR|FAKE-Q\r", "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("an error without an acknowledgement", header + error, "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("a status without an acknowledgement", header + "QAK|FAKE-Q|OK\r", "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("accepted without a query status", header + "MSA|AA|FAKE-Q\r" + error,
                        "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("a header alone", header, "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("an empty answer", " ", "HL7_NOT_ACKNOWLEDGED"),
                Arguments.of("accepted, but the query failed", header + "MSA|AA|FAKE-Q\rQAK|FAKE-Q|AE\r",
                        "HL7_APP_ERROR"),
                Arguments.of("accepted, but the query was refused", header + "MSA|AA|FAKE-Q\rQAK|FAKE-Q|AR\r",
                        "HL7_APP_REJECT"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"OK", "NF"})
    void shouldAcceptTheAnswer_whenItOnlyCarriesWarnings(String queryStatus) {
        OlisInboxIngestionService service = createIngestionService(
                mock(Hl7TextMessageDao.class),
                mock(Hl7TextInfoDao.class),
                mock(ProviderLabRoutingDao.class),
                mock(PatientLabRoutingDao.class),
                mock(LabRoutingLookupDao.class));
        String answer = "MSH|^~\\&|^OLIS^X500||CARLOS|CLINIC|20261221010000-0500||ERP^Z99^ERP_R09|FAKE-1|P|2.3.1\r"
                + "MSA|AA|FAKE-Q\r"
                + "ERR|^^^320&FAKE warning about withheld data&HL70357\r"
                + "QAK|FAKE-Q|" + queryStatus + "\r";

        assertThat(service.ingestResponsePage(answer, new OlisProviderPollState(), "SYSTEM").reportsReceived()).isZero();
    }

    @Test
    void shouldAskForTheWholePeriodAgain_whenAPageFailedInTheRunBefore() {
        OlisFeatureAvailability onGuard = new OlisFeatureAvailability(() -> "ON");
        OlisConfigDao configDao = mock(OlisConfigDao.class);
        OlisProviderPollStateDao stateDao = mock(OlisProviderPollStateDao.class);
        OlisPollLockDao lockDao = mock(OlisPollLockDao.class);
        OlisPollRunDao runDao = mock(OlisPollRunDao.class);
        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);

        OlisConfig cfg = new OlisConfig();
        cfg.setEnabled(true);
        cfg.setHl7SoapEnabled(true);
        cfg.setOutageAlertThreshold(3);
        when(configDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(configDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        when(configDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(runDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));

        OlisProviderPollState state = new OlisProviderPollState();
        state.setId(42L);
        state.setScopeType(OlisProviderPollState.SCOPE_PROVIDER_Z04);
        state.setProviderNo("999998");
        state.setLicenseType("MDL");
        state.setLicenseNumber("FAKE-MD-42");
        state.setEnabled(true);
        state.setLastPollTimestamp(T0);

        when(stateDao.findEnabledTargets()).thenReturn(List.of(state));
        when(stateDao.findForUpdate(42L)).thenReturn(state);
        when(stateDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        when(lockDao.tryAcquireLease(any(), any(), any(), any(), any())).thenReturn(true);
        when(lockDao.renewLease(any(), any(), any(), any(), any())).thenReturn(true);

        List<OlisHl7QueryRequest> queries = new ArrayList<>();
        OlisSoapResponse page = new OlisSoapResponse(true, 200, "FAKE-SRV", "MSH|FAKE", null, null, 10L);
        when(gateway.executeSystemPollQuery(any(OlisHl7QueryRequest.class), eq("SYSTEM")))
                .thenAnswer(inv -> {
                    queries.add(inv.getArgument(0));
                    if (queries.size() == 2) {
                        throw new OlisTransportException("TIMEOUT", "SOAP_TIMEOUT", "FAKE timeout");
                    }
                    return page;
                });
        OlisPollIngestionCallback twoPages = (payload, target, actor) ->
                queries.getLast().getContinuationPointer() == null
                        ? new OlisPollIngestionCallback.IngestionPageSummary(
                                1, 1, 0, "FAKE-DSC-P2", List.of(T1), List.of())
                        : new OlisPollIngestionCallback.IngestionPageSummary(
                                1, 1, 0, null, List.of(T0.plusSeconds(1)), List.of());

        // The second page of run 1 fails, so its first page may not move the start.
        OlisPollRun run1 = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(T1, ZoneOffset.UTC), "node-test", 5, twoPages)
                .runScheduledPoll();
        assertThat(run1.getStatus()).isEqualTo(OlisPollRun.RunStatus.FAILED.name());
        assertThat(state.getLastPollTimestamp()).isEqualTo(T0);
        assertThat(state.getContinuationPointer()).isNull();

        // At run 2 the pointer has expired: the query is sent again from its first page.
        OlisPollRun run2 = new OlisPollingOrchestrator(
                onGuard, configDao, stateDao, lockDao, runDao, gateway, audit, sec,
                noOpTransactionManager(), Clock.fixed(T2, ZoneOffset.UTC), "node-test", 5, twoPages)
                .runScheduledPoll();
        assertThat(run2.getStatus()).isEqualTo(OlisPollRun.RunStatus.SUCCESS.name());
        assertThat(queries).extracting(OlisHl7QueryRequest::getContinuationPointer)
                .containsExactly(null, "FAKE-DSC-P2", null, "FAKE-DSC-P2");
        assertThat(queries.get(2).getStartTimestamp()).isEqualTo(T0);
        assertThat(state.getLastPollTimestamp()).as("the newest report of both pages").isEqualTo(T1);
    }

    @Test
    void shouldScopeVersionChainToSamePatientAndOlisType_whenAccessionCollides() {
        Hl7TextMessageDao msgDao = mock(Hl7TextMessageDao.class);
        Hl7TextInfoDao infoDao = mock(Hl7TextInfoDao.class);
        ProviderLabRoutingDao provDao = mock(ProviderLabRoutingDao.class);
        PatientLabRoutingDao patDao = mock(PatientLabRoutingDao.class);
        LabRoutingLookupDao lookupDao = mock(LabRoutingLookupDao.class);

        // Lab 101: non-OLIS HL7 lab with same accession & same patient -> MUST be excluded
        Hl7TextInfo nonOlisInfo = new Hl7TextInfo();
        nonOlisInfo.setLabNumber(101);
        nonOlisInfo.setHealthNumber("1234567890");
        Hl7TextMessage nonOlisMsg = new Hl7TextMessage();
        nonOlisMsg.setType(LabType.CML.name());
        when(msgDao.find(101)).thenReturn(nonOlisMsg);

        // Lab 102: OLIS_HL7 lab with same accession but DIFFERENT patient (demo 222) -> MUST be excluded
        Hl7TextInfo otherPatientInfo = new Hl7TextInfo();
        otherPatientInfo.setLabNumber(102);
        otherPatientInfo.setHealthNumber("9999999999");
        Hl7TextMessage otherPatientMsg = new Hl7TextMessage();
        otherPatientMsg.setType(LabType.OLIS_HL7.name());
        when(msgDao.find(102)).thenReturn(otherPatientMsg);
        PatientLabRouting otherPatRoute = new PatientLabRouting();
        otherPatRoute.setLabNo(102);
        otherPatRoute.setDemographicNo(222);
        when(patDao.findByLabNoAndLabType(102, PatientLabRoutingDao.HL7)).thenReturn(List.of(otherPatRoute));

        // Lab 103: OLIS_HL7 lab with the same order and patient (demo 111) -> MUST be included
        Hl7TextInfo samePatientInfo = new Hl7TextInfo();
        samePatientInfo.setLabNumber(103);
        samePatientInfo.setHealthNumber("1234567890");
        Hl7TextMessage samePatientMsg = new Hl7TextMessage();
        samePatientMsg.setType(LabType.OLIS_HL7.name());
        when(msgDao.find(103)).thenReturn(samePatientMsg);
        PatientLabRouting samePatRoute = new PatientLabRouting();
        samePatRoute.setLabNo(103);
        samePatRoute.setDemographicNo(111);
        when(patDao.findByLabNoAndLabType(103, PatientLabRoutingDao.HL7)).thenReturn(List.of(samePatRoute));

        var candidates = List.of(nonOlisInfo, otherPatientInfo, samePatientInfo);
        for (var info : candidates) {
            info.setAccessionNumber("FAKE-ACC-COLLIDE");
            info.setObrDate("2026-12-21 00:00:00");
        }
        when(infoDao.searchByAccessionNumber("FAKE-ACC-COLLIDE")).thenReturn(candidates);
        when(infoDao.findByFillerOrderNumber(any())).thenReturn(List.of());
        when(infoDao.findLabelHistory(any(), any(), any(), any())).thenReturn(List.of());
        when(provDao.findAllLabRoutingByIdandType(any(Integer.class), eq(ProviderLabRoutingDao.LAB_TYPE.HL7.name())))
                .thenReturn(List.of());
        doAnswer(inv -> {
            Hl7TextMessage m = inv.getArgument(0);
            java.lang.reflect.Field idField = Hl7TextMessage.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(m, 500);
            return null;
        }).when(msgDao).persist(any(Hl7TextMessage.class));

        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        String er7 = "MSH|^~\\&|OLIS|ON|CARLOS|CLINIC|20261221010000||ORU^R01|FAKE-MSG-500|P|2.5.1\r"
                + "PID|1||1234567890^^^ON^JHN||FAKE^PATIENT||19800101|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-ACC-COLLIDE\r"
                + "OBR|1|FAKE-P1|FAKE-F1|718-7^Hemoglobin^LN|||20261221000000||||||||||||||||||F\r"
                + "OBX|1|NM|718-7^Hemoglobin^LN||135|g/L|120-160|N|||F\r";
        // Use readable prior copies so both candidates pass the order check independently of patient matching.
        String earlier = er7.replace("FAKE-MSG-500", "FAKE-MSG-103").replace("|135|", "|130|");
        samePatientMsg.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(earlier.getBytes(StandardCharsets.UTF_8)));
        otherPatientMsg.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(
                earlier.replace("1234567890", "9999999999").getBytes(StandardCharsets.UTF_8)));
        OlisNormalizedReport report = parser.parseSingleReport(er7);

        OlisInboxIngestionService service = createIngestionService(msgDao, infoDao, provDao, patDao, lookupDao);
        OlisIngestionResult result = service.ingestNormalizedReport(report, 111, "999998", "999998");

        assertThat(result.status()).isEqualTo(OlisIngestionResult.Status.INGESTED);
        assertThat(result.priorVersionLabNumbers()).containsExactly(103);
        verify(provDao, never()).findAllLabRoutingByIdandType(eq(101), any());
        verify(provDao, never()).findAllLabRoutingByIdandType(eq(102), any());
    }

    @Test
    void shouldSplitDistinctPlacerGroupsUnderSinglePid_intoSeparateNormalizedReports() {
        OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();
        String multiPlacerGroupEr7 =
                "MSH|^~\\&|OLIS|ON|CARLOS|CLINIC|20261221010000||RSP^K11^RSP_K11|FAKE-PG-1|P|2.5.1\r"
                + "MSA|AA|FAKE-REQ-PG\r"
                + "QAK|FAKE-Q-PG|OK\r"
                + "PID|1||1234567890^^^ON^JHN||FAKE^PATIENT||19800101|M\r"
                + "ORC|RE|FAKE-PL-1|FAKE-FIL-1|FAKE-PG-ALPHA\r"
                + "OBR|1|FAKE-PL-1|FAKE-FIL-1|718-7^Hemoglobin^LN|||20261220100000||||||||||||||||||F\r"
                + "OBX|1|NM|718-7^Hemoglobin^LN||140|g/L|130-170|N|||F\r"
                + "ORC|RE|FAKE-PL-2|FAKE-FIL-2|FAKE-PG-BETA\r"
                + "OBR|2|FAKE-PL-2|FAKE-FIL-2|2345-7^Glucose^LN|||20261220110000||||||||||||||||||F\r"
                + "OBX|1|NM|2345-7^Glucose^LN||5.4|mmol/L|3.6-6.0|N|||F\r";

        OlisHl7v251ResponseParser.OlisHl7ParseResult parsed = parser.parse(multiPlacerGroupEr7);
        assertThat(parsed.reports()).hasSize(2);
        assertThat(parsed.reports().get(0).placerGroupNumber()).isEqualTo("FAKE-PG-ALPHA");
        assertThat(parsed.reports().get(0).testRequests()).hasSize(1);
        assertThat(parsed.reports().get(0).testRequests().get(0).requestCode()).isEqualTo("718-7");
        assertThat(parsed.reports().get(1).placerGroupNumber()).isEqualTo("FAKE-PG-BETA");
        assertThat(parsed.reports().get(1).testRequests()).hasSize(1);
        assertThat(parsed.reports().get(1).testRequests().get(0).requestCode()).isEqualTo("2345-7");
    }

    @Test
    void shouldReportTruncatedOutcomeInsteadOfSuccess_whenFhirPaginationHitsMaxPages() {
        OneAccessGatewayClient gatewayClient = mock(OneAccessGatewayClient.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(sec.hasPrivilege(loggedInInfo, "_lab", "r", "111")).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_olis", "r", "111")).thenReturn(true);
        when(sec.hasPrivilege(loggedInInfo, "_demographic", "r", "111")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(loggedInInfo, 111)).thenReturn(true);

        String pageWithNextLink = """
                {
                  "resourceType": "Bundle",
                  "type": "searchset",
                  "link": [
                    {"relation": "next", "url": "https://gateway.example.test/DiagnosticReport?page=2"}
                  ],
                  "entry": [
                    {
                      "fullUrl": "urn:uuid:fake-dr-1",
                      "resource": {
                        "resourceType": "DiagnosticReport",
                        "id": "FAKE-DR-1",
                        "status": "final",
                        "code": {"text": "FAKE Panel"}
                      }
                    }
                  ]
                }
                """;
        OneAccessGatewayResponse okPage = OneAccessGatewayResponse.builder(
                        OneAccessGatewayResponse.OutcomeCategory.SUCCESS)
                .httpStatus(200)
                .bodyBytes(pageWithNextLink.getBytes(StandardCharsets.UTF_8))
                .build();
        when(gatewayClient.execute(eq(request), any())).thenReturn(okPage);

        OlisFhirQueryClient client = new OlisFhirQueryClient(
                gatewayClient, sec, new OlisFhirConsentDetector(),
                Clock.fixed(T1, ZoneOffset.UTC), 1, 50);

        OlisFhirQueryCriteria criteria = OlisFhirQueryCriteria.builder()
                .demographicNo(111)
                .ontarioHin("1234567890")
                .patientBirthDate(LocalDate.of(1980, 1, 1))
                .startDate(T0)
                .endDate(T1)
                .build();

        OlisFhirQueryResult result = client.executeQuery(
                request, loggedInInfo, criteria, "OLIS", "/DiagnosticReport", "https://gateway.example.test");

        assertThat(result.outcome()).isEqualTo(OlisTransactionLog.Outcome.TRUNCATED);
        assertThat(result.isTruncated()).isTrue();
        assertThat(result.isCompleted()).isFalse();
        assertThat(result.errorCategory()).isEqualTo("RESULT_TRUNCATED");
        assertThat(result.diagnosticReports()).hasSize(1);
    }

    @Test
    void shouldEnforceVarchar60LimitOnSecObjectDescriptions_inOlisMigration() throws Exception {
        Path migration = Path.of("database/mysql/migration/on/V1.0.59.89__olis_integration_and_audit.sql");
        String sql = Files.readString(migration, StandardCharsets.UTF_8);
        Pattern pattern = Pattern.compile(
                "INSERT INTO secObjectName \\(objectName, description, orgapplicable\\)\\s+"
                        + "SELECT '([^']+)', '([^']+)', '0'");
        Matcher matcher = pattern.matcher(sql);
        int count = 0;
        while (matcher.find()) {
            count++;
            String objectName = matcher.group(1);
            String description = matcher.group(2);
            assertThat(description.length())
                    .as("secObjectName.description for %s must fit varchar(60)", objectName)
                    .isLessThanOrEqualTo(60);
        }
        assertThat(count).isEqualTo(2);
    }

    private static OlisInboxIngestionService createIngestionService(
            Hl7TextMessageDao msgDao,
            Hl7TextInfoDao infoDao,
            ProviderLabRoutingDao provDao,
            PatientLabRoutingDao patDao,
            LabRoutingLookupDao lookupDao) {
        return new OlisInboxIngestionService(
                new OlisHl7v251ResponseParser(),
                new OlisFhirBundleParser(),
                new OlisFhirToHl7Converter(),
                msgDao,
                infoDao,
                provDao,
                patDao,
                lookupDao,
                new OlisPatientResolver(lookupDao, mock(DemographicDao.class),
                        new DemographicMergeResolver(mock(DemographicMergedDao.class))),
                OpenInboxes.ofEveryone(),
                mock(MeasurementMapDao.class),
                RecordedMeasurementFiling.into(new ArrayList<>(), new ArrayList<>()),
                mock(OscarLogDao.class),
                Clock.fixed(T1, ZoneOffset.UTC),
                mock(PlatformTransactionManager.class));
    }

    private static PlatformTransactionManager noOpTransactionManager() {
        return new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                // No-op
            }

            @Override
            public void rollback(TransactionStatus status) {
                // No-op
            }
        };
    }
}
