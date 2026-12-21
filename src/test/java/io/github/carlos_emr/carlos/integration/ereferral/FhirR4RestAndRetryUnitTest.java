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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.ereferral.fhir.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.schedule.EReferralRetryScheduler;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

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
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);

        FhirR4RestService restService = new FhirR4RestService(
                onAvail, demoDao, provDao, mock(DocumentDao.class),
                reqDao, mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                sec, null);
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(restService);

        // Patient-scoped token bound to Patient A (1001)
        SmartAuthorizationService.SmartPrincipal patientAToken = new SmartAuthorizationService.SmartPrincipal(
                "g-1", "smart-app", "999998", 1, 1001, null, null,
                "patient/Patient.rs patient/ServiceRequest.rs", null, "NATIVE_MFA");

        // 1. POST /Patient/_search with Ontario HCN in form body succeeds
        assertThat(dispatcher.handles("/Patient/_search", "POST")).isTrue();
        MockHttpServletRequest postSearch = new MockHttpServletRequest("POST", "/carlos/fhir/r4/Patient/_search");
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

        // 2. Cross-patient isolation: Patient A token MUST NOT read Patient B (2002)
        MockHttpServletRequest crossRead = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/2002");
        assertThatThrownBy(() -> dispatcher.handle(
                crossRead, new MockHttpServletResponse(), patientAToken, "/Patient/2002", "corr-2"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessageContaining("another patient");

        // 3. Revoked ServiceRequest returns HTTP 410 Gone with zero PHI
        MockHttpServletRequest revokedRead = new MockHttpServletRequest("GET", "/carlos/fhir/r4/ServiceRequest/fake-sr-revoked");
        assertThatThrownBy(() -> dispatcher.handle(
                revokedRead, new MockHttpServletResponse(), patientAToken, "/ServiceRequest/fake-sr-revoked", "corr-3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(410));

        // 4. POST _search rejects non-form-urlencoded Content-Type with 415
        MockHttpServletRequest badCt = new MockHttpServletRequest("POST", "/carlos/fhir/r4/ServiceRequest/_search");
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
        SmartPlatformConfigDao bcCfgDao = mock(SmartPlatformConfigDao.class);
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
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(2);
        SmartPlatformConfigDao onCfgDao = mock(SmartPlatformConfigDao.class);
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
        verify(audit).record(eq("retry-worker"), eq(null), eq("EREFERRAL_DEAD_LETTER_ALERT"),
                any(), eq(null), eq("DEAD_LETTER"), eq("corr-retry-77"), eq("UPSTREAM_503"));

        // Manual admin requeue clears dead-letter flag
        assertThat(worker.requeueDeadLetterMessage(77L, "999998", "corr-requeue")).isTrue();
        assertThat(pending.isDeadLettered()).isFalse();
        assertThat(pending.getRetryCount()).isZero();
        assertThat(pending.getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_RETRY_PENDING);
    }
}
