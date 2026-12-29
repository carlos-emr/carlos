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
package io.github.carlos_emr.carlos.integration.ereferral.service;

import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsult2Action;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralRetryWorkerService;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcPatientPopulationContext;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.web.ConvertEConsultToReferral2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.ReconcileEReferralCorrection2Action;
import io.github.carlos_emr.carlos.integration.ereferral.web.SendEReferralMessage2Action;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.launch.web.EConsultResume2Action;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ServletActionContext;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.SimpleTransactionStatus;

/**
 * Adversarial multi-agent security remediation tests for PR #7562 covering eReferral retry
 * timestamps/locking, outbound transport cancellation, SDC depth/label enforcement, atomic
 * clinician mutators, and Ontario-only contextual launch isolation.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("PR #7562 — Adversarial eReferral, SDC & Contextual Launch Remediations")
class Pr7562EReferralRemediationUnitTest {

    private static final Instant START = Instant.parse("2026-12-27T05:00:00Z");

    @AfterEach
    void clearStrutsContext() {
        ActionContext.clear();
    }

    @Test
    void shouldUseFreshPerEntryTimestampsAndForUpdateLock_onRetryWorkerSweepAndRequeue() {
        AtomicReference<Instant> clockRef = new AtomicReference<>(START);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return clockRef.get();
            }
        };

        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(5);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralMessageLog e1 = new EReferralMessageLog();
        e1.setId(1L);
        e1.setMessageHeaderId("FAKE-mh-1");
        e1.setEventCode("add-service-request");
        e1.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        e1.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        e1.setRetryCount(0);

        EReferralMessageLog e2 = new EReferralMessageLog();
        e2.setId(2L);
        e2.setMessageHeaderId("FAKE-mh-2");
        e2.setEventCode("add-service-request");
        e2.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        e2.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        e2.setRetryCount(0);

        List<LocalDateTime> claimedLeases = new ArrayList<>();
        EReferralMessageLogDao msgDao = mock(EReferralMessageLogDao.class);
        when(msgDao.findDueRetries(any(), anyInt())).thenReturn(List.of(e1, e2));
        when(msgDao.claimForDelivery(any(), any(), any())).thenAnswer(inv -> {
            claimedLeases.add(inv.getArgument(2));
            return 1;
        });
        when(msgDao.completeInFlightAttempt(any(), any(), anyInt(), anyInt(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(1);

        EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                new SmartFeatureAvailability(() -> "ON"), cfgDao, msgDao, mock(SmartAuditService.class), mutableClock);
        worker.setRetryDeliveryHandler(entry -> {
            // Simulate a 45-second outbound HTTP call per entry.
            clockRef.set(clockRef.get().plusSeconds(45));
            return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 503, "UPSTREAM_503");
        });

        var summary = worker.processDueRetries();
        assertThat(summary.rescheduled()).isEqualTo(2);
        // M-1: Entry 2 got a later lease than Entry 1, and each nextRetryAt is measured from completion time!
        assertThat(claimedLeases).hasSize(2);
        assertThat(claimedLeases.get(1)).isAfter(claimedLeases.get(0));
        assertThat(e1.getNextRetryAt()).isEqualTo(LocalDateTime.ofInstant(START.plusSeconds(45 + 60), ZoneOffset.UTC));
        assertThat(e2.getNextRetryAt()).isEqualTo(LocalDateTime.ofInstant(START.plusSeconds(90 + 60), ZoneOffset.UTC));

        // M-11a: requeueDeadLetterMessage acquires FOR UPDATE row lock on parent request.
        EReferralMessageLog dead = new EReferralMessageLog();
        dead.setId(9L);
        dead.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        dead.setDeadLettered(true);
        dead.setServiceRequestRef("FAKE-sr-requeue");
        dead.setEventCode("add-service-request");
        when(msgDao.find(9L)).thenReturn(dead);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest revokedParent = new EReferralRequest();
        revokedParent.setRevoked(true);
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-requeue")).thenReturn(Optional.of(revokedParent));
        worker.setRequestDao(reqDao);

        assertThat(worker.requeueDeadLetterMessage(9L, "999998", "corr-rq")).isFalse();
        verify(reqDao).findByFhirServiceRequestIdForUpdate("FAKE-sr-requeue");
    }

    @Test
    void shouldCoverDeliveredNonRetryable4xxHandlerThrowAndMaintenancePaths_onRetryWorker() {
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setMaxRetryAttempts(5);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralMessageLog okEntry = new EReferralMessageLog();
        okEntry.setId(11L);
        okEntry.setMessageHeaderId("FAKE-mh-ok");
        okEntry.setEventCode("add-service-request");
        okEntry.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        okEntry.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        okEntry.setRetryCount(0);

        EReferralMessageLog bad400 = new EReferralMessageLog();
        bad400.setId(12L);
        bad400.setMessageHeaderId("FAKE-mh-400");
        bad400.setEventCode("add-service-request");
        bad400.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        bad400.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        bad400.setRetryCount(0);

        EReferralMessageLog rate429 = new EReferralMessageLog();
        rate429.setId(13L);
        rate429.setMessageHeaderId("FAKE-mh-429");
        rate429.setEventCode("add-service-request");
        rate429.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        rate429.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        rate429.setRetryCount(0);

        EReferralMessageLog throwing = new EReferralMessageLog();
        throwing.setId(14L);
        throwing.setMessageHeaderId("FAKE-mh-throw");
        throwing.setEventCode("add-service-request");
        throwing.setDirection(EReferralMessageLog.DIRECTION_OUTBOUND);
        throwing.setOutcome(EReferralMessageLog.OUTCOME_RETRY_PENDING);
        throwing.setRetryCount(0);

        EReferralMessageLog contended = new EReferralMessageLog();
        contended.setId(15L);

        EReferralMessageLogDao msgDao = mock(EReferralMessageLogDao.class);
        when(msgDao.findDueRetries(any(), anyInt()))
                .thenReturn(List.of(okEntry, bad400, rate429, throwing, contended));
        when(msgDao.claimForDelivery(eq(11L), any(), any())).thenReturn(1);
        when(msgDao.claimForDelivery(eq(12L), any(), any())).thenReturn(1);
        when(msgDao.claimForDelivery(eq(13L), any(), any())).thenReturn(1);
        when(msgDao.claimForDelivery(eq(14L), any(), any())).thenReturn(1);
        when(msgDao.claimForDelivery(eq(15L), any(), any())).thenReturn(0);
        when(msgDao.completeInFlightAttempt(any(), any(), anyInt(), anyInt(), any(), anyBoolean(), any(), any(), any()))
                .thenReturn(1);

        PlatformTransactionManager txMgr = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };

        EReferralRetryWorkerService worker = new EReferralRetryWorkerService(
                new SmartFeatureAvailability(() -> "ON"), cfgDao, msgDao, mock(SmartAuditService.class),
                Clock.fixed(START, ZoneOffset.UTC));
        worker.setTransactionManager(txMgr);
        worker.setMaintenanceActiveSupplier(() -> true);
        assertThat(worker.processDueRetries().processed()).isZero();

        worker.setMaintenanceActiveSupplier(() -> false);
        worker.setRetryDeliveryHandler(entry -> {
            if (Long.valueOf(11L).equals(entry.getId())) {
                return new EReferralRetryWorkerService.RetryAttemptOutcome(true, 200, null);
            }
            if (Long.valueOf(12L).equals(entry.getId())) {
                return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 400, "CLIENT_400");
            }
            if (Long.valueOf(13L).equals(entry.getId())) {
                return new EReferralRetryWorkerService.RetryAttemptOutcome(false, 429, "THROTTLED_429");
            }
            throw new IllegalStateException("FAKE transport failure");
        });

        var summary = worker.processDueRetries();
        assertThat(summary.processed()).isEqualTo(4);
        assertThat(summary.delivered()).isEqualTo(1);
        assertThat(summary.deadLettered()).isEqualTo(1);
        assertThat(summary.rescheduled()).isEqualTo(2);
    }

    @Test
    void shouldCancelHttpRequestOnOversizedOrExpiredDeadline_onOutboundTransportRead() throws Exception {
        // M-7: >1 MiB partner response cancels HttpPost and throws IOException.
        HttpPost oversizedPost = mock(HttpPost.class);
        HttpEntity oversizedEntity = mock(HttpEntity.class);
        when(oversizedEntity.getContent()).thenReturn(new ByteArrayInputStream(new byte[(1024 * 1024) + 16]));
        long futureDeadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(60);

        assertThatThrownBy(() -> EReferralOutboundTransport.readBoundedResponse(
                oversizedEntity, oversizedPost, futureDeadline))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("1 MiB");
        verify(oversizedPost).cancel();

        // M-7: Expired total wall-clock deadline cancels HttpPost and throws IOException.
        HttpPost expiredPost = mock(HttpPost.class);
        HttpEntity smallEntity = mock(HttpEntity.class);
        when(smallEntity.getContent()).thenReturn(new ByteArrayInputStream("{}".getBytes()));
        long pastDeadline = System.nanoTime() - 1L;

        assertThatThrownBy(() -> EReferralOutboundTransport.readBoundedResponse(
                smallEntity, expiredPost, pastDeadline))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("deadline");
        verify(expiredPost).cancel();
    }

    @Test
    void shouldRejectExcessiveNestingDepthAndUnsafeUnansweredLabels_onSdcQuestionnaireService() {
        SdcQuestionnaireService sdc = new SdcQuestionnaireService();

        // M-11b: Nesting deeper than 16 levels fails closed with 422 SDC_DEPTH_LIMIT_EXCEEDED.
        QuestionnaireResponse deepQr = new QuestionnaireResponse();
        deepQr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        QuestionnaireResponse.QuestionnaireResponseItemComponent curr = deepQr.addItem().setLinkId("l0").setText("L0");
        for (int i = 1; i <= 18; i++) {
            curr = curr.addItem().setLinkId("l" + i).setText("L" + i);
        }
        curr.addAnswer().setValue(new StringType("FAKE deep answer"));

        assertThatThrownBy(() -> sdc.extractAnswers(deepQr))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> {
                    EReferralMessageValidationException ve = (EReferralMessageValidationException) ex;
                    assertThat(ve.getHttpStatus()).isEqualTo(422);
                    assertThat(ve.getErrorCategory()).isEqualTo("SDC_DEPTH_LIMIT_EXCEEDED");
                });
        assertThatThrownBy(() -> sdc.renderSafeNarrative(deepQr, null, Locale.CANADA))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getErrorCategory())
                        .isEqualTo("SDC_DEPTH_LIMIT_EXCEEDED"));

        // M-11b: Deep Questionnaire also fails closed during populate().
        Questionnaire deepQ = new Questionnaire();
        deepQ.setUrl("https://example.test/q");
        Questionnaire.QuestionnaireItemComponent qCurr = deepQ.addItem().setLinkId("q0").setText("Q0");
        for (int i = 1; i <= 18; i++) {
            qCurr = qCurr.addItem().setLinkId("q" + i).setText("Q" + i);
        }
        SdcPatientPopulationContext ctx = new SdcPatientPopulationContext(
                1001, "FAKE-First", "FAKE-Last", "9991112222", null, "M", List.of(), List.of(), List.of());
        assertThatThrownBy(() -> sdc.populate(deepQ, ctx, Locale.CANADA))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getErrorCategory())
                        .isEqualTo("SDC_DEPTH_LIMIT_EXCEEDED"));

        // M-11b: Unanswered item carrying XSS markup in label is rejected by extractAnswers().
        QuestionnaireResponse unsafeLabelQr = new QuestionnaireResponse();
        unsafeLabelQr.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        unsafeLabelQr.addItem().setLinkId("grp").setText("<script>alert(1)</script>");
        assertThatThrownBy(() -> sdc.extractAnswers(unsafeLabelQr))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getErrorCategory())
                        .isEqualTo("UNSAFE_SDC_NARRATIVE_CONTENT"));
    }

    @Test
    void shouldLockTransactionallyAndRequireHttpsPartnerEndpoint_onClinicianEReferralMutators() throws Exception {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo clinician = fakeClinician(42, "999998");
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "w", null)).thenReturn(true);
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "w", "1001")).thenReturn(true);
        when(sec.hasPrivilege(clinician, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(clinician, 1001)).thenReturn(true);

        EReferralRequest reqRow = new EReferralRequest();
        reqRow.setId(10L);
        reqRow.setFhirServiceRequestId("FAKE-sr-mut");
        reqRow.setDemographicNo(1001);
        reqRow.setStatus("active");
        reqRow.setRevoked(false);
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-mut")).thenReturn(Optional.of(reqRow));
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-mut")).thenReturn(Optional.of(reqRow));
        when(reqDao.convertToReferralIfActive(eq("FAKE-sr-mut"), eq("999998"), any())).thenReturn(1);
        when(reqDao.reconcileCorrectionIfActive(eq("FAKE-sr-mut"), eq("999998"), any())).thenReturn(1);

        // Non-https relative path in pccgEndpointUrl MUST NOT stage dead-letter-bound outbound messages (M-11d).
        EReferralConfig relativeCfg = new EReferralConfig();
        relativeCfg.setEnabled(true);
        relativeCfg.setDirectMessagingEnabled(true);
        relativeCfg.setPccgEndpointUrl("/fhir/r4/$process-message");
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(relativeCfg));
        EReferralMessageLogDao msgLogDao = mock(EReferralMessageLogDao.class);

        AtomicInteger txCommits = new AtomicInteger(0);
        PlatformTransactionManager txMgr = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                txCommits.incrementAndGet();
            }

            @Override
            public void rollback(TransactionStatus status) {
            }
        };

        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        Clock clock = Clock.fixed(START, ZoneOffset.UTC);

        var proxy = new ProxyFactory(new EReferralWorkflowService(
                reqDao, cfgDao, msgLogDao, mock(SmartAuditService.class), clock));
        proxy.addAdvice(new TransactionInterceptor(txMgr, new AnnotationTransactionAttributeSource()));
        EReferralWorkflowService workflow = (EReferralWorkflowService) proxy.getProxy();

        MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/carlos/ereferral/convert");
        postReq.setContextPath("/carlos");
        postReq.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);

        ActionContext.of().bind();
        ServletActionContext.setRequest(postReq);
        try {
            // The local conversion is recorded, but no delivery can be queued for a relative route.
            MockHttpServletResponse r1 = new MockHttpServletResponse();
            ServletActionContext.setResponse(r1);
            ConvertEConsultToReferral2Action conv = new ConvertEConsultToReferral2Action(
                    sec, onAvail, reqDao, workflow);
            conv.setServiceRequestId("FAKE-sr-mut");
            conv.execute();
            assertThat(r1.getStatus()).isEqualTo(303);
            assertThat(txCommits.get()).isEqualTo(1);
            verify(reqDao).findByFhirServiceRequestIdForUpdate("FAKE-sr-mut");
            var history = ArgumentCaptor.forClass(EReferralMessageLog.class);
            verify(msgLogDao).persist(history.capture());
            assertThat(history.getValue().getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_CANCELLED);
            assertThat(history.getValue().getSourceEndpoint()).isEmpty();
            assertThat(history.getValue().getNextRetryAt()).isNull();
            org.mockito.Mockito.clearInvocations(msgLogDao);

            // ReconcileEReferralCorrection2Action runs locked TX and skips staging for non-https URL.
            MockHttpServletResponse r2 = new MockHttpServletResponse();
            ServletActionContext.setResponse(r2);
            ReconcileEReferralCorrection2Action rec = new ReconcileEReferralCorrection2Action(sec, onAvail, reqDao,
                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService.class),
                    null, workflow);
            reqRow.beginCorrectionReview();
            reqRow.setPayloadJson("""
                    {"resourceType":"Bundle","type":"message","entry":[
                      {"resource":{"resourceType":"MessageHeader","id":"FAKE-source-message",
                        "eventCoding":{"code":"notify-data-correction"}}},
                      {"resource":{"resourceType":"ServiceRequest","id":"FAKE-sr-mut","status":"active","intent":"order"}}
                    ]}
                    """);
            rec.setServiceRequestId("FAKE-sr-mut");
            rec.setCorrectionVersion(EReferralWorkflowService.pendingReview(reqRow).orElseThrow().version());
            rec.execute();
            assertThat(r2.getStatus()).isEqualTo(303);
            assertThat(txCommits.get()).isEqualTo(2);
            verify(reqDao, times(2)).findByFhirServiceRequestIdForUpdate("FAKE-sr-mut");
            verify(msgLogDao, never()).persist(any());

            // No local send receipt or outgoing row when the direct route is unavailable.
            MockHttpServletResponse r3 = new MockHttpServletResponse();
            ServletActionContext.setResponse(r3);
            EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
            SendEReferralMessage2Action send = new SendEReferralMessage2Action(
                    sec, onAvail, cfgDao, reqDao, commDao, msgLogDao, clock);
            send.setTransactionManager(txMgr);
            send.setServiceRequestId("FAKE-sr-mut");
            send.setMessageText("FAKE clinician message");
            send.execute();
            assertThat(r3.getStatus()).isEqualTo(409);
            verify(commDao, never()).persist(any());
            verify(msgLogDao, never()).persist(any());

            // With an https:// partner URL, staging proceeds atomically inside the locked TX.
            relativeCfg.setPccgEndpointUrl("https://partner.example.test/fhir/r4/$process-message");
            MockHttpServletResponse r4 = new MockHttpServletResponse();
            ServletActionContext.setResponse(r4);
            conv.execute();
            assertThat(r4.getStatus()).isEqualTo(303);
            verify(msgLogDao).persist(history.capture());
            assertThat(history.getValue().getOutcome()).isEqualTo(EReferralMessageLog.OUTCOME_RETRY_PENDING);
            assertThat(history.getValue().getSourceEndpoint()).isEqualTo(relativeCfg.getPccgEndpointUrl());
            assertThat(history.getValue().getNextRetryAt()).isNotNull();
        } finally {
            ActionContext.clear();
        }
    }

    @Test
    void shouldRejectWorkflowChangesWhenTheLockedReferralNoLongerMatchesTheAuthorizedChart() {
        EReferralRequestDao requests = mock(EReferralRequestDao.class);
        EReferralConfigDao config = mock(EReferralConfigDao.class);
        EReferralMessageLogDao messages = mock(EReferralMessageLogDao.class);
        SmartAuditService audit = mock(SmartAuditService.class);
        var workflow = new EReferralWorkflowService(requests, config, messages, audit, Clock.fixed(START, ZoneOffset.UTC));
        var original = new EReferralRequest();
        original.setFhirServiceRequestId("FAKE-sr-mut");
        original.setId(10L);
        original.setDemographicNo(1001);
        var locked = new EReferralRequest();
        locked.setFhirServiceRequestId(original.getFhirServiceRequestId());
        locked.setId(original.getId());
        locked.setDemographicNo(2002);
        when(requests.findByFhirServiceRequestIdForUpdate("FAKE-sr-mut")).thenReturn(Optional.of(locked));

        assertThat(workflow.convertToReferral(original, "999998")).isFalse();
        assertThat(workflow.reconcileCorrection(original, "999998", "FAKE-version")).isFalse();
        verify(requests, never()).convertToReferralIfActive(any(), any(), any());
        verify(requests, never()).reconcileCorrectionIfActive(any(), any(), any());
        verifyNoInteractions(config, messages, audit);
    }

    @Test
    void shouldReturn404WithoutTouchingContextualLaunchOutsideOntario_onEConsultActions() throws Exception {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo clinician = fakeClinician(42, "999998");
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", null)).thenReturn(true);
        ContextualLaunchService launch = mock(ContextualLaunchService.class);
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/econsult");
        req.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        MockHttpServletResponse resp1 = new MockHttpServletResponse();
        MockHttpServletResponse resp2 = new MockHttpServletResponse();

        ActionContext.of().bind();
        ServletActionContext.setRequest(req);
        try {
            ServletActionContext.setResponse(resp1);
            EConsult2Action econsult = new EConsult2Action(sec, launch, bcAvail);
            econsult.setDemographicNo("1001");
            econsult.execute();
            assertThat(resp1.getStatus()).isEqualTo(404);

            ServletActionContext.setResponse(resp2);
            EConsultResume2Action resume = new EConsultResume2Action(sec, launch, bcAvail);
            resume.execute();
            assertThat(resp2.getStatus()).isEqualTo(404);
        } finally {
            ActionContext.clear();
        }
        verifyNoInteractions(launch);
    }

    @Test
    void shouldHandleMissingServiceInvalidParamsAndLazyWiring_onEConsult2Action() throws Exception {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo clinician = fakeClinician(42, "999998");
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", null)).thenReturn(true);
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/econsult");
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);

        ActionContext.of().bind();
        ServletActionContext.setRequest(req);
        try {
            // Invalid demographicNo -> 400
            MockHttpServletResponse badDemoResp = new MockHttpServletResponse();
            ServletActionContext.setResponse(badDemoResp);
            EConsult2Action badDemo = new EConsult2Action(sec, null, onAvail);
            badDemo.setDemographicNo("not-a-number");
            badDemo.execute();
            assertThat(badDemoResp.getStatus()).isEqualTo(400);

            // Missing per-patient _demographic/_con privilege -> SecurityException
            when(sec.hasPrivilege(clinician, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(false);
            EConsult2Action deniedChart = new EConsult2Action(sec, null, onAvail);
            deniedChart.setDemographicNo("1001");
            assertThatThrownBy(deniedChart::execute).isInstanceOf(SecurityException.class);

            // Null ContextualLaunchService -> 503
            when(sec.hasPrivilege(clinician, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
            when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(clinician, 1001)).thenReturn(true);
            MockHttpServletResponse unavailResp = new MockHttpServletResponse();
            ServletActionContext.setResponse(unavailResp);
            EConsult2Action unavail = new EConsult2Action(sec, null, onAvail);
            unavail.setDemographicNo("1001");
            unavail.execute();
            assertThat(unavailResp.getStatus()).isEqualTo(503);

            // Default no-arg constructor resolves availability eagerly and ContextualLaunchService lazily via SpringUtils.
            try (var springUtils = org.mockito.Mockito.mockStatic(io.github.carlos_emr.carlos.utility.SpringUtils.class)) {
                springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SecurityInfoManager.class))
                        .thenReturn(sec);
                springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(SmartFeatureAvailability.class))
                        .thenReturn(onAvail);
                springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                                io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager.class))
                        .thenReturn(null);
                ContextualLaunchService lazyLaunch = mock(ContextualLaunchService.class);
                springUtils.when(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ContextualLaunchService.class))
                        .thenReturn(lazyLaunch);
                when(lazyLaunch.prepareLaunch(any(), eq(clinician), any()))
                        .thenReturn(io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult.unavailable("UNAVAILABLE"));

                EConsult2Action lazyAction = new EConsult2Action();
                // Launch bean must NOT have been fetched during constructor.
                springUtils.verify(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ContextualLaunchService.class), never());
                lazyAction.setDemographicNo("1001");
                MockHttpServletResponse lazyResp = new MockHttpServletResponse();
                ServletActionContext.setResponse(lazyResp);
                assertThat(lazyAction.execute()).isEqualTo(org.apache.struts2.ActionSupport.NONE);
                assertThat(lazyResp.getStatus()).isEqualTo(503);
                springUtils.verify(() -> io.github.carlos_emr.carlos.utility.SpringUtils.getBean(ContextualLaunchService.class));
            }
        } finally {
            ActionContext.clear();
        }
    }

    private static LoggedInInfo fakeClinician(int securityNo, String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        Security sec = new Security();
        sec.setSecurityNo(securityNo);
        sec.setProviderNo(providerNo);
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setStatus("1");
        info.setLoggedInSecurity(sec);
        info.setLoggedInProvider(p);
        return info;
    }
}
