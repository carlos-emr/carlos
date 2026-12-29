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
package io.github.carlos_emr.carlos.integration.ereferral;

import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.service.SmartExpiryService;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.schedule.EReferralRetryScheduler;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueForm;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.Reference;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.junit.jupiter.api.BeforeEach;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registeredProvider;

/**
 * Clean-room unit tests for Batch 11c SMART-protected FHIR R4 RESTful read &amp;
 * {@code POST [base]/[type]/_search}, strict patient-scope isolation, revoked referral 410 Gone,
 * and bounded exponential-backoff retry + dead-letter queue with zero SQL outside Ontario.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11c — FHIR R4 RESTful Read/POST _search & Retry/Dead-Letter Worker")
class FhirR4RestAndRetryUnitTest {

    private final Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T07:35:00Z"), ZoneOffset.UTC);

    @ParameterizedTest
    @ValueSource(ints = {1_000_000_000, Integer.MAX_VALUE})
    void shouldReadSearchAndAuditPatients_withTenDigitChartNumbers(int demographicNo) {
        String id = Integer.toString(demographicNo);
        Demographic patient = new Demographic();
        patient.setDemographicNo(demographicNo);
        DemographicDao demographics = mock(DemographicDao.class);
        when(demographics.getDemographicById(demographicNo)).thenReturn(patient);
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq((String) null))).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(id))).thenReturn(true);
        when(security.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(security.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq(id))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(demographicNo))).thenReturn(true);
        SmartAuditService audit = mock(SmartAuditService.class);
        var policy = new FhirR4ResourcePolicy(mock(SmartFeatureAvailability.class));
        FhirR4RestService service = new FhirR4RestService(
                policy, demographics, null, null, null, null, security, audit);
        service.setDemographicMergedDao(mock(DemographicMergedDao.class));
        var token = new SmartAuthorizationService.SmartPrincipal(
                "g-1", "smart-app", "999998", 1, demographicNo, null, null, "user/Patient.rs", null, "NATIVE_MFA");

        assertThat(service.readResource(token, "Patient", id, "corr-read").getIdElement().getIdPart()).isEqualTo(id);
        assertThat(service.searchResources(token, "Patient", Map.of(),
                null, "corr-default", false).getEntry()).hasSize(1);
        assertThat(service.searchResources(token, "Patient", Map.of("_id", id),
                null, "corr-search", false).getEntry()).hasSize(1);
        verify(audit).record(eq("999998"), eq(demographicNo), eq("FHIR_SEARCH:Patient"),
                any(), eq("smart-app"), eq("SUCCESS"), eq("corr-search"), eq(null));
    }

    @Test
    void shouldServeFhirR4ReadAndPostSearch_enforcingPatientScopeIsolationAndRevoked410() throws Exception {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic patientA = new Demographic();
        patientA.setDemographicNo(1001);
        patientA.setFirstName("FAKE-Alice");
        patientA.setLastName("FAKE-PatientA");
        patientA.setHin("9991112222");
        patientA.setHcType("ON");
        patientA.setSex("F");
        when(demoDao.getDemographicById(1001)).thenReturn(patientA);
        when(demoDao.searchByHealthCard("9991112222")).thenReturn(List.of(patientA));

        Demographic patientB = new Demographic();
        patientB.setDemographicNo(2002);
        patientB.setFirstName("FAKE-Bob");
        patientB.setLastName("FAKE-PatientB");
        when(demoDao.getDemographicById(2002)).thenReturn(patientB);

        ProviderDao provDao = mock(ProviderDao.class);
        Provider clinician = new Provider();
        clinician.setProviderNo("999998");
        clinician.setStatus("1");
        clinician.setFirstName("FAKE");
        clinician.setLastName("Clinician");
        clinician.setPractitionerNo("FAKE-CPSO-1");
        clinician.setPractitionerNoType("CPSO");
        when(provDao.getProvider("999998")).thenReturn(clinician);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest activeSr = new EReferralRequest();
        activeSr.setId(10L);
        activeSr.setFhirServiceRequestId("fake-sr-active");
        activeSr.setDemographicNo(1001);
        activeSr.setProviderNo("999998");
        activeSr.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        activeSr.setStatus("active");
        activeSr.setTaskStatus("accepted");
        activeSr.setRevoked(false);
        when(reqDao.findByFhirServiceRequestId("fake-sr-active")).thenReturn(Optional.of(activeSr));
        when(reqDao.findByDemographicNo(1001, 100)).thenReturn(List.of(activeSr));

        EReferralRequest revokedSr = new EReferralRequest();
        revokedSr.setId(11L);
        revokedSr.setFhirServiceRequestId("fake-sr-revoked");
        revokedSr.setDemographicNo(1001);
        revokedSr.setRevoked(true);
        revokedSr.setStatus(EReferralRequest.STATUS_REVOKED);
        when(reqDao.findByFhirServiceRequestId("fake-sr-revoked")).thenReturn(Optional.of(revokedSr));

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq((String) null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq((String) null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(any(), eq("_edoc"), eq("r"), any())).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        FhirR4RestService restService = new FhirR4RestService(
                referralPolicy(onAvail), demoDao, provDao, mock(DocumentDao.class),
                reqDao, mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                sec, null);
        restService.setDemographicMergedDao(mock(DemographicMergedDao.class));
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(restService);

        // Patient-scoped token bound to Patient A (1001)
        SmartAuthorizationService.SmartPrincipal patientAToken = new SmartAuthorizationService.SmartPrincipal(
                "g-1", "smart-app", "999998", 1, 1001, null, null,
                "patient/Patient.rs patient/ServiceRequest.rs", null, "NATIVE_MFA");

        // 1. POST /Patient/_search with Ontario HCN in form body succeeds
        assertThat(dispatcher.handles("/Patient/_search", "POST")).isTrue();
        MockHttpServletRequest postSearch = new MockHttpServletRequest("POST", "/carlos/fhir/r4/Patient/_search");
        postSearch.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        postSearch.setScheme("https");
        postSearch.setServerName("emr.example.test");
        postSearch.setServerPort(443);
        postSearch.setContextPath("/carlos");
        postSearch.setContentType("application/x-www-form-urlencoded");
        postSearch.setParameter("identifier", EReferralEventCode.ONTARIO_HCN_SYSTEM + "|9991112222");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        dispatcher.handle(postSearch, resp, patientAToken, "/Patient/_search", "corr-1");
        assertThat(resp.getStatus()).isEqualTo(200);
        assertThat(resp.getContentType()).startsWith("application/fhir+json");
        assertThat(resp.getContentAsString())
                .contains("\"searchset\"")
                .contains("FAKE-PatientA")
                .doesNotContain("FAKE-PatientB");

        // A matching health card cannot override a different logical ID.
        postSearch.setParameter("_id", "2002");
        var mismatch = new MockHttpServletResponse();
        dispatcher.handle(postSearch, mismatch, patientAToken, "/Patient/_search", "corr-id");
        assertThat(mismatch.getStatus()).isEqualTo(200);
        assertThat(mismatch.getContentAsString()).containsIgnoringWhitespaces("\"total\":0").doesNotContain("FAKE-PatientA");

        assertThat(restService.searchResources(patientAToken, "Patient", Map.of("_id", "1001"),
                null, "corr-bound-id", false).getEntry()).hasSize(1);
        for (String invalid : List.of("01001", "fake", "0", "2147483648", "999999999999")) {
            assertThat(restService.searchResources(patientAToken, "Patient", Map.of("_id", invalid),
                    null, "corr-invalid-id", false).getEntry()).isEmpty();
        }
        verify(demoDao, never()).getDemographicById(2002);

        var userToken = new SmartAuthorizationService.SmartPrincipal(
                "g-2", "smart-app", "999998", 1, 2002, null, null,
                "user/Patient.rs", null, "NATIVE_MFA");
        assertThat(restService.searchResources(userToken, "Patient", Map.of("_id", "1001"),
                null, "corr-user-id", false).getEntry()).hasSize(1);
        assertThat(restService.searchResources(userToken, "Patient", Map.of("_id", "1001", "family", "Other"),
                null, "corr-family", false).getEntry()).isEmpty();

        assertThat(restService.searchResources(userToken, "Patient", Map.of("_id", "3003"),
                null, "corr-missing", false).getEntry()).isEmpty();
        assertThat(restService.searchResources(userToken, "Patient", Map.of("_id", "2002"),
                null, "corr-unavailable", false).getEntry()).isEmpty();

        // 2. Cross-patient isolation: Patient A token MUST NOT read Patient B (2002)
        MockHttpServletRequest crossRead = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/2002");
        crossRead.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        assertThatThrownBy(() -> dispatcher.handle(
                crossRead, new MockHttpServletResponse(), patientAToken, "/Patient/2002", "corr-2"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessageContaining("another patient");

        // 3. Revoked ServiceRequest returns HTTP 410 Gone with zero PHI
        MockHttpServletRequest revokedRead = new MockHttpServletRequest("GET", "/carlos/fhir/r4/ServiceRequest/fake-sr-revoked");
        revokedRead.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        assertThatThrownBy(() -> dispatcher.handle(
                revokedRead, new MockHttpServletResponse(), patientAToken, "/ServiceRequest/fake-sr-revoked", "corr-3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(410));

        patientA.setPatientStatus("MERGED");
        assertThatThrownBy(() -> restService.readResource(patientAToken, "ServiceRequest", "fake-sr-revoked", "merged"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(404));

        // 4. POST _search rejects non-form-urlencoded Content-Type with 415
        MockHttpServletRequest badCt = new MockHttpServletRequest("POST", "/carlos/fhir/r4/ServiceRequest/_search");
        badCt.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        badCt.setContentType("application/json");
        assertThatThrownBy(() -> dispatcher.handle(
                badCt, new MockHttpServletResponse(), patientAToken, "/ServiceRequest/_search", "corr-4"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(415));
    }

    @Test
    void shouldApplyExponentialBackoffDeadLetterAfterCeilingAndExecuteZeroSqlOutsideOntario() {
        SmartFeatureAvailability bcAvail = mock(SmartFeatureAvailability.class);
        when(bcAvail.isOntarioBillingRegion()).thenReturn(false);
        EReferralConfigDao bcCfgDao = mock(EReferralConfigDao.class);
        EReferralMessageLogDao bcMsgDao = mock(EReferralMessageLogDao.class);

        EReferralRetryWorkerService bcWorker = new EReferralRetryWorkerService(
                bcAvail, bcCfgDao, bcMsgDao, null, fixedClock);
        EReferralRetryScheduler bcScheduler = new EReferralRetryScheduler(bcAvail, bcWorker);
        assertThat(bcScheduler.runScheduledSweep().processed()).isZero();
        verify(bcCfgDao, never()).findSingleton();
        verify(bcMsgDao, never()).findDueRetries(any(), anyInt());

        // Ontario active retry -> backoff then dead-letter + admin alert + manual requeue
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(2);
        EReferralConfigDao onCfgDao = mock(EReferralConfigDao.class);
        when(onCfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralMessageLog pending = new EReferralMessageLog();
        pending.setId(77L);
        pending.setMessageHeaderId("mh-retry-77");
        pending.setEventCode("add-service-request");
        pending.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        pending.setCorrelationId("corr-retry-77");
        pending.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        pending.setRetryCount(0);
        pending.setNextRetryAt(LocalDateTime.ofInstant(fixedClock.instant().minusSeconds(10), ZoneOffset.UTC));

        EReferralMessageLogDao msgDao = mock(EReferralMessageLogDao.class);
        when(msgDao.findDueRetries(any(), anyInt())).thenReturn(List.of(pending));
        when(msgDao.claimForDelivery(any(), any(), any())).thenReturn(1);
        when(msgDao.completeInFlightAttempt(any(), any(), anyInt(), anyInt(), any(), org.mockito.ArgumentMatchers.anyBoolean(),
                any(), any(), any())).thenReturn(1);
        when(msgDao.find(77L)).thenReturn(pending);
        SmartAuditService audit = mock(SmartAuditService.class);

        EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                onAvail, onCfgDao, msgDao, audit, fixedClock);
        worker.setRetryDeliveryHandler(entry ->
                new EReferralRetryWorkerService.RetryAttemptOutcome(false, 503, "UPSTREAM_503"));

        // Attempt 1: transient failure -> rescheduled with 60s backoff
        var sweep1 = worker.processDueRetries();
        assertThat(sweep1.rescheduled()).isEqualTo(1);
        assertThat(pending.isDeadLettered()).isFalse();
        assertThat(pending.getRetryCount()).isEqualTo(1);
        assertThat(pending.getNextRetryAt()).isAfter(LocalDateTime.ofInstant(fixedClock.instant(), ZoneOffset.UTC));

        // Attempt 2: hits maxRetryAttempts (2) -> dead-lettered + non-PHI admin alert recorded
        var sweep2 = worker.processDueRetries();
        assertThat(sweep2.deadLettered()).isEqualTo(1);
        assertThat(pending.isDeadLettered()).isTrue();
        assertThat(pending.getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_DEAD_LETTER);
        verify(audit).recordInTransaction(eq("retry-worker"), eq(null), eq("EREFERRAL_DEAD_LETTER_ALERT"),
                any(), eq(null), eq("DEAD_LETTER"), eq("corr-retry-77"), eq("UPSTREAM_503"));

        // A concurrent cancellation must prevent both requeue and the success audit.
        var requeueTime = LocalDateTime.now(fixedClock);
        when(msgDao.requeueDeadLetterIfCurrent(77L, "999998", requeueTime)).thenReturn(0, 1);
        assertThat(worker.requeueDeadLetterMessage(77L, "999998", "corr-stale")).isFalse();
        verify(audit, never()).recordInTransaction(any(), any(), eq("EREFERRAL_ADMIN_REQUEUE"),
                any(), any(), any(), any(), any());
        verify(msgDao, never()).merge(any());

        // A successful conditional update still records the manual requeue.
        assertThat(worker.requeueDeadLetterMessage(77L, "999998", "corr-requeue")).isTrue();
        verify(audit).recordInTransaction(eq("999998"), eq(null), eq("EREFERRAL_ADMIN_REQUEUE"),
                any(), eq(null), eq("REQUEUED"), eq("corr-requeue"), eq(null));
    }

    @Test
    void shouldStartEachLeaseAtClaimAndBackoffAfterDelivery() {
        var availability = mock(SmartFeatureAvailability.class);
        when(availability.isOntarioBillingRegion()).thenReturn(true);
        var config = new EReferralConfig();
        config.setEnabled(true);
        config.setDirectMessagingEnabled(true);
        config.setMaxRetryAttempts(3);
        var configs = mock(EReferralConfigDao.class);
        when(configs.findSingleton()).thenReturn(Optional.of(config));
        var first = new EReferralMessageLog();
        first.setId(1L);
        var second = new EReferralMessageLog();
        second.setId(2L);
        var messages = mock(EReferralMessageLogDao.class);
        when(messages.findDueRetries(any(), anyInt())).thenReturn(List.of(first, second));
        when(messages.claimForDelivery(any(), any(), any())).thenReturn(1);
        when(messages.completeInFlightAttempt(any(), any(), anyInt(), anyInt(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any(), any())).thenReturn(1);

        var clock = mock(Clock.class);
        when(clock.withZone(ZoneOffset.UTC)).thenReturn(clock);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        var time = new java.util.concurrent.atomic.AtomicReference<>(fixedClock.instant());
        when(clock.instant()).thenAnswer(invocation -> time.get());
        var worker = new EReferralRetryWorkerService(availability, configs, messages, null, clock);
        worker.setRetryDeliveryHandler(entry -> {
            time.updateAndGet(now -> now.plusSeconds(40));
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 503, "UPSTREAM_503");
        });

        assertThat(worker.processDueRetries().rescheduled()).isEqualTo(2);
        var start = LocalDateTime.now(fixedClock);
        verify(messages).claimForDelivery(eq(2L), any(), eq(start.plusSeconds(340)));
        assertThat(first.getNextRetryAt()).isEqualTo(start.plusSeconds(100));
        assertThat(second.getNextRetryAt()).isEqualTo(start.plusSeconds(140));
    }

    @Nested
    class LegacyQuestionnaireResponses {
        private static final String BASE = "https://emr.example.test/carlos/fhir/r4";
        private static final String LEGACY = "https://partner.example.test/Questionnaire/legacy";
        private static final String INTAKE = "https://partner.example.test/Questionnaire/intake";
        private final SmartAuthorizationService.SmartPrincipal patient = new SmartAuthorizationService.SmartPrincipal(
                "g-qr", "smart-app", "999998", 1, 1001, null, null, "patient/QuestionnaireResponse.rs", null, "NATIVE_MFA");
        private FhirR4RestService rest;

        @BeforeEach
        void setUp() {
            SmartFeatureAvailability availability = mock(SmartFeatureAvailability.class);
            when(availability.isOntarioBillingRegion()).thenReturn(true);
            DemographicDao demographics = mock(DemographicDao.class);
            Demographic chart = new Demographic();
            chart.setDemographicNo(1001);
            when(demographics.getDemographicById(1001)).thenReturn(chart);
            SecurityInfoManager security = mock(SecurityInfoManager.class);
            when(security.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq((String) null))).thenReturn(true);
            when(security.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq("1001"))).thenReturn(true);
            when(security.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

            EReferralRequest parent = new EReferralRequest();
            parent.setId(20L);
            parent.setDemographicNo(1001);
            EReferralRequestDao requests = mock(EReferralRequestDao.class);
            when(requests.find(20L)).thenReturn(parent);
            when(requests.searchActive(
                    eq(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria.ofPatient(1001)),
                    eq(0), anyInt()))
                    .thenReturn(List.of(parent));

            var legacy = new EReferralQuestionnaireResponse();
            legacy.setFhirQrId("fake-legacy");
            legacy.setEreferralRequestId(20L);
            legacy.setQuestionnaireUrl(LEGACY);
            legacy.setStatus("completed");
            legacy.setResponseJson("{");
            var intake = new EReferralQuestionnaireResponse();
            intake.setFhirQrId("fake-intake");
            intake.setEreferralRequestId(20L);
            intake.setQuestionnaireUrl(INTAKE);
            intake.setStatus("completed");
            intake.setResponseJson("""
                    {"resourceType":"QuestionnaireResponse","status":"completed","questionnaire":"%s",
                     "item":[{"linkId":"reason","answer":[{"valueString":"fake answer"}]}]}
                    """.formatted(INTAKE));
            EReferralQuestionnaireResponseDao responses = mock(EReferralQuestionnaireResponseDao.class);
            when(responses.findByFhirQrId("fake-legacy")).thenReturn(Optional.of(legacy));
            when(responses.findByEReferralRequestId(20L)).thenReturn(List.of(legacy, intake));
            rest = new FhirR4RestService(referralPolicy(availability), demographics, null, null,
                    requests, null, responses, security, null);
            rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        }

        @Test
        void shouldReturnMatchingAnswersWhenAnUnrelatedResponseIsMalformed() {
            var results = rest.searchResources(patient, "QuestionnaireResponse",
                    Map.of("questionnaire", INTAKE), BASE, "corr-intake");
            assertThat(results.getEntry()).hasSize(1);
            var intake = (QuestionnaireResponse) results.getEntryFirstRep().getResource();
            assertThat(intake.getIdElement().getIdPart()).isEqualTo("fake-intake");
            assertThat(intake.getItemFirstRep().getAnswerFirstRep().getValueStringType().getValue())
                    .isEqualTo("fake answer");
        }

        @Test
        void shouldSearchByProjectedStatusWhenACompletedResponseIsMalformed() {
            var completed = rest.searchResources(patient, "QuestionnaireResponse",
                    Map.of("status", "completed"), BASE, "corr-completed");
            assertThat(completed.getEntry()).extracting(entry -> entry.getResource().getIdElement().getIdPart())
                    .containsExactly("fake-intake");
            var errors = rest.searchResources(patient, "QuestionnaireResponse",
                    Map.of("status", "entered-in-error"), BASE, "corr-errors");
            assertThat(errors.getEntry()).hasSize(1);
            assertLegacyMetadataOnly((QuestionnaireResponse) errors.getEntryFirstRep().getResource());
        }

        @Test
        void shouldReadOnlyMetadataWhenAStoredResponseIsMalformed() {
            assertLegacyMetadataOnly((QuestionnaireResponse) rest.readResource(
                    patient, "QuestionnaireResponse", "fake-legacy", "corr-read"));
        }

        private void assertLegacyMetadataOnly(QuestionnaireResponse response) {
            assertThat(response.getIdElement().getIdPart()).isEqualTo("fake-legacy");
            assertThat(response.getQuestionnaire()).isEqualTo(LEGACY);
            assertThat(response.getSubject().getReference()).isEqualTo("Patient/1001");
            assertThat(response.getStatus()).isEqualTo(QuestionnaireResponse.QuestionnaireResponseStatus.ENTEREDINERROR);
            assertThat(response.getItem()).isEmpty();
        }
    }

    @Test
    void shouldSweepAgain_afterAJavaErrorEndedASweep() {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        EReferralRetryWorkerService worker = mock(EReferralRetryWorkerService.class);
        when(worker.processDueRetries()).thenThrow(new NoClassDefFoundError("FAKE missing class"))
                .thenReturn(new EReferralRetryWorkerService.RetrySweepSummary(0, 0, 0, 0));
        EReferralRetryScheduler scheduler = new EReferralRetryScheduler(onAvail, worker, Duration.ofMillis(1));

        try (LogCapture log = LogCapture.forLogger(EReferralRetryScheduler.class)) {
            scheduler.start();
            verify(worker, timeout(10_000).atLeast(2)).processDueRetries();
            assertThat(log.messages()).singleElement().asString().contains("NoClassDefFoundError");
        } finally {
            scheduler.stop();
        }
    }

    @Test
    void shouldEnforceDocumentReferenceOwnershipFailClosedGuardsAndServeAll13FhirTypes() throws Exception {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic chart = new Demographic();
        chart.setDemographicNo(1001);
        when(demoDao.getDemographicById(1001)).thenReturn(chart);
        ProviderDao provDao = mock(ProviderDao.class);
        DocumentDao docDao = mock(DocumentDao.class);
        io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao ctlDocDao =
                mock(io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao.class);
        io.github.carlos_emr.carlos.commn.dao.ClinicDAO clinicDao =
                mock(io.github.carlos_emr.carlos.commn.dao.ClinicDAO.class);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
        EReferralQuestionnaireResponseDao qrDao = mock(EReferralQuestionnaireResponseDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_edoc"), eq("r"), eq((String) null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq((String) null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(any(), eq("_edoc"), eq("r"), any())).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        // Phase C B2: Document 500 belongs to Patient 2002; Document 501 belongs to Patient 1001; Document 502 unlinked
        io.github.carlos_emr.carlos.commn.model.Document doc500 = new io.github.carlos_emr.carlos.commn.model.Document();
        doc500.setDocumentNo(500);
        doc500.setDocdesc("FAKE-Other-Patient-Doc");
        doc500.setContenttype("application/pdf");
        when(docDao.getDocument("500")).thenReturn(doc500);
        var link500 = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link500.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 2002, 500));
        when(ctlDocDao.findByDocumentNoAndModule(500, "demographic")).thenReturn(List.of(link500));

        io.github.carlos_emr.carlos.commn.model.Document doc501 = new io.github.carlos_emr.carlos.commn.model.Document();
        doc501.setDocumentNo(501);
        doc501.setDocdesc("FAKE-Own-Patient-Doc");
        doc501.setContenttype("application/pdf");
        when(docDao.getDocument("501")).thenReturn(doc501);
        var link501 = new io.github.carlos_emr.carlos.commn.model.CtlDocument();
        link501.setId(new io.github.carlos_emr.carlos.commn.model.CtlDocumentPK("demographic", 1001, 501));
        when(ctlDocDao.findByDocumentNoAndModule(501, "demographic")).thenReturn(List.of(link501));

        io.github.carlos_emr.carlos.commn.model.Document doc502 = new io.github.carlos_emr.carlos.commn.model.Document();
        doc502.setDocumentNo(502);
        doc502.setDocdesc("FAKE-Unlinked-Doc");
        when(docDao.getDocument("502")).thenReturn(doc502);
        when(ctlDocDao.findByDocumentNoAndModule(502, "demographic")).thenReturn(List.of());

        // Orphan Communication & QuestionnaireResponse (parent == null -> MUST fail closed 404!)
        var orphanComm = new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication();
        orphanComm.setFhirCommunicationId("fake-orphan-comm");
        orphanComm.setEreferralRequestId(999L);
        when(commDao.findByFhirCommunicationId("fake-orphan-comm")).thenReturn(Optional.of(orphanComm));

        var orphanQr = new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse();
        orphanQr.setFhirQrId("fake-orphan-qr");
        orphanQr.setEreferralRequestId(999L);
        when(qrDao.findByFhirQrId("fake-orphan-qr")).thenReturn(Optional.of(orphanQr));

        // Clinic & Questionnaire fixtures for M5
        var clinic = new io.github.carlos_emr.carlos.commn.model.Clinic();
        clinic.setId(1);
        clinic.setClinicName("FAKE Ontario Clinic");
        clinic.setClinicAddress("100 FAKE St");
        clinic.setClinicCity("Toronto");
        clinic.setClinicProvince("ON");
        clinic.setClinicPostal("M5V 1A1");
        when(clinicDao.getClinic()).thenReturn(clinic);

        EReferralRequest activeReq = new EReferralRequest();
        activeReq.setId(20L);
        activeReq.setFhirServiceRequestId("fake-sr-active");
        activeReq.setDemographicNo(1001);
        activeReq.setProviderNo("999998");
        activeReq.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        activeReq.setStatus("active");
        activeReq.setTaskStatus("accepted");
        activeReq.setRevoked(false);
        when(reqDao.findByFhirServiceRequestId("fake-sr-active")).thenReturn(Optional.of(activeReq));
        when(reqDao.searchActive(eq(EReferralRequestCriteria.ofPatient(1001)), eq(0), anyInt()))
                .thenReturn(List.of(activeReq));

        var qrRow = new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse();
        qrRow.setId(30L);
        qrRow.setFhirQrId("fake-qr-30");
        qrRow.setEreferralRequestId(20L);
        qrRow.setQuestionnaireUrl("https://eforms.example.test/Questionnaire/cardio");
        qrRow.setStatus("completed");
        when(qrDao.findByEReferralRequestId(20L)).thenReturn(List.of(qrRow));

        FhirR4RestService rest = new FhirR4RestService(
                referralPolicy(onAvail), demoDao, provDao, docDao, ctlDocDao, clinicDao, reqDao, commDao, qrDao, sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setPatientLabRoutingDao(mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        rest.setQueueDocumentLinkDao(mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));

        SmartAuthorizationService.SmartPrincipal pat1001 = new SmartAuthorizationService.SmartPrincipal(
                "g-b2", "smart-app", "999998", 1, 1001, null, null,
                "patient/DocumentReference.rs patient/Communication.rs patient/QuestionnaireResponse.rs "
                        + "patient/Appointment.rs patient/Questionnaire.rs "
                        + "user/Organization.rs user/Location.rs user/HealthcareService.rs",
                null, "NATIVE_MFA");

        // B2 + M-6: cross-patient DocumentReference 500 and unlinked 502 both return uniform 404 anti-oracle; own 501 -> 200
        assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", "500", "corr-idor"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", "502", "corr-unlinked"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.readResource(pat1001, "DocumentReference", "501", "corr-own")))
                .contains("\"DocumentReference\"")
                .contains("Patient/1001");

        chart.setPatientStatus("MERGED");
        assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", "501", "corr-merged"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(404));
        chart.setPatientStatus("AC");

        // B2: orphan Communication / QuestionnaireResponse -> 404 fail closed
        assertThatThrownBy(() -> rest.readResource(pat1001, "Communication", "fake-orphan-comm", "corr-oc"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        assertThatThrownBy(() -> rest.readResource(pat1001, "QuestionnaireResponse", "fake-orphan-qr", "corr-oqr"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // Legacy local references are projected as entered-in-error, regardless of the stored status.
        qrRow.setResponseJson("""
                {"resourceType":"QuestionnaireResponse","status":"completed","author":{"reference":"#fake-local"}}
                """);
        assertThat(rest.searchResources(pat1001, "QuestionnaireResponse", Map.of("status", "completed"),
                "https://emr.example.test/carlos/fhir/r4", "corr-completed").getEntry()).isEmpty();
        assertThat(rest.searchResources(pat1001, "QuestionnaireResponse", Map.of("status", "entered-in-error"),
                "https://emr.example.test/carlos/fhir/r4", "corr-legacy").getEntry()).hasSize(1);
        qrRow.setQuestionnaireUrl("#intake");
        assertThat(rest.searchResources(pat1001, "QuestionnaireResponse", Map.of("questionnaire", "#intake"),
                "https://emr.example.test/carlos/fhir/r4", "corr-fragment").getEntry()).isEmpty();
        String canonical = "https://partner.example.test/Questionnaire/intake";
        qrRow.setQuestionnaireUrl(canonical);
        assertThat(rest.searchResources(pat1001, "QuestionnaireResponse", Map.of("questionnaire", canonical),
                "https://emr.example.test/carlos/fhir/r4", "corr-external").getEntry()).hasSize(1);

        // B2 + M-6: #3903 chart access revoked after consent -> denied immediately with uniform 404 anti-oracle!
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(false);
        assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", "501", "corr-3903"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        // B2: null SecurityInfoManager fails closed (uniform 404 anti-oracle on DocumentReference)
        FhirR4RestService noSecRest = new FhirR4RestService(
                referralPolicy(onAvail), demoDao, provDao, docDao, ctlDocDao, clinicDao, reqDao, commDao, qrDao, null, null);
        noSecRest.setPatientLabRoutingDao(mock(io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao.class));
        noSecRest.setQueueDocumentLinkDao(mock(io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao.class));
        assertThatThrownBy(() -> noSecRest.readResource(pat1001, "DocumentReference", "501", "corr-nosec"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // M5: newly added Appointment, Questionnaire, Organization, Location, HealthcareService read & search
        var appointments = rest.searchResources(
                pat1001, "Appointment", java.util.Map.of(), "https://emr.example.test/carlos/fhir/r4", "corr-m5-2");
        assertThat(appointments.getType()).isEqualTo(org.hl7.fhir.r4.model.Bundle.BundleType.SEARCHSET);
        assertThat(appointments.getTotal()).isZero();
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.readResource(pat1001, "Questionnaire", "q-ontario-ereferral-intake", "corr-m5-3")))
                .contains("\"Questionnaire\"").contains("Ontario eReferral");
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.searchResources(pat1001, "Questionnaire", java.util.Map.of(), "https://emr.example.test/carlos/fhir/r4", "corr-m5-4")))
                .contains("\"Questionnaire\"");
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.readResource(pat1001, "Organization",
                        io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper.LOCAL_ORGANIZATION_ID, "corr-m5-5")))
                .contains("\"Organization\"").contains("FAKE Ontario Clinic");
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.readResource(pat1001, "Location",
                        io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper.LOCAL_LOCATION_ID, "corr-m5-6")))
                .contains("\"Location\"").contains("Toronto");
        assertThat(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(
                rest.readResource(pat1001, "HealthcareService",
                        io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestResourceMapper.LOCAL_HEALTHCARE_SERVICE_ID, "corr-m5-7")))
                .contains("\"HealthcareService\"").contains("FAKE Ontario Clinic");
    }

    @ParameterizedTest(name = "referral {0}, task {1}")
    @CsvSource(nullValues = "null", value = {
            "active, requested", "active, rejected", "active, accepted", "null, null", "draft, requested",
            "on-hold, on-hold", "completed, completed", "booked, accepted", "revoked, cancelled"})
    @DisplayName("should give no appointment for a referral, whatever its status, because none was made")
    void shouldGiveNoAppointment_forAReferralWithoutOne(String status, String taskStatus) {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        EReferralRequest referral = new EReferralRequest();
        referral.setId(20L);
        referral.setFhirServiceRequestId("fake-sr-20");
        referral.setDemographicNo(1001);
        referral.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        referral.setStatus(status);
        referral.setTaskStatus(taskStatus);
        referral.setRevoked("revoked".equals(status));
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.findByFhirServiceRequestId("fake-sr-20")).thenReturn(Optional.of(referral));
        when(reqDao.searchActive(any(), anyInt(), anyInt())).thenReturn(List.of(referral));
        FhirR4RestService rest = new FhirR4RestService(referralPolicy(onAvail), mock(DemographicDao.class),
                mock(ProviderDao.class), mock(DocumentDao.class), reqDao, mock(EReferralCommunicationDao.class),
                mock(EReferralQuestionnaireResponseDao.class), sec, null);
        SmartAuthorizationService.SmartPrincipal token = new SmartAuthorizationService.SmartPrincipal(
                "g-appt", "smart-app", "999998", 1, 1001, null, null, "patient/Appointment.rs", null, "NATIVE_MFA");

        for (var criteria : List.of(
                java.util.Map.<String, String>of(),
                java.util.Map.of("patient", "Patient/1001"),
                java.util.Map.of("status", "booked"),
                java.util.Map.of("based-on", "ServiceRequest/fake-sr-20"))) {
            var found = rest.searchResources(
                    token, "Appointment", criteria, "https://emr.example.test/carlos/fhir/r4", "corr-appt");
            assertThat(found.getTotal()).as("total for %s", criteria).isZero();
            assertThat(found.getEntry()).as("entries for %s", criteria).isEmpty();
        }
        for (String id : List.of("appt-fake-sr-20", "fake-sr-20", "appt-fake-sr-unknown")) {
            assertThatThrownBy(() -> rest.readResource(token, "Appointment", id, "corr-appt"))
                    .isInstanceOf(SmartProtocolException.class)
                    .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        }
        // An empty answer must not replace the refusal to search another patient.
        assertThatThrownBy(() -> rest.searchResources(
                token, "Appointment", java.util.Map.of("patient", "2002"),
                "https://emr.example.test/carlos/fhir/r4", "corr-appt"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(403));
    }

    @Test
    void shouldFilterWorkqueuePerRowBy3903_stageOutboundComm_validateSettings_andWireRetryAdapters() throws Exception {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq(null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq(null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_admin.ereferral"), eq("w"), eq(null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2002"))).thenReturn(false);
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("2002"))).thenReturn(false);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnlyOrThrow(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilegeReadOnlyOrThrow(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);

        EReferralRequest rowAllowed = new EReferralRequest();
        rowAllowed.setId(1L);
        rowAllowed.setFhirServiceRequestId("fake-sr-1001");
        rowAllowed.setDemographicNo(1001);
        EReferralRequest rowRestricted = new EReferralRequest();
        rowRestricted.setId(2L);
        rowRestricted.setFhirServiceRequestId("fake-sr-2002");
        rowRestricted.setDemographicNo(2002);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.findForWorkqueue(null, false, null, null, 51)).thenReturn(List.of(rowAllowed, rowRestricted));
        when(reqDao.findByFhirServiceRequestId("fake-sr-1001")).thenReturn(Optional.of(rowAllowed));

        io.github.carlos_emr.carlos.utility.LoggedInInfo staff = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        Provider prov = new Provider();
        prov.setProviderNo("999998");
        staff.setLoggedInProvider(prov);

        // M2: ViewEReferralWorkqueueController filters out Patient 2002
        {
            MockHttpServletRequest wqReq = new MockHttpServletRequest("GET", "/carlos/ereferral/viewWorkqueue");
            wqReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse wqResp = new MockHttpServletResponse();

            var wqAction = new io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralWorkqueueController(
                    sec, onAvail, providerOf(reqDao), providerOf(mock(EReferralCommunicationDao.class)),
                    mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class), registered(CaseManagementManager.class));
            ViewEReferralWorkqueueForm form = new ViewEReferralWorkqueueForm();
            assertThat(wqAction.execute(wqReq, wqResp, form)).isEqualTo("success");
            @SuppressWarnings("unchecked")
            List<EReferralRequest> visible = (List<EReferralRequest>) wqReq.getAttribute("ereferralRequests");
            assertThat(visible).extracting(EReferralRequest::getFhirServiceRequestId)
                    .containsExactly("fake-sr-1001");

            when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2147483647"))).thenReturn(true);
            when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("2147483647"))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(any(), eq(Integer.MAX_VALUE))).thenReturn(true);
            form.setDemographicNo("2147483647");
            assertThat(wqAction.execute(wqReq, wqResp, form)).isEqualTo("success");
            verify(reqDao).findForWorkqueue(eq(Integer.MAX_VALUE), eq(false), org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.isNull(), anyInt());
            form.setDemographicNo("2147483648");
            wqAction.execute(wqReq, wqResp, form);
            assertThat(wqResp.getStatus()).isEqualTo(400);

            // M4: SendEReferralMessageController stages outbound EReferralMessageLog when directMessagingEnabled
            EReferralConfig cfg = new EReferralConfig();
            cfg.setId(1);
            cfg.setEnabled(true);
            cfg.setDirectMessagingEnabled(true);
            cfg.setPccgEndpointUrl("https://pccg.example.test/fhir/r4/$process-message");
            EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
            when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
            EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
            EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);

            MockHttpServletRequest sendReq = new MockHttpServletRequest("POST", "/carlos/ereferral/sendMessage");
            sendReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse sendResp = new MockHttpServletResponse();

            var sendAction = newController(io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController.class,
                    sec, onAvail, cfgDao, reqDao, commDao, msgLogDao, fixedClock);
            SendEReferralMessageForm sendActionForm = new SendEReferralMessageForm();
            sendActionForm.setServiceRequestId("fake-sr-1001");
            sendActionForm.setMessageText("FAKE clinician clarification");
            // The initial lookup succeeds, but a concurrent change wins before the lock.
            EReferralRequest concurrentRevocation = new EReferralRequest();
            concurrentRevocation.setRevoked(true);
            when(reqDao.findByFhirServiceRequestIdForUpdate("fake-sr-1001"))
                    .thenReturn(Optional.empty()).thenReturn(Optional.of(concurrentRevocation))
                    .thenReturn(Optional.of(rowAllowed));
            for (int attempt = 0; attempt < 2; attempt++) {
                var conflict = new MockHttpServletResponse();
                sendAction.execute(sendReq, conflict, sendActionForm);
                assertThat(conflict.getStatus()).isEqualTo(409);
                org.mockito.Mockito.verifyNoInteractions(commDao, msgLogDao);
            }
            sendAction.execute(sendReq, sendResp, sendActionForm);
            assertThat(sendResp.getStatus()).isEqualTo(303);
            verify(commDao).persist(any());
            verify(msgLogDao).persist(any(EReferralMessageLog.class));

            // M6: SaveEReferralSettingsController rejects invalid pccgEndpointUrl and allowedPartnerOrigins with 400
            MockHttpServletRequest saveReq = new MockHttpServletRequest("POST", "/carlos/admin/ereferral/saveSettings");
            saveReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse saveResp1 = new MockHttpServletResponse();

            var saveAction = new io.github.carlos_emr.carlos.integration.ereferral.web.SaveEReferralSettingsController(sec, onAvail, providerOf(cfgDao), providerOf(msgLogDao),
                    providerOf(mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralPartnerCredentialService.class)),
                    providerOf(new io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator()), registeredProvider(SmartAuditService.class), fixedClock, registered(PlatformTransactionManager.class));
            SaveEReferralSettingsForm saveActionForm = new SaveEReferralSettingsForm();
            saveActionForm.setPccgEndpointUrl("http://insecure.example.test/pccg");
            saveAction.execute(saveReq, saveResp1, saveActionForm);
            assertThat(saveResp1.getStatus()).isEqualTo(400);

            MockHttpServletResponse saveResp2 = new MockHttpServletResponse();
            saveActionForm.setPccgEndpointUrl("/gateway/pccg/v1");
            saveActionForm.setAllowedPartnerOrigins("https://127.0.0.1");
            saveAction.execute(saveReq, saveResp2, saveActionForm);
            assertThat(saveResp2.getStatus()).isEqualTo(400);
        }

        // M4: EReferralMaintenanceActiveSupplier fail-closed + EReferralRetryBootstrap BC zero-thread guard
        var maintSvc = mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService.class);
        when(maintSvc.isClinicalAccessBlocked()).thenReturn(true);
        var supplier = new io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralMaintenanceActiveSupplier(maintSvc);
        assertThat(supplier.getAsBoolean()).isTrue();
        when(maintSvc.isClinicalAccessBlocked()).thenThrow(new IllegalStateException("unavailable"));
        assertThat(supplier.getAsBoolean()).isTrue();

        SmartFeatureAvailability bcAvail = mock(SmartFeatureAvailability.class);
        when(bcAvail.isOntarioBillingRegion()).thenReturn(false);
        var bcBootstrap = new io.github.carlos_emr.carlos.integration.ereferral.schedule.EReferralRetryBootstrap(bcAvail);
        bcBootstrap.start();
        assertThat(bcBootstrap.isRunning()).isFalse();

        // M4: EReferralOutboundRetryDeliveryHandler delegates to EReferralOutboundTransport & blocks revoked
        var transport = mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setPccgEndpointUrl("https://pccg.example.test/fhir/r4/$process-message");
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        EReferralRequest revokedRow = new EReferralRequest();
        revokedRow.setId(9L);
        revokedRow.setFhirServiceRequestId("fake-sr-rev");
        revokedRow.setRevoked(true);
        when(reqDao.findByFhirServiceRequestId("fake-sr-rev")).thenReturn(Optional.of(revokedRow));

        var retryHandler = new EReferralOutboundRetryDeliveryHandler(
                transport, cfgDao, reqDao, mock(EReferralCommunicationDao.class),
                mock(EReferralDirectMessagingService.class));
        EReferralMessageLog revLog = new EReferralMessageLog();
        revLog.setMessageHeaderId("mh-rev-1");
        revLog.setEventCode("notify-update-process-request");
        revLog.setServiceRequestRef("fake-sr-rev");
        var revOutcome = retryHandler.attemptRedelivery(revLog);
        assertThat(revOutcome.delivered()).isFalse();
        assertThat(revOutcome.httpStatus()).isEqualTo(410);
        verify(transport, never()).redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any());
    }

    @Nested
    class ReconciliationRetry {
        private final EReferralOutboundTransport transport = mock(EReferralOutboundTransport.class);
        private final EReferralDirectMessagingService messaging = mock(EReferralDirectMessagingService.class);
        private final EReferralRequestDao requests = mock(EReferralRequestDao.class);
        private final EReferralConfig config = new EReferralConfig();
        private final EReferralRequest referral = new EReferralRequest();
        private final EReferralMessageLog notification = new EReferralMessageLog();
        private EReferralOutboundRetryDeliveryHandler handler;

        @BeforeEach
        void stageNotification() {
            config.setEnabled(true);
            config.setDirectMessagingEnabled(true);
            config.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
            config.setPccgEndpointUrl("https://pccg.example.test/fhir/r4/$process-message");
            EReferralConfigDao configs = mock(EReferralConfigDao.class);
            when(configs.findSingleton()).thenReturn(Optional.of(config));

            referral.setFhirServiceRequestId("fake-sr-reconciled");
            referral.setDemographicNo(1001);
            referral.setStatus("active");
            when(requests.findByFhirServiceRequestId(referral.getFhirServiceRequestId()))
                    .thenReturn(Optional.of(referral));

            notification.setMessageHeaderId("mh-rec-fake");
            notification.setEventCode(EReferralEventCode.NOTIFY_UPDATE_SERVICE_REQUEST.getCode());
            notification.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
            notification.setServiceRequestRef(referral.getFhirServiceRequestId());
            notification.setCorrelationId("corr-reconciliation");
            notification.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
            handler = new EReferralOutboundRetryDeliveryHandler(
                    transport, configs, requests, mock(EReferralCommunicationDao.class), messaging);
        }

        @Nested
        class ManualRequeue {
            private final EReferralMessageLogDao logs = mock(EReferralMessageLogDao.class);
            private final SmartAuditService audit = mock(SmartAuditService.class);
            private final EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                    new SmartFeatureAvailability(() -> "ON"), mock(EReferralConfigDao.class), logs, audit, fixedClock);

            @BeforeEach
            void deadLetterNotification() {
                notification.setId(87L);
                notification.setDeadLettered(true);
                notification.setOutcome(EReferralMessageLog.OUTCOME_DEAD_LETTER);
                when(logs.find(87L)).thenReturn(notification);
                when(logs.requeueDeadLetterIfCurrent(87L, "999998", LocalDateTime.now(fixedClock))).thenReturn(1);
                worker.setRequestDao(requests);
            }

            @ParameterizedTest
            @ValueSource(strings = {"rejected", "completed", "revoked", "entered-in-error", "data-correction-pending"})
            void shouldRefuseRequeue_whenLockedReferralSupersedesNotification(String status) {
                referral.setStatus(status);
                when(requests.findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId()))
                        .thenReturn(Optional.of(referral));

                assertRequeueRefused();
            }

            @Test
            void shouldRefuseRequeue_whenRevokedFlagIsSetDespiteActiveStatus() {
                referral.setRevoked(true);
                when(requests.findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId()))
                        .thenReturn(Optional.of(referral));

                assertRequeueRefused();
            }

            @Test
            void shouldRequireExactLockedParent_evenWhenUnlockedLookupWouldFindAnActiveReferral() {
                when(requests.findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId()))
                        .thenReturn(Optional.empty());

                assertRequeueRefused();
                verify(requests).findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId());
            }

            @Test
            void shouldRefuseRequeue_whenRequestDaoIsUnavailable() {
                worker.setRequestDao(null);

                assertRequeueRefused();
            }

            private void assertRequeueRefused() {
                assertThat(worker.requeueDeadLetterMessage(87L, "999998", "corr-requeue")).isFalse();
                verify(requests, never()).findByFhirServiceRequestId(any());
                verify(logs, never()).requeueDeadLetterIfCurrent(eq(87L), any(), any());
                verifyNoInteractions(audit);
            }

            @ParameterizedTest
            @ValueSource(strings = {"active", "on-hold"})
            void shouldRequeueCurrentReconciliation_whenLockedReferralIsOpen(String status) {
                referral.setStatus(status);
                assertRequeueAllowed();
            }

            @Test
            void shouldPreserveOrdinaryUpdateRequeue_whenHeaderIsNotForReconciliation() {
                notification.setMessageHeaderId("mh-update-fake");
                referral.setStatus("completed");
                assertRequeueAllowed();
            }

            private void assertRequeueAllowed() {
                when(requests.findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId()))
                        .thenReturn(Optional.of(referral));

                assertThat(worker.requeueDeadLetterMessage(87L, "999998", "corr-requeue")).isTrue();
                verify(requests).findByFhirServiceRequestIdForUpdate(referral.getFhirServiceRequestId());
                verify(audit).recordInTransaction(eq("999998"), eq(null), eq("EREFERRAL_ADMIN_REQUEUE"),
                        any(), eq(null), eq("REQUEUED"), eq("corr-requeue"), eq(null));
            }
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "/gateway/pccg", "http://partner.example.test/fhir",
                "//partner.example.test/fhir", "https:/bad", "https://", "https://partner.example.test/fhir?tenant=on",
                "https://partner.example.test/fhir#fragment", "https://user@partner.example.test/fhir",
                "https://partner.example.test:/fhir", "https://partner.example.test:0/fhir",
                "https://partner.example.test:65536/fhir"})
        void shouldSkipDirectRetry_whenEndpointIsMissingRelativeOrInvalid(String endpoint) {
            config.setPccgEndpointUrl(endpoint);

            var outcome = handler.attemptRedelivery(notification);

            assertThat(outcome.delivered()).isFalse();
            assertThat(outcome.errorCategory()).isEqualTo("PARTNER_ENDPOINT_UNCONFIGURED");
            verifyNoInteractions(transport, messaging);
        }

        @ParameterizedTest
        @ValueSource(strings = {"rejected", "completed", "entered-in-error", "data-correction-pending"})
        void shouldSkipReconciliation_whenLaterStatusSupersedesNotification(String status) {
            referral.setStatus(status);

            var outcome = handler.attemptRedelivery(notification);

            assertThat(outcome.delivered()).isFalse();
            assertThat(outcome.httpStatus()).isEqualTo(409);
            assertThat(outcome.errorCategory()).isEqualTo("RECONCILIATION_SUPERSEDED");
            verifyNoInteractions(transport);
        }

        @Test
        void shouldRejectReconciliation_whenSubjectCannotBeVerified() {
            when(messaging.verifiedReconciliationSubject(referral, config, notification.getMessageHeaderId())).thenThrow(
                    new EReferralMessageValidationException(
                            422, "invariant", "PATIENT_SUBJECT_MISMATCH", "Cannot verify reconciliation subject"));

            var outcome = handler.attemptRedelivery(notification);

            assertThat(outcome.delivered()).isFalse();
            assertThat(outcome.httpStatus()).isEqualTo(422);
            assertThat(outcome.errorCategory()).isEqualTo("PATIENT_SUBJECT_MISMATCH");
            verify(messaging).verifiedReconciliationSubject(referral, config, notification.getMessageHeaderId());
            verifyNoInteractions(transport);
        }

        @Test
        void shouldPreserveUnknownStatus_whenDeliveringReconciliation() {
            referral.setStatus("unknown");
            var subject = new Reference().setType("Patient");
            subject.getIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue("9991112222");
            when(messaging.verifiedReconciliationSubject(referral, config, notification.getMessageHeaderId()))
                    .thenReturn(subject);
            when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any())).thenReturn(
                    new EReferralOutboundTransport.DeliveryResult(true, 200, notification.getMessageHeaderId(),
                            notification.getCorrelationId(), null, null, false));

            var outcome = handler.attemptRedelivery(notification);

            assertThat(outcome.delivered()).isTrue();
            var sent = ArgumentCaptor.forClass(Bundle.class);
            verify(transport).redeliverViaDirectPartnerWithoutLogging(any(), any(), sent.capture(), any());
            var request = sent.getValue().getEntry().stream()
                    .map(Bundle.BundleEntryComponent::getResource)
                    .filter(ServiceRequest.class::isInstance)
                    .map(ServiceRequest.class::cast)
                    .findFirst().orElseThrow();
            assertThat(request.getStatus()).isEqualTo(ServiceRequest.ServiceRequestStatus.UNKNOWN);
            assertThat(request.getSubject().getIdentifier().getValue()).isEqualTo("9991112222");
        }
    }

    @Test
    void shouldIncrementRetryCountExactlyOncePerFailedSweep_withSharedMutableMessageLog() {
        // Phase C NEW-MAJOR-1: real EReferralRetryWorkerService -> EReferralOutboundRetryDeliveryHandler
        // -> EReferralOutboundTransport sharing ONE mutable EReferralMessageLog instance (L1 cache).
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);

        EReferralConfig cfg = new EReferralConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(3);
        cfg.setConnectTimeoutSeconds(5);
        cfg.setReadTimeoutSeconds(10);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        cfg.setPccgEndpointUrl("https://pccg.example.test/fhir/r4/$process-message");
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralRequest reqRow = new EReferralRequest();
        reqRow.setId(42L);
        reqRow.setFhirServiceRequestId("fake-sr-retry-single");
        reqRow.setDemographicNo(1001);
        reqRow.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        reqRow.setStatus("active");
        reqRow.setRevoked(false);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.findByFhirServiceRequestId("fake-sr-retry-single")).thenReturn(Optional.of(reqRow));

        LocalDateTime now = LocalDateTime.ofInstant(fixedClock.instant(), ZoneOffset.UTC);
        EReferralMessageLog sharedLog = new EReferralMessageLog();
        sharedLog.setId(88L);
        sharedLog.setMessageHeaderId("mh-single-inc-88");
        sharedLog.setEventCode("notify-update-process-request");
        sharedLog.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        sharedLog.setServiceRequestRef("fake-sr-retry-single");
        sharedLog.setCorrelationId("corr-single-inc");
        sharedLog.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        sharedLog.setRetryCount(0);
        sharedLog.setNextRetryAt(now.minusSeconds(5));

        EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);
        when(msgLogDao.findDueRetries(any(), anyInt())).thenReturn(List.of(sharedLog));
        when(msgLogDao.claimForDelivery(any(), any(), any())).thenReturn(1);
        when(msgLogDao.completeInFlightAttempt(any(), any(), anyInt(), anyInt(), any(),
                org.mockito.ArgumentMatchers.anyBoolean(), any(), any(), any())).thenReturn(1);
        when(msgLogDao.findOutbound("mh-single-inc-88")).thenReturn(Optional.of(sharedLog));

        var realTransport = new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport(
                onAvail, cfgDao, null, null, msgLogDao, null, fixedClock);
        realTransport.setPartnerHttpExecutor((endpoint, body, bearer, connSec, readSec) ->
                new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport.WireResponse(
                        503, "{\"resourceType\":\"OperationOutcome\"}"));

        var realHandler = new EReferralOutboundRetryDeliveryHandler(
                realTransport, cfgDao, reqDao, mock(EReferralCommunicationDao.class),
                mock(EReferralDirectMessagingService.class));
        var worker = new EReferralRetryWorkerService(onAvail, cfgDao, msgLogDao, null, fixedClock);
        worker.setRetryDeliveryHandler(realHandler);

        var fakeEndpoint = mock(io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint.class);
        when(fakeEndpoint.isHttps()).thenReturn(true);
        try (var mockedEndpoint = org.mockito.Mockito.mockStatic(
                io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint.class)) {
            mockedEndpoint.when(() -> io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint
                    .hasValidHttpsSyntax(cfg.getPccgEndpointUrl())).thenReturn(true);
            mockedEndpoint.when(() -> io.github.carlos_emr.carlos.utility.ValidatedHttpEndpoint.resolve(any(), any()))
                    .thenReturn(fakeEndpoint);

            // Sweep 1: real transport fails with 503 -> retryCount MUST advance 0 -> 1 (NOT 0 -> 2!), 60s first backoff
            var sweep1 = worker.processDueRetries();
            assertThat(sweep1.rescheduled()).isEqualTo(1);
            assertThat(sharedLog.getRetryCount()).isEqualTo(1);
            assertThat(sharedLog.isDeadLettered()).isFalse();
            assertThat(sharedLog.getNextRetryAt()).isEqualTo(now.plusSeconds(60));
            verify(msgLogDao, never()).findOutbound(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"https", "HTTPS", "hTtPs"})
    void shouldDeliverExactBoundOutboundCommunication_whenMultipleOutboundAndInboundMessagesExist(
            String scheme) throws Exception {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq(null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        EReferralConfig cfg = new EReferralConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setFhirBaseUrl("https://emr.example.test/carlos/fhir/r4");
        String partnerUrl = scheme + "://pccg.example.test/Partner/fhir/r4/$process-message";
        cfg.setPccgEndpointUrl(partnerUrl);
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralRequest reqRow = new EReferralRequest();
        reqRow.setId(55L);
        reqRow.setFhirServiceRequestId("fake-sr-multi-comm");
        reqRow.setDemographicNo(1001);
        reqRow.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        reqRow.setStatus("active");
        reqRow.setRevoked(false);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.findByFhirServiceRequestId("fake-sr-multi-comm")).thenReturn(Optional.of(reqRow));
        when(reqDao.findByFhirServiceRequestIdForUpdate("fake-sr-multi-comm")).thenReturn(Optional.of(reqRow));

        java.util.List<io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication> persistedComms =
                new java.util.ArrayList<>();
        java.util.List<EReferralMessageLog> persistedLogs = new java.util.ArrayList<>();
        EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
        org.mockito.Mockito.doAnswer(inv -> {
            var c = inv.getArgument(0, io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication.class);
            persistedComms.add(c);
            when(commDao.findByFhirCommunicationId(c.getFhirCommunicationId())).thenReturn(Optional.of(c));
            return null;
        }).when(commDao).persist(any());
        EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);
        org.mockito.Mockito.doAnswer(inv -> {
            persistedLogs.add(inv.getArgument(0, EReferralMessageLog.class));
            return null;
        }).when(msgLogDao).persist(any());

        io.github.carlos_emr.carlos.utility.LoggedInInfo staff = new io.github.carlos_emr.carlos.utility.LoggedInInfo();
        Provider prov = new Provider();
        prov.setProviderNo("999998");
        staff.setLoggedInProvider(prov);

        for (String bodyText : List.of("FAKE first outbound note", "FAKE second outbound note")) {
            MockHttpServletRequest sendReq = new MockHttpServletRequest("POST", "/carlos/ereferral/sendMessage");
            sendReq.getSession(true).setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
            MockHttpServletResponse sendResp = new MockHttpServletResponse();
            var sendAction = newController(io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessageController.class,
                    sec, onAvail, cfgDao, reqDao, commDao, msgLogDao, fixedClock);
            SendEReferralMessageForm form = new SendEReferralMessageForm();
            form.setServiceRequestId("fake-sr-multi-comm");
            form.setMessageText(bodyText);
            sendAction.execute(sendReq, sendResp, form);
            assertThat(sendResp.getStatus()).isEqualTo(303);
        }

        assertThat(persistedComms).hasSize(2);
        assertThat(persistedLogs).hasSize(2);
        assertThat(persistedLogs.get(0).getMessageHeaderId())
                .isEqualTo("mh-" + persistedComms.get(0).getFhirCommunicationId());
        assertThat(persistedLogs.get(1).getMessageHeaderId())
                .isEqualTo("mh-" + persistedComms.get(1).getFhirCommunicationId());

        // Interleave a newer INBOUND communication on the same referral
        var inbound = new io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication();
        inbound.setFhirCommunicationId("comm-inbound-latest");
        inbound.setEreferralRequestId(55L);
        inbound.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
        inbound.setMessageText("FAKE inbound partner reply");
        persistedComms.add(inbound);
        when(commDao.findByEReferralRequestId(55L)).thenReturn(persistedComms);

        java.util.List<String> sentPayloads = new java.util.ArrayList<>();
        var transport = mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport.class);
        when(transport.redeliverViaDirectPartnerWithoutLogging(eq(partnerUrl), any(), any(), any())).thenAnswer(inv -> {
            org.hl7.fhir.r4.model.Bundle b = inv.getArgument(2);
            sentPayloads.add(io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder.encode(b));
            return new io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport.DeliveryResult(
                    true, 200, "mh-ok", "corr", null, null, false);
        });

        var handler = new EReferralOutboundRetryDeliveryHandler(
                transport, cfgDao, reqDao, commDao, mock(EReferralDirectMessagingService.class));

        assertThat(handler.attemptRedelivery(persistedLogs.get(0)).delivered()).isTrue();
        assertThat(handler.attemptRedelivery(persistedLogs.get(1)).delivered()).isTrue();
        assertThat(sentPayloads).hasSize(2).allSatisfy(payload -> assertThat(payload)
                .contains("ServiceRequest/fake-sr-multi-comm").doesNotContain("Patient/1001"));
        assertThat(sentPayloads.get(0))
                .contains("FAKE first outbound note")
                .doesNotContain("FAKE second outbound note")
                .doesNotContain("FAKE inbound partner reply");
        assertThat(sentPayloads.get(1))
                .contains("FAKE second outbound note")
                .doesNotContain("FAKE first outbound note")
                .doesNotContain("FAKE inbound partner reply");

        // Legacy untagged messageHeaderId skips INBOUND communications and uses only OUTBOUND
        EReferralMessageLog legacyLog = new EReferralMessageLog();
        legacyLog.setMessageHeaderId("mh-legacy-untagged");
        legacyLog.setEventCode(EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER.getCode());
        legacyLog.setServiceRequestRef("fake-sr-multi-comm");
        legacyLog.setCorrelationId("corr-legacy");
        assertThat(handler.attemptRedelivery(legacyLog).delivered()).isTrue();
        assertThat(sentPayloads.get(2))
                .contains("FAKE second outbound note")
                .doesNotContain("FAKE inbound partner reply");
    }

    @Test
    void shouldKeepExactPlacerValue_whenSearchingAcrossChartsWithLaunchContext() {
        var requests = mock(EReferralRequestDao.class);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq((String) null))).thenReturn(true);
        var rest = new FhirR4RestService(referralPolicy(new SmartFeatureAvailability(() -> "ON")),
                mock(DemographicDao.class), null, null, requests, null, null, security, null);
        var user = new SmartAuthorizationService.SmartPrincipal(
                "g-user", "smart-app", "999998", 1, 1001, null, null,
                "user/ServiceRequest.rs", null, "NATIVE_MFA");
        String base = "https://emr.example.test/carlos/fhir/r4";
        Map<String, String> tokens = Map.of("RX/1", "RX/1", "Café 1/2", "Café 1/2",
                "|order:3", "order:3", "RX\\|4\\,5", "RX|4,5");
        tokens.forEach((token, value) -> {
            rest.searchResources(user, "ServiceRequest", Map.of("identifier", token), base, "exact-referral");
            verify(requests).searchActive(
                    eq(new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of(value))),
                    eq(0), anyInt());
        });
        for (String token : List.of("urn:clinic|", "urn:clinic|RX/1", "|", "a|b|c", "a,,b")) {
            assertThatThrownBy(() -> rest.searchResources(user, "ServiceRequest",
                    Map.of("identifier", token), base, "invalid-referral"))
                    .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));
        }
    }

    @Test
    void shouldPreserveSearchFiltersInPaginationLinks_andApplyDaoPredicatesBeforeLimit() throws Exception {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq((String) null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_con"), eq("r"), any())).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        EReferralRequest olderMatch1 = new EReferralRequest();
        olderMatch1.setId(121L);
        olderMatch1.setFhirServiceRequestId("fake-sr-old-121");
        olderMatch1.setPlacerIdentifier("EXT-OLD-150");
        olderMatch1.setDemographicNo(1001);
        olderMatch1.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        olderMatch1.setStatus("active");
        olderMatch1.setRevoked(false);

        EReferralRequest olderMatch2 = new EReferralRequest();
        olderMatch2.setId(122L);
        olderMatch2.setFhirServiceRequestId("fake-sr-old-122");
        olderMatch2.setPlacerIdentifier("EXT-OLD-150");
        olderMatch2.setDemographicNo(1001);
        olderMatch2.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        olderMatch2.setStatus("active");
        olderMatch2.setRevoked(false);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.countActive(argThat(FhirR4RestAndRetryUnitTest::asksForTheOldReferral))).thenReturn(125L);
        when(reqDao.searchActive(argThat(FhirR4RestAndRetryUnitTest::asksForTheOldReferral), eq(120), eq(2)))
                .thenReturn(List.of(olderMatch1, olderMatch2));

        DemographicDao patients = mock(DemographicDao.class);
        Demographic chart = new Demographic();
        chart.setDemographicNo(1001);
        when(patients.getDemographicById(1001)).thenReturn(chart);
        FhirR4RestService rest = new FhirR4RestService(
                referralPolicy(onAvail), patients, mock(ProviderDao.class), mock(DocumentDao.class),
                reqDao, mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(rest);

        SmartAuthorizationService.SmartPrincipal userToken = new SmartAuthorizationService.SmartPrincipal(
                "g-user", "smart-app", "999998", 1, null, null, null,
                "user/ServiceRequest.rs", null, "NATIVE_MFA");

        // POST /ServiceRequest/_search with filters and offset past 100 rows
        MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/carlos/fhir/r4/ServiceRequest/_search");
        postReq.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        postReq.setScheme("https");
        postReq.setServerName("emr.example.test");
        postReq.setServerPort(443);
        postReq.setContextPath("/carlos");
        postReq.setContentType("application/x-www-form-urlencoded");
        postReq.setParameter("patient", "Patient/1001");
        postReq.setParameter("status", "active");
        postReq.setParameter("identifier", "urn:fake|EXT-OLD-150");
        postReq.setParameter("_count", "2");
        postReq.setParameter("_offset", "120");
        MockHttpServletResponse postResp = new MockHttpServletResponse();
        dispatcher.handle(postReq, postResp, userToken, "/ServiceRequest/_search", "corr-page-1");
        assertThat(postResp.getStatus()).isEqualTo(200);

        String body = postResp.getContentAsString();
        assertThat(body)
                .contains("\"total\": 125")
                .contains("fake-sr-old-121")
                .contains("fake-sr-old-122")
                .contains("/ServiceRequest/_search")
                .doesNotContain("identifier=urn%3Afake%7CEXT-OLD-150");

        // GET /ServiceRequest preserves filter pagination links when query parameters are in URL
        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/ServiceRequest");
        getReq.setAttribute(
                io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR,
                "https://emr.example.test/carlos/fhir/r4");
        getReq.setScheme("https");
        getReq.setServerName("emr.example.test");
        getReq.setServerPort(443);
        getReq.setContextPath("/carlos");
        getReq.setParameter("patient", "Patient/1001");
        getReq.setParameter("status", "active");
        getReq.setParameter("identifier", "urn:fake|EXT-OLD-150");
        getReq.setParameter("_count", "2");
        getReq.setParameter("_offset", "120");
        MockHttpServletResponse getResp = new MockHttpServletResponse();
        dispatcher.handle(getReq, getResp, userToken, "/ServiceRequest", "corr-page-2");
        assertThat(getResp.getStatus()).isEqualTo(200);
        assertThat(getResp.getContentAsString())
                .contains("identifier=urn%3Afake%7CEXT-OLD-150&patient=Patient%2F1001&status=active&_count=2&_offset=120")
                .contains("identifier=urn%3Afake%7CEXT-OLD-150&patient=Patient%2F1001&status=active&_count=2&_offset=122");

        verify(reqDao, org.mockito.Mockito.times(2))
                .countActive(argThat(FhirR4RestAndRetryUnitTest::asksForTheOldReferral));
        verify(reqDao, org.mockito.Mockito.times(2))
                .searchActive(argThat(FhirR4RestAndRetryUnitTest::asksForTheOldReferral), eq(120), eq(2));
        verify(reqDao, never()).findByDemographicNo(anyInt(), anyInt());
    }

    private static boolean asksForTheOldReferral(EReferralRequestCriteria wanted) {
        // "active" stands for every stored word that has no status of its own, and for none.
        return wanted != null && Integer.valueOf(1001).equals(wanted.demographicNo())
                && wanted.status().others() && wanted.status().blank() && !wanted.status().words().contains("active")
                && wanted.taskStatus() == null && wanted.workflowKinds() == null
                && Set.of("EXT-OLD-150").equals(wanted.identifiers());
    }

    @Test
    @DisplayName("should still clean up expired SMART authorizations and launch contexts when direct messaging is disabled")
    void shouldCleanupExpiredSmartRows_evenWhenDirectMessagingIsDisabled() {
        SmartFeatureAvailability onAvail = mock(SmartFeatureAvailability.class);
        when(onAvail.isOntarioBillingRegion()).thenReturn(true);

        EReferralConfig cfg = new EReferralConfig();
        cfg.setId(1);
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(false);
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);
        var authDao = mock(io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao.class);
        var launchDao = mock(io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao.class);

        EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                onAvail, cfgDao, msgLogDao, null, fixedClock);
        var expiry = new SmartExpiryService(mock(SmartJtiReplayDao.class), launchDao, authDao,
                mock(CdsImportMaintenanceService.class), Clock.systemUTC());
        expiry.removeExpired();

        assertThat(worker.processDueRetries().processed()).isZero();
        verify(launchDao).deleteExpiredBeforeBatch(any(), anyInt());
        verify(authDao).deleteExpiredBeforeBatch(any(), anyInt());
        verify(msgLogDao, never()).findDueRetries(any(), anyInt());
    }

    private static FhirR4ResourcePolicy referralPolicy(SmartFeatureAvailability availability) {
        EReferralConfigDao dao = mock(EReferralConfigDao.class);
        EReferralConfig config = new EReferralConfig();
        config.setEnabled(true);
        when(dao.findSingleton()).thenReturn(Optional.of(config));
        return new FhirR4ResourcePolicy(availability, dao);
    }
}
