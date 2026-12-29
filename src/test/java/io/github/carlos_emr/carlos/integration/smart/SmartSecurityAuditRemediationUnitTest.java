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
package io.github.carlos_emr.carlos.integration.smart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Queue;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralEventCode;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageBundleBuilder;
import io.github.carlos_emr.carlos.integration.ereferral.messaging.EReferralMessageValidationException;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.ereferral.pdf.EReferralPdfComposer;
import io.github.carlos_emr.carlos.integration.ereferral.retry.EReferralOutboundRetryDeliveryHandler;
import io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralDirectMessagingService;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralOutboundTransport;
import io.github.carlos_emr.carlos.integration.ereferral.service.EReferralRevocationService;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadController;
import io.github.carlos_emr.carlos.integration.ereferral.web.EReferralPdfDownloadForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.FhirProcessMessageDispatcher;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketController;
import io.github.carlos_emr.carlos.integration.ereferral.web.PrintEReferralPacketForm;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailController;
import io.github.carlos_emr.carlos.integration.ereferral.web.ViewEReferralDetailForm;
import io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartDiscoveryDocumentBuilder;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartExpiryService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchController;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchForm;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartAuthorizeFilter;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsController;
import io.github.carlos_emr.carlos.integration.smart.web.RevokeSmartGrantsForm;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyController;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyForm;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientController;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientForm;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ClinicalStartupCoordinator;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceException;
import jakarta.persistence.Query;
import jakarta.servlet.FilterChain;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.hl7.fhir.r4.model.Appointment;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Communication;
import org.hl7.fhir.r4.model.Patient;
import org.hl7.fhir.r4.model.PractitionerRole;
import org.hl7.fhir.r4.model.QuestionnaireResponse;
import org.hl7.fhir.r4.model.ServiceRequest;
import org.hl7.fhir.r4.model.StringType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionSynchronizationUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Security regression test suite pinning all 23 validated security audit defects remediated on
 * PR #7562 (H-1 through H-7, M-1 through M-9, L-1 through L-7). Uses synthetic {@code FAKE-*}
 * fixtures exclusively.
 *
 * @since 2026-12-26
 */
@Tag("unit")
@Tag("security")
@DisplayName("PR #7562 Security Audit Remediation Regression Suite")
class SmartSecurityAuditRemediationUnitTest {

    private static final String BASE_FHIR_URL = "https://emr.example.test/carlos/fhir/r4";
    private static final String TOKEN_URL = BASE_FHIR_URL + "/smart/token";
    private static final String REDIRECT_URI = "https://partner.example.test/smart/callback";
    private static final String CLIENT_ID = "FAKE-smart-client-sec";
    private static final Instant NOW = Instant.parse("2026-12-26T15:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void shouldPageAuthorizedDocumentsBeyondTwoThousand_withoutReportingAnIncompleteTotal() {
        DocumentDao docs = mock(DocumentDao.class);
        CtlDocumentDao links = mock(CtlDocumentDao.class);
        PatientLabRoutingDao routes = mock(PatientLabRoutingDao.class);
        QueueDocumentLinkDao queues = mock(QueueDocumentLinkDao.class);
        DemographicDao charts = activeChartDao();
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), anyString(), eq("r"), org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(docs.findActiveByDemographicId(eq(1001), org.mockito.ArgumentMatchers.nullable(Integer.class), anyInt()))
                .thenAnswer(call -> {
                    Integer before = call.getArgument(1);
                    int limit = call.getArgument(2);
                    int high = before == null ? 2001 : before - 1;
                    List<Document> batch = new ArrayList<>();
                    for (int id = high; id > 0 && batch.size() < limit; id--) {
                        batch.add(buildDoc(id, "lab", "FAKE report", 'A', false, null));
                    }
                    return batch;
                });
        when(links.findDemographicLinksByDocumentNos(any())).thenAnswer(call -> {
            Collection<Integer> ids = call.getArgument(0);
            return ids.stream().map(id -> documentLink(id, 1001, "A")).toList();
        });
        var rest = new FhirR4RestService(new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                charts, mock(ProviderDao.class), docs, links, mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setPatientLabRoutingDao(routes);
        rest.setQueueDocumentLinkDao(queues);
        var principal = new SmartAuthorizationService.SmartPrincipal(
                "g-doc", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/DocumentReference.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        var first = rest.searchResources(principal, "DocumentReference", Map.of("_count", "2"),
                BASE_FHIR_URL, "corr-first");
        assertThat(first.hasTotal()).isFalse();
        String prefix = BASE_FHIR_URL + "/DocumentReference?_cursor=";
        String firstLink = first.getLink("next").getUrl();
        assertThat(firstLink).startsWith(prefix).doesNotContain("_offset", "patient=", "_count");
        var continuation = Map.of("_cursor", firstLink.substring(prefix.length()));
        var next = rest.searchResources(principal, "DocumentReference", continuation, BASE_FHIR_URL, "corr-next");
        assertThat(next.hasTotal()).isFalse();
        assertThat(next.getLink("self").getUrl()).isEqualTo(firstLink);
        assertThat(next.getEntry()).extracting(entry -> entry.getResource().getIdElement().getIdPart())
                .containsExactly("1999", "1998");
        var last = rest.searchResources(principal, "DocumentReference", Map.of("_offset", "2000"),
                BASE_FHIR_URL, "corr-last");
        assertThat(last.getTotal()).isEqualTo(2001);
        assertThat(last.getEntry()).extracting(entry -> entry.getResource().getIdElement().getIdPart())
                .containsExactly("1");
        assertThat(last.getLink("next")).isNull();

        var other = new SmartAuthorizationService.SmartPrincipal(
                "another-grant", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/DocumentReference.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThatThrownBy(() -> rest.searchResources(other, "DocumentReference", continuation, BASE_FHIR_URL, "other"))
                .isInstanceOf(SmartProtocolException.class);
        for (var invalid : List.of(Map.of("_cursor", "invalid"),
                Map.of("_cursor", continuation.get("_cursor"), "patient", "1002"))) {
            assertThatThrownBy(() -> rest.searchResources(principal, "DocumentReference", invalid, BASE_FHIR_URL, "bad"))
                    .isInstanceOf(SmartProtocolException.class);
        }

        // Queue 7 hides the newest 2,000 candidates. Only document 1 remains eligible.
        when(sec.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(false);
        when(queues.findQueueLinksByDocumentIds(any())).thenAnswer(call -> {
            Collection<Integer> ids = call.getArgument(0);
            return ids.stream().filter(id -> id > 1).map(id -> queueLink(id, 7, "A")).toList();
        });
        clearInvocations(links, routes, queues, charts, sec);
        var empty = rest.searchResources(principal, "DocumentReference",
                Map.of("patient", "Patient/1001", "_count", "1"), BASE_FHIR_URL, "sparse", true);
        verify(links, times(10)).findDemographicLinksByDocumentNos(any());
        verify(routes, times(10)).findDocRoutesByDocumentNos(any());
        verify(queues, times(10)).findQueueLinksByDocumentIds(any());
        verify(links, never()).findByDocumentNoAndModule(anyInt(), anyString());
        verify(routes, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(queues, never()).getQueueFromDocument(anyInt());
        verify(charts).getDemographicById(1001);
        verify(sec).isAllowedAccessToPatientRecord(any(), eq(1001));
        verify(sec).hasPrivilege(any(), eq("_edoc"), eq("r"), eq("1001"));
        verify(sec).hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull());
        assertThat(empty.getEntry()).isEmpty();
        assertThat(empty.hasTotal()).isFalse();
        assertThat(empty.getLink("self").getUrl()).isEqualTo(BASE_FHIR_URL + "/DocumentReference/_search");
        String sparseLink = empty.getLink("next").getUrl();
        assertThat(sparseLink).startsWith(prefix).doesNotContain("patient", "Patient", "_count", "&");
        var sparseCursor = Map.of("_cursor", sparseLink.substring(prefix.length()));
        var eligible = rest.searchResources(principal, "DocumentReference", sparseCursor, BASE_FHIR_URL, "eligible");
        assertThat(eligible.getEntry()).extracting(entry -> entry.getResource().getIdElement().getIdPart())
                .containsExactly("1");
        assertThat(eligible.hasTotal()).isFalse();
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        assertThat(rest.searchResources(principal, "DocumentReference", sparseCursor, BASE_FHIR_URL, "denied")
                .getEntry()).isEmpty();
    }

    @Test
    void shouldEnforceCanonicalDocumentAuthorizationForAllDocumentTypes_onReadAndSearch() {
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(bcAvail);

        DocumentDao docDao = mock(DocumentDao.class);
        CtlDocumentDao ctlDao = mock(CtlDocumentDao.class);
        PatientLabRoutingDao plrDao = mock(PatientLabRoutingDao.class);
        QueueDocumentLinkDao queueDao = mock(QueueDocumentLinkDao.class);
        ProgramManager2 programMgr = mock(ProgramManager2.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        SmartAuditService audit = mock(SmartAuditService.class);

        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_edoc"), eq("r"), eq("1001"))).thenReturn(true);

        // Authorized clinical documents across multiple doctypes (lab, consult, ECONSULT)
        Document labDoc = buildDoc(101, "lab", "FAKE Lab Report", 'A', false, null);
        Document consultDoc = buildDoc(102, "consult", "FAKE Consult Note", 'A', false, null);
        Document restrictedDoc = buildDoc(103, "ECONSULT", "FAKE Program Restricted", 'A', true, 55);
        Document queuedDoc = buildDoc(104, "lab", "FAKE Queued Doc", 'A', false, null);
        Document deletedLinkDoc = buildDoc(105, "lab", "FAKE Deleted Link", 'A', false, null);
        Document crossRoutedDoc = buildDoc(106, "lab", "FAKE Cross Routed", 'A', false, null);
        Document historicalDoc = buildDoc(107, "lab", "FAKE Historical Link", 'A', false, null);
        Document routedDoc = buildDoc(108, "lab", "FAKE Route Only", 'A', false, null);

        List<CtlDocument> links = new ArrayList<>();
        for (Document d : List.of(labDoc, consultDoc, restrictedDoc, queuedDoc, deletedLinkDoc, crossRoutedDoc)) {
            when(docDao.getDocument(String.valueOf(d.getDocumentNo()))).thenReturn(d);
            CtlDocument link = documentLink(d.getDocumentNo(), 1001, d.getDocumentNo() == 105 ? "D" : "A");
            links.add(link);
            when(ctlDao.findByDocumentNoAndModule(d.getDocumentNo(), "demographic")).thenReturn(List.of(link));
        }
        when(docDao.getDocument("107")).thenReturn(historicalDoc);
        when(docDao.getDocument("108")).thenReturn(routedDoc);
        var historicalLinks = List.of(documentLink(107, 1001, "A"), documentLink(107, 2002, "D"));
        links.addAll(historicalLinks);
        when(ctlDao.findByDocumentNoAndModule(107, "demographic")).thenReturn(historicalLinks);
        when(ctlDao.findDemographicLinksByDocumentNos(any())).thenReturn(links);
        when(docDao.findActiveByDemographicId(eq(1001), org.mockito.ArgumentMatchers.isNull(), anyInt()))
                .thenReturn(List.of(routedDoc, historicalDoc, crossRoutedDoc, queuedDoc,
                        restrictedDoc, consultDoc, labDoc));

        // Program restriction: provider 999998 is NOT in program 55 initially
        ProgramProvider otherProgram = new ProgramProvider();
        otherProgram.setProgramId(99L);
        when(programMgr.getProgramDomain(any(), eq("999998"))).thenReturn(List.of(otherProgram));

        // Active inbox queue 7 on doc 104 without _queue.7 r
        QueueDocumentLink activeQueue = queueLink(104, 7, "A");
        QueueDocumentLink inactiveQueue = queueLink(102, 7, "D");
        var defaultQueue = List.of(queueLink(108, 7, "A"), queueLink(108, Queue.DEFAULT_QUEUE_ID, "A"));
        when(queueDao.getQueueFromDocument(102)).thenReturn(List.of(inactiveQueue));
        when(queueDao.getQueueFromDocument(104)).thenReturn(List.of(activeQueue));
        when(queueDao.getQueueFromDocument(108)).thenReturn(defaultQueue);
        when(queueDao.findQueueLinksByDocumentIds(any()))
                .thenReturn(List.of(inactiveQueue, activeQueue, defaultQueue.getFirst(), defaultQueue.getLast()));

        // PatientLabRouting DOC route also links doc 106 to patient 2002 (multi-patient/unauthorized)
        PatientLabRouting crossRoute = new PatientLabRouting();
        crossRoute.setDemographicNo(2002);
        crossRoute.setLabNo(106);
        crossRoute.setLabType("DOC");
        when(plrDao.findByLabNoAndLabType(106, "DOC")).thenReturn(List.of(crossRoute));
        PatientLabRouting ownRoute = new PatientLabRouting();
        ownRoute.setDemographicNo(1001);
        ownRoute.setLabNo(108);
        ownRoute.setLabType("DOC");
        when(plrDao.findByLabNoAndLabType(108, "DOC")).thenReturn(List.of(ownRoute));
        when(plrDao.findDocRoutesByDocumentNos(any())).thenReturn(List.of(crossRoute, ownRoute));

        FhirR4RestService rest = new FhirR4RestService(
                policy, activeChartDao(), mock(ProviderDao.class), docDao, ctlDao,
                mock(ClinicDAO.class), sec, audit);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setPatientLabRoutingDao(plrDao);
        rest.setQueueDocumentLinkDao(queueDao);
        rest.setProgramManager2(programMgr);

        SmartAuthorizationService.SmartPrincipal pat1001 = new SmartAuthorizationService.SmartPrincipal(
                "g-h1", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/DocumentReference.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // H-1: ALL clinical doc types (lab, consult) are served when canonical gate passes.
        assertThat(rest.readResource(pat1001, "DocumentReference", "101", "corr-h1-lab")).isNotNull();
        assertThat(rest.readResource(pat1001, "DocumentReference", "102", "corr-h1-consult")).isNotNull();
        assertThat(rest.readResource(pat1001, "DocumentReference", "108", "corr-h1-route")).isNotNull();

        // Historical links participate in the patient scope check even when only one live owner remains.
        for (String deniedId : List.of("103", "104", "105", "106", "107")) {
            assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", deniedId, "corr-h1-deny-" + deniedId))
                    .as("DocumentReference/" + deniedId + " must fail closed with uniform 404")
                    .isInstanceOf(SmartProtocolException.class)
                    .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        }

        Bundle search = rest.searchResources(pat1001, "DocumentReference", Map.of(), BASE_FHIR_URL, "corr-h1-s");
        assertThat(search.getEntry())
                .extracting(e -> e.getResource().getIdElement().getIdPart())
                .containsExactly("108", "102", "101");
        var user = new SmartAuthorizationService.SmartPrincipal(
                "g-user", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/DocumentReference.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThat(rest.searchResources(user, "DocumentReference", Map.of(), BASE_FHIR_URL, "history").getEntry())
                .extracting(e -> e.getResource().getIdElement().getIdPart())
                .containsExactly("108", "102", "101");
        verify(sec).hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2002"));

        // Granting program 55 and _queue.7 r unblocks docs 103 and 104 immediately.
        ProgramProvider allowedProgram = new ProgramProvider();
        allowedProgram.setProgramId(55L);
        when(programMgr.getProgramDomain(any(), eq("999998"))).thenReturn(List.of(allowedProgram));
        when(sec.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        assertThat(rest.readResource(pat1001, "DocumentReference", "103", "corr-h1-prog-ok")).isNotNull();
        assertThat(rest.readResource(pat1001, "DocumentReference", "104", "corr-h1-q-ok")).isNotNull();
        assertThat(rest.searchResources(pat1001, "DocumentReference", Map.of(), BASE_FHIR_URL, "after").getEntry())
                .extracting(e -> e.getResource().getIdElement().getIdPart())
                .containsExactly("108", "104", "103", "102", "101");

        // Revoking global _edoc r denies even doc 101 with uniform 404 + DENIED audit.
        when(sec.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(false);
        assertThatThrownBy(() -> rest.readResource(pat1001, "DocumentReference", "101", "corr-h1-noedoc"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        verify(audit, atLeastOnce()).record(eq("999998"), eq(1001), eq("FHIR_READ:DocumentReference"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("corr-h1-noedoc"), eq("EDOC_PRIVILEGE_DENIED"));
    }

    @Test
    void shouldRequireEReferralOrConsultationPrivilege_onReferralReadsSearchesAndProcessMessage() {
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        EReferralConfigDao refCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig refCfg = new EReferralConfig();
        refCfg.setEnabled(true);
        refCfg.setDirectMessagingEnabled(true);
        refCfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(refCfgDao.findSingleton()).thenReturn(Optional.of(refCfg));
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(onAvail, refCfgDao);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest req = new EReferralRequest();
        req.setId(10L);
        req.setFhirServiceRequestId("FAKE-sr-h2");
        req.setDemographicNo(1001);
        req.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        req.setStatus("active");
        req.setTaskStatus("accepted");
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-h2")).thenReturn(Optional.of(req));
        when(reqDao.countActive(
                eq(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria.ofPatient(1001)))).thenReturn(1L);
        when(reqDao.searchActive(
                eq(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria.ofPatient(1001)),
                anyInt(), anyInt())).thenReturn(List.of(req));

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        // Only _demographic r — NO _ereferral and NO _con!
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        SmartAuditService audit = mock(SmartAuditService.class);

        FhirR4RestService rest = new FhirR4RestService(
                policy, activeChartDao(), mock(ProviderDao.class), mock(DocumentDao.class),
                mock(CtlDocumentDao.class), mock(ClinicDAO.class), reqDao,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class), sec, audit);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));

        SmartAuthorizationService.SmartPrincipal principal = new SmartAuthorizationService.SmartPrincipal(
                "g-h2", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/ServiceRequest.rs patient/Task.rs patient/Appointment.rs", null,
                SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // H-2 + M-6: _demographic r alone MUST be denied with uniform 404 on reads and 403 on search!
        assertThatThrownBy(() -> rest.readResource(principal, "ServiceRequest", "FAKE-sr-h2", "corr-h2-r"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        verify(audit).record(eq("999998"), eq(1001), eq("FHIR_READ:ServiceRequest"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("corr-h2-r"), eq("EREFERRAL_PRIVILEGE_DENIED"));

        assertThatThrownBy(() -> rest.searchResources(principal, "ServiceRequest", Map.of(), BASE_FHIR_URL, "corr-h2-s"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(403));

        // Granting global + per-patient _con r satisfies referral read/search privilege.
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        assertThat(rest.readResource(principal, "ServiceRequest", "FAKE-sr-h2", "corr-h2-con-ok")).isNotNull();
        assertThat(rest.searchResources(principal, "ServiceRequest", Map.of(), BASE_FHIR_URL, "corr-h2-con-s")
                .getEntry()).hasSize(1);

        // H-2 on $process-message: _con r alone cannot write — needs _ereferral w or _con w!
        EReferralRevocationService revSvc = new EReferralRevocationService(
                reqDao, mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                null, FIXED_CLOCK);
        EReferralDirectMessagingService msgSvc = new EReferralDirectMessagingService(
                onAvail, refCfgDao, reqDao, mock(EReferralMessageLogDao.class),
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                revSvc, new SdcQuestionnaireService(), null, null, null, sec, null, FIXED_CLOCK);
        DemographicDao demoDao = mock(DemographicDao.class);
        when(demoDao.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Pat", "9991112222", "ON", "AC"));
        msgSvc.setDemographicDao(demoDao);
        msgSvc.setDemographicMergedDao(mock(DemographicMergedDao.class));
        SmartAuthorizationService.SmartPrincipal writePrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-h2-w", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Bundle.c patient/ServiceRequest.cruds", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        Bundle addBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-h2-1",
                "https://source.example.test/fhir/r4", BASE_FHIR_URL,
                buildFakeSr("FAKE-sr-h2-w"), buildFakePatient("1001", "9991112222"), List.of());
        String addJson = EReferralMessageBundleBuilder.encode(addBundle);

        assertThatThrownBy(() -> msgSvc.processInboundMessage(addJson, writePrincipal, "corr-h2-nowrite"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // Granting _con w unblocks write!
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_con"), eq("w"), eq("1001"))).thenReturn(true);
        assertThat(msgSvc.processInboundMessage(addJson, writePrincipal, "corr-h2-write-ok").httpStatus())
                .isEqualTo(200);
    }

    @Test
    void shouldCacheJwksAndVerifyOutsideTx_forPrivateKeyJwtAssertions() throws Exception {
        ECKey key1 = new ECKeyGenerator(Curve.P_384).keyID("FAKE-kid-a").generate();
        ECKey key2 = new ECKeyGenerator(Curve.P_384).keyID("FAKE-kid-b").generate();
        String jwks1 = new JWKSet(key1.toPublicJWK()).toString();
        String jwks12 = new JWKSet(List.of(key1.toPublicJWK(), key2.toPublicJWK())).toString();

        AtomicReference<Instant> clockNow = new AtomicReference<>(NOW);
        Clock mutableClock = new Clock() {
            @Override
            public ZoneOffset getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return clockNow.get();
            }
        };

        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        when(jtiDao.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);

        AtomicInteger fetches = new AtomicInteger();
        AtomicReference<String> remoteBody = new AtomicReference<>(jwks1);
        SmartJwtAssertionVerifier verifier = new SmartJwtAssertionVerifier(jtiDao, url -> {
            fetches.incrementAndGet();
            String body = remoteBody.get();
            if (body == null) {
                throw new SmartProtocolException(401, "invalid_client", "simulated fetch outage");
            }
            return body;
        }, mutableClock);

        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksUri("https://partner.example.test/jwks.json");

        // H-3: two assertions with same kid trigger exactly 1 remote JWKS fetch.
        verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key1, CLIENT_ID, TOKEN_URL, "jti-1", NOW), TOKEN_URL);
        verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key1, CLIENT_ID, TOKEN_URL, "jti-2", NOW), TOKEN_URL);
        assertThat(fetches.get()).isEqualTo(1);

        // Unknown kid within 30s refresh throttle MUST NOT refetch immediately!
        remoteBody.set(jwks12);
        assertThatThrownBy(() -> verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key2, CLIENT_ID, TOKEN_URL, "jti-3", NOW), TOKEN_URL))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(fetches.get()).isEqualTo(1);

        // The partner returned no cache header, so the default freshness period is ten minutes.
        clockNow.set(NOW.plusSeconds(601));
        verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key2, CLIENT_ID, TOKEN_URL, "jti-4", clockNow.get()), TOKEN_URL);
        assertThat(fetches.get()).isEqualTo(2);

        // Negative cache: remote failure caches failure for 30s without hammering upstream.
        verifier.invalidateClientJwks(CLIENT_ID);
        remoteBody.set(null);
        assertThatThrownBy(() -> verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key1, CLIENT_ID, TOKEN_URL, "jti-5", clockNow.get()), TOKEN_URL))
                .isInstanceOf(SmartProtocolException.class);
        assertThatThrownBy(() -> verifier.verify(client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key1, CLIENT_ID, TOKEN_URL, "jti-6", clockNow.get()), TOKEN_URL))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(fetches.get()).isEqualTo(3);

        // H-3: exchangeToken MUST NOT carry @Transactional and MUST invoke verifier outside any DB TX!
        assertThat(SmartAuthorizationService.class.getMethod(
                "exchangeToken", SmartAuthorizationService.TokenRequest.class, String.class)
                .getAnnotation(Transactional.class)).isNull();

        AtomicBoolean insideTx = new AtomicBoolean(false);
        AtomicBoolean verifyCalledOutsideTx = new AtomicBoolean(false);
        PlatformTransactionManager txMgr = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                insideTx.set(true);
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                insideTx.set(false);
            }

            @Override
            public void rollback(TransactionStatus status) {
                insideTx.set(false);
            }
        };

        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        SmartClientDao clientDao = mock(SmartClientDao.class);
        client.setEnabled(true);
        client.setAllowedScopes("launch patient/Patient.rs");
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));

        SmartJwtAssertionVerifier spyVerifier = mock(SmartJwtAssertionVerifier.class);
        doAnswer(inv -> {
            verifyCalledOutsideTx.set(!insideTx.get());
            throw new SmartProtocolException(401, "invalid_client", "stop after boundary check");
        }).when(spyVerifier).verify(any(), any(), any(), any());

        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, mock(SmartLaunchContextDao.class), mock(SmartAuthorizationDao.class),
                spyVerifier, mock(SmartIdTokenIssuer.class), mock(SmartDirectOneIdVerifier.class),
                new SmartOriginValidator(), mock(SecurityInfoManager.class), null, FIXED_CLOCK);
        authSvc.setTransactionManager(txMgr);

        String txBoundaryAssertion = signAssertion(key1, CLIENT_ID, TOKEN_URL, "jti-h3-tx", NOW);
        assertThatThrownBy(() -> authSvc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "authorization_code", "FAKE-code", REDIRECT_URI, "FAKE-verifier-01234567890123456789012345678901234",
                null, CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                txBoundaryAssertion, null, BASE_FHIR_URL), "corr-h3"))
                .isInstanceOf(SmartProtocolException.class);
        assertThat(verifyCalledOutsideTx.get()).isTrue();
    }

    @Test
    void shouldRejectRefreshRotation_whenConfirmRotatedNotRevokedAtomicallyReturnsZero() throws Exception {
        ECKey key = new ECKeyGenerator(Curve.P_384).keyID("FAKE-h5-kid").generate();
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setEnabled(true);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksJson(new JWKSet(key.toPublicJWK()).toString());
        client.setAllowedScopes("launch offline_access patient/Patient.rs");
        client.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));

        SmartAuthorization prior = new SmartAuthorization();
        prior.setId(55L);
        prior.setGrantId("FAKE-grant-prior");
        prior.setClientId(CLIENT_ID);
        prior.setProviderNo("999998");
        prior.setSecurityNo(42);
        prior.setDemographicNo(1001);
        prior.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        prior.setRedirectUri(REDIRECT_URI);
        prior.setGrantedScopes("launch offline_access patient/Patient.rs");
        prior.setCodeChallenge("FAKE-challenge");
        prior.setRefreshFamilyId("FAKE-fam-1");
        prior.setStatus(SmartAuthorization.STATUS_ACTIVE);
        prior.setExpiresAt(NOW.plusSeconds(3600));

        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        when(authDao.findByRefreshTokenHash(anyString())).thenReturn(Optional.of(prior));
        when(authDao.consumeRefreshAtomically(eq(55L), any())).thenReturn(1);
        // HIGH-1/HIGH-2: simulate concurrent revocation detected after persist+flush in ACTIVE->ROTATED order!
        when(authDao.confirmRotatedNotRevokedAtomically(eq(55L), any())).thenReturn(0);

        AtomicBoolean insideTx = new AtomicBoolean(false);
        AtomicBoolean txRolledBack = new AtomicBoolean(false);
        AtomicBoolean familyRevokedOutsideTx = new AtomicBoolean(false);
        PlatformTransactionManager txMgr = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                insideTx.set(true);
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                insideTx.set(false);
            }

            @Override
            public void rollback(TransactionStatus status) {
                insideTx.set(false);
                txRolledBack.set(true);
            }
        };

        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        when(jtiDao.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);
        SmartReplayProtectionService replaySvc = org.mockito.Mockito.spy(
                new SmartReplayProtectionService(authDao, jtiDao));
        doAnswer(inv -> {
            familyRevokedOutsideTx.set(!insideTx.get());
            return inv.callRealMethod();
        }).when(replaySvc).revokeGrantAndFamily(any(), any(), any(), any());

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, mock(SmartLaunchContextDao.class), authDao, replaySvc,
                new SmartJwtAssertionVerifier(replaySvc, FIXED_CLOCK), mock(SmartIdTokenIssuer.class),
                mock(SmartDirectOneIdVerifier.class), new SmartOriginValidator(), sec, null, FIXED_CLOCK);
        authSvc.setTransactionManager(txMgr);

        assertThatThrownBy(() -> authSvc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "refresh_token", null, null, null, "FAKE-refresh-raw",
                CLIENT_ID, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER,
                signAssertion(key, CLIENT_ID, TOKEN_URL, "jti-h5", NOW), null, BASE_FHIR_URL), "corr-h5"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getErrorCode()).isEqualTo("invalid_grant"));

        // HIGH-1 & HIGH-2: Phase 3 TX MUST roll back (reverting child persist) BEFORE REQUIRES_NEW family revocation!
        assertThat(txRolledBack.get()).isTrue();
        assertThat(familyRevokedOutsideTx.get()).isTrue();
        var inOrder = org.mockito.Mockito.inOrder(authDao);
        inOrder.verify(authDao).persist(any(SmartAuthorization.class));
        inOrder.verify(authDao).flush();
        inOrder.verify(authDao).confirmRotatedNotRevokedAtomically(eq(55L), any());
    }

    @Test
    void shouldAuditActualAccessedPatientAndEveryDenial_onFhirReadAndSearch() {
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(bcAvail);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic demo2002 = buildDemo(2002, "FAKE-Two", "9992223333", "BC", "AC");
        Demographic demo3003 = buildDemo(3003, "FAKE-Three", "9993334444", "BC", "AC");
        when(demoDao.getDemographicById(2002)).thenReturn(demo2002);
        when(demoDao.findNumbersByIdentity(any())).thenReturn(List.of(2002, 3003));
        when(demoDao.getDemographics(List.of(2002, 3003)))
                .thenReturn(List.of(demo2002, demo3003));

        ClinicDAO clinicDao = mock(ClinicDAO.class);
        Clinic clinic = new Clinic();
        clinic.setClinicName("FAKE BC Clinic");
        when(clinicDao.getClinic()).thenReturn(clinic);

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("2002"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(2002))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("3003"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(3003))).thenReturn(true);

        SmartAuditService audit = mock(SmartAuditService.class);
        FhirR4RestService rest = new FhirR4RestService(
                policy, demoDao, mock(ProviderDao.class), mock(DocumentDao.class), mock(CtlDocumentDao.class),
                clinicDao, sec, audit);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));

        // Token was launched on patient 1001, but holds user/Patient.rs and accesses 2002 & 3003!
        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-h6", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Patient.rs user/Organization.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // H-6: Read Patient/2002 MUST audit demographicNo=2002 (NOT 1001!).
        rest.readResource(userPrincipal, "Patient", "2002", "corr-h6-read");
        verify(audit).record(eq("999998"), eq(2002), eq("FHIR_READ:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("SUCCESS"), eq("corr-h6-read"), isNull());

        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("2002"))).thenReturn(true);
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("3003"))).thenReturn(true);
        // H-6 + MED-6: Multi-patient search MUST batch-audit BOTH 2002 and 3003 outside read TX!
        rest.searchResources(userPrincipal, "Patient", Map.of("family", "FAKE"), BASE_FHIR_URL, "corr-h6-search");
        @SuppressWarnings("unchecked")
        var batchCaptor = org.mockito.ArgumentCaptor.forClass((Class<List<SmartAuditService.AuditEntry>>) (Class<?>) List.class);
        verify(audit).recordBatch(batchCaptor.capture());
        assertThat(batchCaptor.getValue())
                .extracting(SmartAuditService.AuditEntry::demographicNo)
                .containsExactlyInAnyOrder(2002, 3003);

        // H-6: Non-patient directory read MUST audit demographicNo=null (NOT 1001!).
        rest.readResource(userPrincipal, "Organization", ClinicalResourceMapper.LOCAL_ORGANIZATION_ID, "corr-h6-org");
        verify(audit).record(eq("999998"), isNull(), eq("FHIR_READ:Organization"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("SUCCESS"), eq("corr-h6-org"), isNull());

        // H-6 + MED-4: Locked patient 4004 returns uniform anti-oracle 404 while recording DENIED audit!
        assertThatThrownBy(() -> rest.readResource(userPrincipal, "Patient", "4004", "corr-h6-deny"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        verify(audit).record(eq("999998"), eq(4004), eq("FHIR_READ:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("corr-h6-deny"), eq("CHART_ACCESS_DENIED"));
    }

    @Test
    void shouldEnforcePerEventCrudsScopesAndHcnConsistency_onProcessMessage() throws Exception {
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        EReferralConfigDao cfgDao = mock(EReferralConfigDao.class);
        EReferralConfig cfg = new EReferralConfig();
        cfg.setEnabled(true);
        cfg.setDirectMessagingEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest existing = new EReferralRequest();
        existing.setId(77L);
        existing.setFhirServiceRequestId("FAKE-sr-h7");
        existing.setDemographicNo(1001);
        existing.setStatus("active");
        when(reqDao.findByFhirServiceRequestIdForUpdate("FAKE-sr-h7")).thenReturn(Optional.of(existing));

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic stored = buildDemo(1001, "FAKE-Stored", "9991112222", "ON", "AC");
        when(demoDao.getDemographicById(1001)).thenReturn(stored);
        when(demoDao.getDemographicById(9999)).thenReturn(null);

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("w"), isNull())).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("w"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        EReferralRevocationService revSvc = new EReferralRevocationService(
                reqDao, mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                null, FIXED_CLOCK);
        EReferralDirectMessagingService msgSvc = new EReferralDirectMessagingService(
                onAvail, cfgDao, reqDao, mock(EReferralMessageLogDao.class),
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                revSvc, new SdcQuestionnaireService(), null, null, null, sec, null, FIXED_CLOCK);
        msgSvc.setDemographicDao(demoDao);
        msgSvc.setDemographicMergedDao(mock(DemographicMergedDao.class));

        // H-7: REVOKE_SERVICE_REQUEST requires ServiceRequest.d (ServiceRequest.crus alone -> 403!).
        SmartAuthorizationService.SmartPrincipal noDeletePrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-nodel", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Bundle.c patient/ServiceRequest.crus", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        Bundle revBundle = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-h7-rev",
                "https://source.example.test/fhir/r4", BASE_FHIR_URL,
                buildFakeSr("FAKE-sr-h7"), null, List.of());
        assertThatThrownBy(() -> msgSvc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(revBundle), noDeletePrincipal, "corr-h7-nodel"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // H-7: Communication requires Communication.c (ServiceRequest.cruds alone -> 403!).
        SmartAuthorizationService.SmartPrincipal srOnlyPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-sronly", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Bundle.c patient/ServiceRequest.cruds", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        Communication comm = new Communication();
        comm.setId("FAKE-comm-h7");
        comm.setStatus(Communication.CommunicationStatus.COMPLETED);
        comm.addPayload().setContent(new StringType("FAKE message"));
        PractitionerRole role = new PractitionerRole();
        role.setId("FAKE-pr-h7");
        Bundle commBundle = EReferralMessageBundleBuilder.buildCommunicationBundle(
                EReferralEventCode.SEND_COMMUNICATION_FROM_REQUESTER, "mh-h7-comm",
                "https://source.example.test/fhir/r4", BASE_FHIR_URL, "FAKE-sr-h7", comm, role);
        assertThatThrownBy(() -> msgSvc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(commBundle), srOnlyPrincipal, "corr-h7-nocomm"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // H-7: Dispatcher accepts Communication.c without requiring Bundle.c or ServiceRequest.c!
        FhirProcessMessageDispatcher dispatcher = new FhirProcessMessageDispatcher(msgSvc);
        SmartAuthorizationService.SmartPrincipal commOnlyPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-commonly", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Communication.c", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        MockHttpServletRequest commReq = new MockHttpServletRequest("POST", "/carlos/fhir/r4/$process-message");
        commReq.setContentType("application/fhir+json");
        commReq.setContent(EReferralMessageBundleBuilder.encode(commBundle).getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse commResp = new MockHttpServletResponse();
        dispatcher.handle(commReq, commResp, commOnlyPrincipal, "/$process-message", "corr-h7-comm-ok");
        assertThat(commResp.getStatus()).isEqualTo(200);

        // H-7: Explicit Patient.id with mismatched HCN fails closed with 422!
        Bundle mismatchHcn = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.ADD_SERVICE_REQUEST, "mh-h7-hcn",
                "https://source.example.test/fhir/r4", BASE_FHIR_URL,
                buildFakeSr("FAKE-sr-h7-hcn"), buildFakePatient("1001", "8887776666"), List.of());
        assertThatThrownBy(() -> msgSvc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(mismatchHcn), srOnlyPrincipal, "corr-h7-hcn"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(422));

        // H-7: Appointment event requires Appointment.c or Appointment.u
        Appointment appt = new Appointment();
        appt.setId("FAKE-appt-h7");
        appt.setStatus(Appointment.AppointmentStatus.BOOKED);
        appt.setStart(Date.from(NOW.plusSeconds(86400)));
        Bundle apptBundle = EReferralMessageBundleBuilder.buildAppointmentBundle(
                "mh-h7-appt", "https://target.example.test/fhir/r4", BASE_FHIR_URL, "FAKE-sr-h7", appt);
        assertThatThrownBy(() -> msgSvc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(apptBundle), srOnlyPrincipal, "corr-h7-noappt"))
                .isInstanceOf(EReferralMessageValidationException.class)
                .satisfies(ex -> assertThat(((EReferralMessageValidationException) ex).getHttpStatus()).isEqualTo(403));

        // Record the withdrawal without revealing whether the order is known locally.
        Bundle revMissing = EReferralMessageBundleBuilder.buildServiceRequestBundle(
                EReferralEventCode.REVOKE_SERVICE_REQUEST, "mh-h7-rev-miss",
                "https://source.example.test/fhir/r4", BASE_FHIR_URL,
                buildFakeSr("FAKE-sr-nonexistent"), null, List.of());
        var withdrawal = msgSvc.processInboundMessage(
                EReferralMessageBundleBuilder.encode(revMissing), srOnlyPrincipal, "corr-h7-rev-miss");
        assertThat(withdrawal.httpStatus()).isEqualTo(200);
        assertThat(withdrawal.responseJson()).doesNotContain("FAKE-Stored", "9991112222");
        verify(reqDao, never()).merge(any());
    }

    @Test
    void shouldRetireAndDeactivateSigningKeys_whenRotatedOrCompromised() throws Exception {
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey aes = kg.generateKey();
        SmartKeyEnvelopeService envelope = new SmartKeyEnvelopeService(aes);
        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        when(keyDao.deactivateByKid(eq("FAKE-compromised-kid"), eq("999998"), eq(NOW))).thenReturn(1);
        when(keyDao.deactivateByKid(eq("FAKE-unknown-kid"), eq("999998"), eq(NOW))).thenReturn(0);

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);

        SmartPlatformConfigDao config = mock(SmartPlatformConfigDao.class);
        SmartAdminService adminSvc = new SmartAdminService(
                config, mock(SmartClientDao.class), keyDao, envelope,
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), FIXED_CLOCK);

        assertThatThrownBy(() -> adminSvc.rotateSigningKey(admin, "ES384"))
                .isInstanceOf(SmartProtocolException.class)
                .hasMessage("SMART platform configuration row missing");
        verifyNoInteractions(keyDao);
        when(config.findSingletonForUpdate()).thenReturn(Optional.of(new SmartPlatformConfig()));

        // M-1: rotating key marks prior keys retired with actor attribution.
        SmartSigningKey created = adminSvc.rotateSigningKey(admin, "ES384");
        verify(keyDao).persist(created);
        verify(keyDao).markRetiredExcept(created.getKid(), "999998", NOW);

        // M-1: emergency deactivation deactivates key immediately; unknown kid -> 404.
        assertThatThrownBy(() -> adminSvc.deactivateSigningKey(admin, " "))
                .isInstanceOf(SmartProtocolException.class).hasMessage("Invalid signing key id");
        adminSvc.deactivateSigningKey(admin, "FAKE-compromised-kid");
        verify(keyDao).deactivateByKid("FAKE-compromised-kid", "999998", NOW);
        assertThatThrownBy(() -> adminSvc.deactivateSigningKey(admin, "FAKE-unknown-kid"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // M-1: RotateSmartSigningKeyController supports explicit actionMode=deactivate and maps errors to 4xx (not 500).
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/admin/smart/rotateKey");
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse resp = new MockHttpServletResponse();
        RotateSmartSigningKeyController action = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm form = new RotateSmartSigningKeyForm();
        form.setActionMode("deactivate");
        form.setDeactivateKid("FAKE-compromised-kid");
        action.execute(req, resp, form);
        assertThat(resp.getStatus()).isEqualTo(303);
        assertThat(resp.getHeader("Location")).contains("deactivated=1");

        MockHttpServletResponse badResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController badAction = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm badActionForm = new RotateSmartSigningKeyForm();
        badActionForm.setActionMode("deactivate");
        badActionForm.setDeactivateKid("FAKE-unknown-kid");
        badAction.execute(req, badResp, badActionForm);
        assertThat(badResp.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldRevokeAndRevalidateClientGrants_whenClientConfigOrScopeChanges() throws Exception {
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));

        ECKey clientKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-m2-kid").generate();
        SmartClient existingClient = new SmartClient();
        existingClient.setId(5L);
        existingClient.setClientId(CLIENT_ID);
        existingClient.setDisplayName("FAKE App");
        existingClient.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        existingClient.setJwksJson(new JWKSet(clientKey.toPublicJWK()).toString());
        existingClient.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        existingClient.setAllowedScopes("launch patient/Patient.rs patient/DocumentReference.rs");
        existingClient.setEnabled(true);

        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(existingClient));
        when(clientDao.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(existingClient));

        SmartGrantRevocationCollaborator revoker = mock(SmartGrantRevocationCollaborator.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "r", null)).thenReturn(true);

        SmartAdminService adminSvc = new SmartAdminService(
                cfgDao, clientDao, mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), FIXED_CLOCK);
        adminSvc.setRevocationCollaborator(revoker);

        // M-2: narrowing client scopes auto-revokes existing grants for that client!
        adminSvc.registerClient(admin, CLIENT_ID, "FAKE App", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, null, existingClient.getJwksJson(), List.of(REDIRECT_URI), "launch patient/Patient.rs", true);
        verify(revoker).revokeByClientId(CLIENT_ID, "CLIENT_CONFIG_CHANGED");

        // Invalid changes must leave both the grants and the key cache untouched.
        SmartJwtAssertionVerifier cache = mock(SmartJwtAssertionVerifier.class);
        adminSvc.setJwtAssertionVerifier(cache);
        assertThatThrownBy(() -> adminSvc.setClientEnabled(admin, " ", false))
                .isInstanceOf(SmartProtocolException.class).hasMessage("client_id is required");
        assertThatThrownBy(() -> adminSvc.setClientEnabled(admin, "FAKE-missing", false))
                .isInstanceOf(SmartProtocolException.class).hasMessage("Unknown SMART client");
        verify(revoker, never()).revokeByClientId(any(), eq("CLIENT_DISABLED"));
        verifyNoInteractions(cache);

        // The client key cache must reflect committed changes only.
        TransactionSynchronizationManager.initSynchronization();
        try {
            adminSvc.setClientEnabled(admin, CLIENT_ID, false);
            verifyNoInteractions(cache);
            TransactionSynchronizationUtils.triggerAfterCommit();
            verify(cache).invalidateClientJwks(CLIENT_ID);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        assertThat(existingClient.isEnabled()).isFalse();
        verify(revoker).revokeByClientId(CLIENT_ID, "CLIENT_DISABLED");

        // M-2: live bearer re-validation rejects token whose grantedScopes exceed narrowed client.allowedScopes!
        existingClient.setEnabled(true);
        existingClient.setAllowedScopes("launch patient/Patient.rs");
        SmartAuthorization wideGrant = new SmartAuthorization();
        wideGrant.setId(88L);
        wideGrant.setGrantId("FAKE-wide-grant");
        wideGrant.setClientId(CLIENT_ID);
        wideGrant.setProviderNo("999998");
        wideGrant.setSecurityNo(42);
        wideGrant.setDemographicNo(1001);
        wideGrant.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        wideGrant.setRedirectUri(REDIRECT_URI);
        wideGrant.setGrantedScopes("launch patient/Patient.rs patient/DocumentReference.rs");
        wideGrant.setStatus(SmartAuthorization.STATUS_ACTIVE);
        wideGrant.setAccessExpiresAt(NOW.plusSeconds(600));
        wideGrant.setExpiresAt(NOW.plusSeconds(3600));

        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        when(authDao.findByAccessTokenHash(anyString())).thenReturn(Optional.of(wideGrant));
        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, mock(SmartLaunchContextDao.class), authDao,
                mock(SmartJwtAssertionVerifier.class), mock(SmartIdTokenIssuer.class),
                mock(SmartDirectOneIdVerifier.class), new SmartOriginValidator(), sec, null, FIXED_CLOCK);

        assertThatThrownBy(() -> authSvc.authenticateBearerToken("FAKE-wide-bearer", "corr-m2-scope"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(401));

        // M-2: RevokeSmartGrantsController dispatches targetClientId; SaveSmartClientController supports toggle & returns 400 on short secret.
        MockHttpServletRequest req = new MockHttpServletRequest("POST", "/carlos/admin/smart/revokeGrants");
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse resp = new MockHttpServletResponse();

        RevokeSmartGrantsController revokeAction = new RevokeSmartGrantsController(sec, providerOf(adminSvc));
        RevokeSmartGrantsForm form = new RevokeSmartGrantsForm();
        form.setScope("client");
        form.setTargetClientId(CLIENT_ID);
        revokeAction.execute(req, resp, form);
        verify(revoker).revokeByClientId(CLIENT_ID, "ADMIN_SMART_CLIENT_REVOKE");
        assertThat(resp.getStatus()).isEqualTo(303);

        MockHttpServletResponse toggleResp = new MockHttpServletResponse();
        SaveSmartClientController toggleAction = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm toggleActionForm = new SaveSmartClientForm();
        toggleActionForm.setActionMode("toggle");
        toggleActionForm.setClientId(CLIENT_ID);
        toggleActionForm.setEnabled(false);
        toggleAction.execute(req, toggleResp, toggleActionForm);
        assertThat(toggleResp.getStatus()).isEqualTo(303);
        assertThat(existingClient.isEnabled()).isFalse();

        // The registration form does not submit the separate toggle's enabled field.
        MockHttpServletResponse editResp = new MockHttpServletResponse();
        SaveSmartClientController editAction = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm editActionForm = new SaveSmartClientForm();
        editActionForm.setClientId(CLIENT_ID);
        editActionForm.setDisplayName("FAKE Renamed App");
        editActionForm.setAuthMethod(existingClient.getAuthMethod());
        editActionForm.setJwksJson(existingClient.getJwksJson());
        editActionForm.setRedirectUris(REDIRECT_URI);
        editActionForm.setAllowedScopes(existingClient.getAllowedScopes());
        editAction.execute(req, editResp, editActionForm);
        assertThat(editResp.getStatus()).isEqualTo(303);
        assertThat(existingClient.getDisplayName()).isEqualTo("FAKE Renamed App");
        assertThat(existingClient.isEnabled()).isFalse();

        MockHttpServletResponse shortSecretResp = new MockHttpServletResponse();
        SaveSmartClientController shortSecretAction = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm shortSecretActionForm = new SaveSmartClientForm();
        shortSecretActionForm.setClientId("FAKE-short-sec-client");
        shortSecretActionForm.setDisplayName("FAKE Short");
        shortSecretActionForm.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        shortSecretActionForm.setClientSecret("short");
        shortSecretActionForm.setRedirectUris(REDIRECT_URI);
        shortSecretActionForm.setAllowedScopes("launch patient/Patient.rs");
        shortSecretAction.execute(req, shortSecretResp, shortSecretActionForm);
        assertThat(shortSecretResp.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldFailClosedWithoutHostFallback_whenFhirBaseUrlIsBlank() throws Exception {
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig blankUrlCfg = new SmartPlatformConfig();
        blankUrlCfg.setSmartEnabled(true);
        blankUrlCfg.setFhirBaseUrl("   ");
        when(cfgDao.findSingleton()).thenReturn(Optional.of(blankUrlCfg));
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(blankUrlCfg));

        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, mock(SmartClientDao.class), mock(SmartLaunchContextDao.class), mock(SmartAuthorizationDao.class),
                mock(SmartJwtAssertionVerifier.class), mock(SmartIdTokenIssuer.class),
                mock(SmartDirectOneIdVerifier.class), new SmartOriginValidator(),
                mock(SecurityInfoManager.class), null, FIXED_CLOCK);

        // M-3: NEVER falls back to caller-supplied Host / requestBaseUrl when fhirBaseUrl is blank!
        assertThatThrownBy(() -> authSvc.resolveFhirBaseUrl(blankUrlCfg, "https://attacker.example.evil/carlos/fhir/r4"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        // M-3: SmartEhrLaunchService also fails closed with 503 when fhirBaseUrl is blank.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), any())).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        SmartEhrLaunchService launchSvc = new SmartEhrLaunchService(
                cfgDao, mock(SmartLaunchContextDao.class), sec, null, FIXED_CLOCK);
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(staff, 1001, null, null, null, "corr-m3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        // M-3 + M-7: V1.0.59.114 migration uses DATETIME(3) (zero TIMESTAMP columns), adds client_id, and gates Ontario backfill!
        String sql = Files.readString(Path.of(
                "database/mysql/migration/common/V1.0.59.114__smart_fhir_common_foundation.sql"),
                StandardCharsets.UTF_8);
        assertThat(sql).doesNotContainPattern("\\bTIMESTAMP\\b");
        assertThat(sql).contains("`client_id` VARCHAR(128) DEFAULT NULL");
        assertThat(sql).contains("TRIM(fhir_base_url) REGEXP ''(?-i)^(?i:https)://");
        assertThat(sql).contains("idx_fhir_smart_auth_client");
        assertThat(sql).contains("idx_fhir_smart_launch_client");
        assertThat(sql).contains("UTC_TIMESTAMP(3)");
    }

    @Test
    void shouldRestrictPractitionerAccess_forSystemAccountsAndPatientCompartment() {
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(bcAvail);

        ProviderDao provDao = mock(ProviderDao.class);
        Provider selfActive = buildProvider("999998", "1", "FAKE-Self");
        Provider mrpActive = buildProvider("999997", "1", "FAKE-Mrp");
        Provider otherActive = buildProvider("999996", "1", "FAKE-Other");
        Provider inactiveProv = buildProvider("999995", "0", "FAKE-Inactive");
        Provider systemProv = buildProvider("-1", "1", "FAKE-System");
        when(provDao.getProvider("999998")).thenReturn(selfActive);
        when(provDao.getProvider("999997")).thenReturn(mrpActive);
        when(provDao.getProvider("999996")).thenReturn(otherActive);
        when(provDao.getProvider("999995")).thenReturn(inactiveProv);
        when(provDao.getProvider("-1")).thenReturn(systemProv);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic demo = buildDemo(1001, "FAKE-Pat", "9991112222", "BC", "AC");
        demo.setProviderNo("999997");
        when(demoDao.getDemographicById(1001)).thenReturn(demo);

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        FhirR4RestService rest = new FhirR4RestService(
                policy, demoDao, provDao, mock(DocumentDao.class), mock(CtlDocumentDao.class),
                mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));

        SmartAuthorizationService.SmartPrincipal patScope = new SmartAuthorizationService.SmartPrincipal(
                "g-m4", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Practitioner.rs patient/PractitionerRole.rs", null,
                SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // M-4: system accounts (-1) blocked on both Practitioner and PractitionerRole.
        assertThatThrownBy(() -> rest.readResource(patScope, "Practitioner", "-1", "corr-m4-sys"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        assertThatThrownBy(() -> rest.readResource(patScope, "PractitionerRole", "pr--1", "corr-m4-sys-r"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // M-4: patient/* allows active self (999998) and bound patient's active MRP (999997), denies unrelated & inactive!
        assertThat(rest.readResource(patScope, "Practitioner", "999998", "corr-m4-self")).isNotNull();
        assertThat(rest.readResource(patScope, "Practitioner", "999997", "corr-m4-mrp")).isNotNull();
        assertThatThrownBy(() -> rest.readResource(patScope, "Practitioner", "999996", "corr-m4-other"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        assertThatThrownBy(() -> rest.readResource(patScope, "Practitioner", "999995", "corr-m4-inact"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // M-4: ClinicalResourceMapper reflects provider active status dynamically!
        assertThat(ClinicalResourceMapper.toFhirPractitioner(inactiveProv, false).getActive()).isFalse();
        assertThat(ClinicalResourceMapper.toFhirPractitionerRole(inactiveProv).getActive()).isFalse();
        assertThat(ClinicalResourceMapper.toFhirPractitionerRole(selfActive).getActive()).isTrue();
    }

    @Test
    void shouldMapNursingLicences_whenUsingOntarioLookupCodes() {
        Provider nurse = buildProvider("999997", "1", "FAKE-Nurse");
        nurse.setPractitionerNo("FAKE-12345");
        for (String type : List.of("CNORN", "CNORPN", "CNORNP")) {
            nurse.setPractitionerNoType(type);
            var practitioner = ClinicalResourceMapper.toFhirPractitioner(nurse, true);
            assertThat(practitioner.getIdentifier()).as(type).singleElement().satisfies(identifier -> {
                assertThat(identifier.getSystem())
                        .isEqualTo("https://fhir.infoway-inforoute.ca/NamingSystem/ca-on-license-nurse");
                assertThat(identifier.getValue()).isEqualTo("FAKE-12345");
            });
        }
    }

    @Test
    void shouldAdvancePastTenThousand_whenPagingLargeProviderDirectories() {
        ProviderDao providers = mock(ProviderDao.class);
        List<Provider> directory = new ArrayList<>();
        for (int i = 100_000; i <= 110_020; i++) {
            directory.add(buildProvider(String.valueOf(i), "1", "FAKE-Provider"));
        }
        when(providers.getActiveProviders(true)).thenReturn(directory);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        FhirR4RestService rest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                activeChartDao(), providers, mock(DocumentDao.class), mock(CtlDocumentDao.class),
                mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        var user = new SmartAuthorizationService.SmartPrincipal(
                "g-user", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Practitioner.rs user/PractitionerRole.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        for (String type : List.of("Practitioner", "PractitionerRole")) {
            Bundle page = rest.searchResources(user, type, Map.of("_count", "20", "_offset", "10000"),
                    BASE_FHIR_URL, "directory-post", true);
            assertThat(page.getTotal()).isEqualTo(10_021);
            String prefix = BASE_FHIR_URL + "/" + type + "?_page=";
            assertThat(page.getLink("next").getUrl()).startsWith(prefix);
            Bundle last = rest.searchResources(user, type, Map.of("_page", page.getLink("next").getUrl().substring(prefix.length())),
                    BASE_FHIR_URL, "directory-next");
            assertThat(last.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart())
                    .containsExactly("Practitioner".equals(type) ? "110020" : "pr-110020");
            assertThat(last.getLink("next")).isNull();
            Bundle beyond = rest.searchResources(user, type, Map.of("_offset", "2147483647"),
                    BASE_FHIR_URL, "directory-beyond");
            assertThat(beyond.getEntry()).isEmpty();
            assertThat(beyond.getLink("next")).isNull();
        }
    }

    @Test
    void shouldPageOnlyPermittedProviders_whenSearchingPractitionersAndRoles() {
        ProviderDao providers = mock(ProviderDao.class);
        Provider self = buildProvider("999998", "1", "FAKE-Self");
        Provider primary = buildProvider("999997", "1", "FAKE-Primary");
        Provider other = buildProvider("999996", "1", "FAKE-Other");
        when(providers.getProvider("999998")).thenReturn(self);
        when(providers.getProvider("999997")).thenReturn(primary);
        when(providers.getProvider("999996")).thenReturn(other);
        DemographicDao patients = mock(DemographicDao.class);
        Demographic patient = buildDemo(1001, "FAKE-Pat", "9991112222", "BC", "AC");
        patient.setProviderNo("999997");
        when(patients.getDemographicById(1001)).thenReturn(patient);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        FhirR4RestService rest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                patients, providers, mock(DocumentDao.class), mock(CtlDocumentDao.class), mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        var chart = new SmartAuthorizationService.SmartPrincipal(
                "g-chart", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Practitioner.rs patient/PractitionerRole.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        Bundle page = rest.searchResources(chart, "Practitioner", Map.of("_count", "1"), BASE_FHIR_URL, "chart");
        assertThat(page.getTotal()).isEqualTo(2);
        assertThat(page.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart()).containsExactly("999998");
        assertThat(page.getLink("next").getUrl()).contains("_offset=1");
        for (String type : List.of("Practitioner", "PractitionerRole")) {
            Bundle first = rest.searchResources(chart, type, Map.of("_count", "1", "_pretty", "true"),
                    BASE_FHIR_URL, "directory-post", true);
            assertThat(first.getTotal()).isEqualTo(2);
            assertThat(first.getLink("self").getUrl()).isEqualTo(BASE_FHIR_URL + "/" + type + "/_search");
            String prefix = BASE_FHIR_URL + "/" + type + "?_page=";
            assertThat(first.getLink("next").getUrl()).startsWith(prefix);
            Bundle last = rest.searchResources(chart, type, Map.of("_page", first.getLink("next").getUrl().substring(prefix.length())),
                    BASE_FHIR_URL, "directory-next");
            assertThat(last.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart())
                    .containsExactly("Practitioner".equals(type) ? "999997" : "pr-999997");
            assertThat(last.getLink("next")).isNull();
        }
        assertThat(rest.searchResources(chart, "PractitionerRole", Map.of("_offset", "1"), BASE_FHIR_URL, "roles", true)
                .getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart()).containsExactly("pr-999997");
        assertThat(rest.searchResources(chart, "Practitioner", Map.of("_id", "999996"), BASE_FHIR_URL, "other")
                .getEntry()).isEmpty();
        for (String reference : List.of("999998", "Practitioner/999998", BASE_FHIR_URL + "/Practitioner/999998",
                "https://EMR.example.test:443/carlos/fhir/r4/Practitioner/999998")) {
            assertThat(rest.searchResources(chart, "PractitionerRole", Map.of("practitioner", reference),
                    BASE_FHIR_URL, "self").getTotal()).isEqualTo(1);
        }
        for (String reference : List.of("https://partner.example.test/fhir/r4/Practitioner/999998",
                BASE_FHIR_URL + "/other/Practitioner/999998", "Patient/999998",
                "https://emr.example.test:9443/carlos/fhir/r4/Practitioner/999998")) {
            assertThat(rest.searchResources(chart, "PractitionerRole", Map.of("practitioner", reference),
                    BASE_FHIR_URL, "other-practitioner", true).getEntry()).isEmpty();
        }
        primary.setStatus("0");
        assertThat(rest.searchResources(chart, "Practitioner", Map.of(), BASE_FHIR_URL, "inactive").getTotal()).isOne();
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        assertThat(rest.searchResources(chart, "Practitioner", Map.of(), BASE_FHIR_URL, "locked").getEntry()).isEmpty();

        var user = new SmartAuthorizationService.SmartPrincipal(
                "g-user", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Practitioner.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThat(rest.searchResources(user, "Practitioner", Map.of(), BASE_FHIR_URL, "denied").getEntry()).isEmpty();
        verify(providers, never()).getActiveProviders(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(providers.getActiveProviders(true)).thenReturn(List.of(self, other, buildProvider("-1", "1", "FAKE-System")));
        assertThat(rest.searchResources(user, "Practitioner", Map.of(), BASE_FHIR_URL, "directory").getEntry())
                .extracting(e -> e.getResource().getIdElement().getIdPart()).containsExactly("999996", "999998");
        assertThat(rest.searchResources(user, "Practitioner", Map.of("_id", ""), BASE_FHIR_URL, "blank")
                .getEntry()).isEmpty();
        assertThatThrownBy(() -> rest.searchResources(user, "Practitioner", Map.of("unsupported", "x"),
                BASE_FHIR_URL, "unknown")).isInstanceOf(SmartProtocolException.class);
    }

    @Test
    void shouldRejectLikeWildcardsFilterMergedPatientsAndEnforceProgramDomain_onPatientSearch() {
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(bcAvail);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic activeDemo = buildDemo(1001, "FAKE-Smith", "9991112222", "BC", "AC");
        // HIGH-3: Real CARLOS merged child charts keep patientStatus="AC" and are tracked in demographic_merged!
        Demographic mergedDemo = buildDemo(1002, "FAKE-Smith", "9991112223", "BC", "AC");
        Demographic outOfDomainDemo = buildDemo(1003, "FAKE-Smith", "9991112224", "BC", "AC");
        when(demoDao.getDemographicById(1002)).thenReturn(mergedDemo);
        when(demoDao.findNumbersByIdentity(any())).thenReturn(List.of(1001, 1002, 1003));
        when(demoDao.getDemographics(List.of(1001, 1002, 1003)))
                .thenReturn(List.of(activeDemo, mergedDemo, outOfDomainDemo));

        DemographicMergedDao mergedDao = mock(DemographicMergedDao.class);
        DemographicMerged mergeRow = new DemographicMerged();
        mergeRow.setDemographicNo(1002);
        mergeRow.setMergedTo(1001);
        mergeRow.setDeleted(0);
        when(mergedDao.findCurrentByDemographicNo(1002)).thenReturn(List.of(mergeRow));
        when(mergedDao.findCurrentByDemographicNos(any())).thenReturn(List.of(mergeRow));

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        for (int id : List.of(1001, 1002, 1003)) {
            when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(String.valueOf(id)))).thenReturn(true);
            when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq(String.valueOf(id)))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(any(), eq(id))).thenReturn(true);
        }

        CaseManagementManager cmMgr = mock(CaseManagementManager.class);
        when(cmMgr.isClientInProgramDomain("999998", "1001")).thenReturn(true);
        when(cmMgr.isClientInProgramDomain("999998", "1003")).thenReturn(false);

        FhirR4RestService rest = new FhirR4RestService(
                policy, demoDao, mock(ProviderDao.class), mock(DocumentDao.class), mock(CtlDocumentDao.class),
                mock(ClinicDAO.class), sec, null);
        rest.setCaseManagementManager(cmMgr);
        rest.setDemographicMergedDao(mergedDao);

        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-m5", CLIENT_ID, "999998", 42, null, null, null,
                "user/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // Literal punctuation is escaped in the identity query. It must never broaden the search.
        for (String literal : List.of("%", "A_B", "Smith!", "Smith,John")) {
            assertThat(rest.searchResources(userPrincipal, "Patient", Map.of("family", literal),
                    BASE_FHIR_URL, "corr-m5-wild").getEntry()).isEmpty();
        }

        // HIGH-3: Merged patient (patientStatus=AC + demographic_merged row) returns 404 on read and is excluded from search!
        assertThatThrownBy(() -> rest.readResource(userPrincipal, "Patient", "1002", "corr-m5-merged"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));

        // M-5 + HIGH-3 + HIGH-5: With CAISI program domain enforced, both merged (1002) and out-of-domain (1003) are excluded!
        CarlosProperties props = CarlosProperties.getInstance();
        String prevProgram = props.getProperty("program");
        String prevShow = props.getProperty("program_domain.show_echart");
        try {
            props.setProperty("program", "true");
            props.setProperty("program_domain.show_echart", "false");
            Bundle results = rest.searchResources(
                    userPrincipal, "Patient", Map.of("family", "FAKE-Smith"), BASE_FHIR_URL, "corr-m5-ok");
            verify(demoDao, times(5)).getDemographics(List.of(1001, 1002, 1003));
            assertThat(results.getEntry())
                    .extracting(e -> e.getResource().getIdElement().getIdPart())
                    .doesNotContain("1002", "1003")
                    .containsExactly("1001");
        } finally {
            if (prevProgram == null) {
                props.remove("program");
            } else {
                props.setProperty("program", prevProgram);
            }
            if (prevShow == null) {
                props.remove("program_domain.show_echart");
            } else {
                props.setProperty("program_domain.show_echart", prevShow);
            }
        }
    }

    @Test
    void shouldRejectLaunchBeforeIssuingAHandle_whenPatientIsMissingOrMergedOrClientCaseDiffers() {
        SmartPlatformConfig config = new SmartPlatformConfig();
        config.setSmartEnabled(true);
        config.setFhirBaseUrl(BASE_FHIR_URL);
        SmartPlatformConfigDao settings = mock(SmartPlatformConfigDao.class);
        when(settings.findSingletonForReadLock()).thenReturn(Optional.of(config));
        SmartLaunchContextDao launches = mock(SmartLaunchContextDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");
        when(sec.hasPrivilege(staff, "_demographic", "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(staff, 1001)).thenReturn(true);
        DemographicDao charts = mock(DemographicDao.class);
        SmartEhrLaunchService service = new SmartEhrLaunchService(settings, launches, sec, null, FIXED_CLOCK);
        when(settings.findSingleton()).thenReturn(Optional.of(config));
        assertThat(service.requireConfiguredIssuer()).isEqualTo(BASE_FHIR_URL);
        service.setDemographicDao(charts);
        assertThatThrownBy(() -> service.createEhrLaunch(staff, 1001, null, null, null, "corr-no-merge-lookup"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(403));

        service.setDemographicMergedDao(mock(DemographicMergedDao.class));
        assertThatThrownBy(() -> service.createEhrLaunch(staff, 1001, null, null, null, "corr-missing"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(403));
        Demographic patient = buildDemo(1001, "FAKE-Smith", "9991112222", "BC", "MERGED");
        when(charts.getDemographicById(1001)).thenReturn(patient);
        assertThatThrownBy(() -> service.createEhrLaunch(staff, 1001, null, null, null, "corr-merged"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(403));

        // Simulate the case-insensitive equality used by MariaDB's utf8mb4_general_ci collation.
        patient.setPatientStatus("AC");
        SmartClient registered = new SmartClient();
        registered.setClientId("FAKE-App");
        registered.setEnabled(true);
        SmartClientDao clients = mock(SmartClientDao.class);
        when(clients.findByClientIdWithLock("FAKE-app", LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.of(registered));
        service.setClientDao(clients);
        assertThatThrownBy(() -> service.createEhrLaunch(staff, 1001, null, null, null, "corr-case", "FAKE-app"))
                .isInstanceOfSatisfying(SmartProtocolException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo("unauthorized_client"));
        verifyNoInteractions(launches);
    }

    @Test
    void shouldBoundAndConsumeLaunchContexts_whenStagingOrDenyingConsent() throws Exception {
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(cfg));

        ECKey key = new ECKeyGenerator(Curve.P_384).keyID("FAKE-m7-kid").generate();
        SmartClient client = new SmartClient();
        client.setId(1L);
        client.setClientId(CLIENT_ID);
        client.setDisplayName("FAKE App");
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksJson(new JWKSet(key.toPublicJWK()).toString());
        client.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        client.setAllowedScopes("launch patient/Patient.rs user/Patient.rs");
        client.setEnabled(true);

        SmartClient otherClient = new SmartClient();
        otherClient.setId(2L);
        otherClient.setClientId("FAKE-other-client");
        otherClient.setDisplayName("FAKE Other");
        otherClient.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        otherClient.setJwksJson(client.getJwksJson());
        otherClient.setRedirectUrisJson("[\"" + REDIRECT_URI + "\"]");
        otherClient.setAllowedScopes("launch patient/Patient.rs");
        otherClient.setEnabled(true);

        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));
        when(clientDao.findByClientIdWithLock(CLIENT_ID, LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.of(client));
        when(clientDao.findByClientId("FAKE-other-client")).thenReturn(Optional.of(otherClient));

        Map<String, SmartLaunchContext> launchesByHash = new ConcurrentHashMap<>();
        Map<Long, SmartLaunchContext> launchesById = new ConcurrentHashMap<>();
        AtomicLong seq = new AtomicLong(10L);
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        doAnswer(inv -> {
            SmartLaunchContext ctx = inv.getArgument(0);
            ctx.setId(seq.incrementAndGet());
            launchesByHash.put(ctx.getLaunchTokenHash(), ctx);
            launchesById.put(ctx.getId(), ctx);
            return null;
        }).when(launchDao).persist(any(SmartLaunchContext.class));
        when(launchDao.findByLaunchTokenHash(anyString()))
                .thenAnswer(inv -> Optional.ofNullable(launchesByHash.get(inv.getArgument(0))));
        when(launchDao.consumeAtomically(any(), any())).thenAnswer(inv -> {
            SmartLaunchContext ctx = launchesById.get(inv.getArgument(0));
            if (ctx == null || ctx.getConsumedAt() != null) {
                return 0;
            }
            ctx.setConsumedAt(inv.getArgument(1));
            return 1;
        });

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        Demographic patient = buildDemo(1001, "FAKE-Smith", "9991112222", "BC", "AC");
        DemographicDao charts = mock(DemographicDao.class);
        when(charts.getDemographicById(1001)).thenReturn(patient);
        DemographicMergedDao merges = mock(DemographicMergedDao.class);
        SmartEhrLaunchService launchSvc = new SmartEhrLaunchService(cfgDao, launchDao, sec, null, FIXED_CLOCK);
        launchSvc.setDemographicDao(charts);
        launchSvc.setDemographicMergedDao(merges);
        launchSvc.setClientDao(clientDao);
        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, launchDao, mock(SmartAuthorizationDao.class),
                mock(SmartJwtAssertionVerifier.class), mock(SmartIdTokenIssuer.class),
                mock(SmartDirectOneIdVerifier.class), new SmartOriginValidator(), sec, null, FIXED_CLOCK);
        authSvc.setDemographicDao(charts);
        authSvc.setDemographicMergedDao(merges);

        LoggedInInfo staff = fakeClinician(42, "999998");
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(
                staff, 1001, null, null, null, "corr-long-id", "a".repeat(129)))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));
        clearInvocations(cfgDao);
        var boundLaunch = launchSvc.createEhrLaunch(staff, 1001, null, null, null, "corr-m7", CLIENT_ID);
        var issuance = org.mockito.Mockito.inOrder(cfgDao, clientDao, launchDao);
        issuance.verify(cfgDao).findSingletonForReadLock();
        issuance.verify(clientDao).findByClientIdWithLock(CLIENT_ID, LockModeType.PESSIMISTIC_READ);
        issuance.verify(launchDao).persist(any(SmartLaunchContext.class));
        String challenge = s256("FAKE-m7-pkce-verifier-012345678901234567890123456789");

        // M-7: Launch bound to CLIENT_ID MUST reject staging by FAKE-other-client!
        assertThatThrownBy(() -> authSvc.stageAuthorizeRequest(
                "FAKE-other-client", REDIRECT_URI, "code", "launch patient/Patient.rs",
                "st-1", BASE_FHIR_URL, boundLaunch.launchToken(), challenge, "S256",
                BASE_FHIR_URL, "corr-m7-wrongclient", 42, "999998"))
                .isInstanceOf(SmartProtocolException.class);

        // M-7: Replaying /authorize for same launch replaces single PendingConsent slot (invalidating first handle).
        var staged1 = authSvc.stageAuthorizeRequest(
                CLIENT_ID, REDIRECT_URI, "code", "launch user/Patient.rs",
                "st-1", BASE_FHIR_URL, boundLaunch.launchToken(), challenge, "S256",
                BASE_FHIR_URL, "corr-m7-1", 42, "999998");
        var staged2 = authSvc.stageAuthorizeRequest(
                CLIENT_ID, REDIRECT_URI, "code", "launch user/Patient.rs",
                "st-2", BASE_FHIR_URL, boundLaunch.launchToken(), challenge, "S256",
                BASE_FHIR_URL, "corr-m7-2", 42, "999998");
        assertThat(authSvc.getPendingConsent(staged1.handle())).isEmpty();
        assertThat(authSvc.getPendingConsent(staged2.handle())).isPresent();

        // M-7: FhirSmartAuthorizeFilter exposes smartHasUserScope=true on GET /smart/consent for user/* scopes!
        FhirSmartAuthorizeFilter consentFilter = new FhirSmartAuthorizeFilter(
                authSvc, mock(SmartDirectOneIdVerifier.class), sec);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        consentFilter.setMaintenanceFilter(maintOff);

        // MED-11: Insecure HTTP GET /smart/consent is refused (400 https_required) fail-closed!
        MockHttpServletRequest insecureConsent = new MockHttpServletRequest("GET", "/carlos/smart/consent");
        insecureConsent.setSecure(false);
        insecureConsent.setParameter("request", staged2.handle());
        MockHttpServletResponse insecureConsentResp = new MockHttpServletResponse();
        consentFilter.doFilter(insecureConsent, insecureConsentResp, mock(FilterChain.class));
        assertThat(insecureConsentResp.getStatus()).isEqualTo(400);

        MockHttpServletRequest getConsent = new MockHttpServletRequest("GET", "/carlos/smart/consent");
        getConsent.setSecure(true);
        getConsent.setParameter("request", staged2.handle());
        staff.setSession(getConsent.getSession(true));
        getConsent.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);
        getConsent.getSession().setAttribute(SessionConstants.LOGGED_IN_SECURITY, staff.getLoggedInSecurity());
        getConsent.getSession().setAttribute(
                io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin", 42);
        io.github.carlos_emr.carlos.integration.smart.web.SmartBrowser.stage(
                getConsent, staged2.handle(), Instant.now().getEpochSecond());
        MockHttpServletResponse getConsentResp = new MockHttpServletResponse();
        var guard = mock(org.owasp.csrfguard.CsrfGuard.class, org.mockito.Mockito.RETURNS_DEEP_STUBS);
        when(guard.isEnabled()).thenReturn(true);
        when(guard.getTokenName()).thenReturn("CSRF-TOKEN");
        when(guard.getLogicalSessionExtractor().extract(any()).getKey()).thenReturn("FAKE-session-key");
        when(guard.getTokenService().getMasterToken("FAKE-session-key")).thenReturn("FAKE-csrf-token");
        try (var csrf = org.mockito.Mockito.mockStatic(org.owasp.csrfguard.CsrfGuard.class)) {
            csrf.when(org.owasp.csrfguard.CsrfGuard::getInstance).thenReturn(guard);
            consentFilter.doFilter(getConsent, getConsentResp, mock(FilterChain.class));
        }
        assertThat(getConsent.getAttribute("smartHasUserScope")).isEqualTo(Boolean.TRUE);

        // M-7: Denying consent consumes SmartLaunchContext atomically so the launch handle cannot be replayed!
        var deniedOutcome = authSvc.decideConsent(staged2.handle(), staff, false, "corr-m7-deny");
        assertThat(deniedOutcome.errorCode()).isEqualTo("access_denied");
        verify(launchDao).consumeAtomically(eq(staged2.launchContextId()), eq(NOW));
        assertThatThrownBy(() -> authSvc.stageAuthorizeRequest(
                CLIENT_ID, REDIRECT_URI, "code", "launch user/Patient.rs",
                "st-3", BASE_FHIR_URL, boundLaunch.launchToken(), challenge, "S256",
                BASE_FHIR_URL, "corr-m7-replay", 42, "999998"))
                .isInstanceOf(SmartProtocolException.class);

        // An explicit merge marker can appear after launch, even before a merge link is present.
        var nextLaunch = launchSvc.createEhrLaunch(staff, 1001, null, null, null, "corr-next", CLIENT_ID);
        var pending = authSvc.stageAuthorizeRequest(
                CLIENT_ID, REDIRECT_URI, "code", "launch patient/Patient.rs",
                "st-4", BASE_FHIR_URL, nextLaunch.launchToken(), challenge, "S256",
                BASE_FHIR_URL, "corr-next", 42, "999998");
        patient.setPatientStatus("MERGED");
        var declined = authSvc.decideConsent(pending.handle(), staff, true, "corr-after-merge");
        assertThat(declined.errorCode()).isEqualTo("access_denied");
        assertThat(declined.authorizationCode()).isNull();
        verify(launchDao).consumeAtomically(pending.launchContextId(), NOW);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldNeverInstantiateOntarioBeansOutsideOntario_andKeepSmartXmlClean() throws Exception {
        SmartFeatureAvailability bcAvail = new SmartFeatureAvailability(() -> "BC");

        // M-8: Ontario ObjectProviders are NEVER resolved when billregion != ON!
        ObjectProvider<OneIdGrantEnforcementService> oneIdProvider = mock(ObjectProvider.class);
        SmartDirectOneIdVerifier verifier = new SmartDirectOneIdVerifier(bcAvail);
        verifier.setEnforcementServiceProvider(oneIdProvider);
        assertThat(verifier.verify(99L).valid()).isFalse();
        verifyNoInteractions(oneIdProvider);

        ObjectProvider<EReferralConfigDao> refCfgProvider = mock(ObjectProvider.class);
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(bcAvail);
        policy.setConfigDaoProvider(refCfgProvider);
        assertThat(policy.supports("Patient")).isTrue();
        assertThat(policy.supports("ServiceRequest")).isFalse();
        verifyNoInteractions(refCfgProvider);

        ObjectProvider<EReferralRequestDao> reqDaoProvider = mock(ObjectProvider.class);
        ObjectProvider<EReferralCommunicationDao> commDaoProvider = mock(ObjectProvider.class);
        ObjectProvider<EReferralQuestionnaireResponseDao> qrDaoProvider = mock(ObjectProvider.class);
        FhirR4RestService rest = new FhirR4RestService(
                policy, activeChartDao(), mock(ProviderDao.class), mock(DocumentDao.class),
                mock(CtlDocumentDao.class), mock(ClinicDAO.class), mock(SecurityInfoManager.class), null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setRequestDaoProvider(reqDaoProvider);
        rest.setCommunicationDaoProvider(commDaoProvider);
        rest.setQrDaoProvider(qrDaoProvider);
        SmartAuthorizationService.SmartPrincipal p = new SmartAuthorizationService.SmartPrincipal(
                "g-m8", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/ServiceRequest.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        assertThatThrownBy(() -> rest.readResource(p, "ServiceRequest", "FAKE-1", "corr-m8"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(404));
        verifyNoInteractions(reqDaoProvider, commDaoProvider, qrDaoProvider);

        ObjectProvider<FhirProcessMessageDispatcher> msgDispProvider = mock(ObjectProvider.class);
        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                mock(SmartAuthorizationService.class), mock(SmartAdminService.class), List.of(), policy, FIXED_CLOCK);
        filter.setOntarioMessageDispatcherProvider(msgDispProvider);
        verifyNoInteractions(msgDispProvider);

        // M-8: applicationContextSmart.xml has ZERO eager references to Ontario ONE ID / eReferral beans.
        String smartXml = Files.readString(Path.of("src/main/resources/applicationContextSmart.xml"), StandardCharsets.UTF_8);
        assertThat(smartXml)
                .doesNotContain("oneIdGrantEnforcementService")
                .doesNotContain("fhirProcessMessageDispatcher")
                .doesNotContain("eReferralConfigDao")
                .doesNotContain("eReferralRequestDao")
                .doesNotContain("eReferralCommunicationDao")
                .doesNotContain("eReferralQuestionnaireResponseDao");
    }

    @Test
    void shouldGuardScheduledExpiry_withStartupReadinessAndShortBatches() throws Exception {
        // M-9: removeExpired() MUST NOT carry @Transactional!
        assertThat(SmartExpiryService.class.getMethod("removeExpired").getAnnotation(Transactional.class)).isNull();

        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        CdsImportMaintenanceService maint = mock(CdsImportMaintenanceService.class);
        PlatformTransactionManager txMgr = mock(PlatformTransactionManager.class);
        when(txMgr.getTransaction(any())).thenReturn(new SimpleTransactionStatus());

        SmartExpiryService expiry = new SmartExpiryService(jtiDao, launchDao, authDao, maint, FIXED_CLOCK);
        expiry.setSigningKeyDao(keyDao);
        expiry.setTransactionManager(txMgr);

        // M-9: skips completely before ClinicalStartupCoordinator is ready!
        ClinicalStartupCoordinator startup = mock(ClinicalStartupCoordinator.class);
        when(startup.isReady()).thenReturn(false);
        MockServletContext servletCtx = new MockServletContext();
        servletCtx.setAttribute(ClinicalStartupCoordinator.ATTRIBUTE, startup);
        expiry.setServletContext(servletCtx);

        expiry.removeExpired();
        verifyNoInteractions(jtiDao, launchDao, authDao, keyDao, txMgr);

        // Ready -> runs bounded batches + retired key deactivation with short TX!
        when(startup.isReady()).thenReturn(true);
        when(maint.isClinicalAccessBlocked()).thenReturn(false);
        when(jtiDao.deleteExpiredBeforeBatch(NOW, 500)).thenReturn(500, 12);
        expiry.removeExpired();
        verify(jtiDao, times(2)).deleteExpiredBeforeBatch(NOW, 500);
        verify(keyDao).deactivateRetiredBefore(NOW.minusSeconds(7200), NOW);
        verify(txMgr, atLeastOnce()).commit(any());

        // M-9: RuntimeException inside cleanup is contained (never propagates to scheduler thread).
        when(jtiDao.deleteExpiredBeforeBatch(NOW, 500)).thenThrow(new IllegalStateException("simulated DB blip"));
        expiry.removeExpired();
    }

    @Test
    void shouldDisconnectWithoutReadingBody_whenPartnerRejectsJwksRequest() throws Exception {
        var rejected = mock(java.net.HttpURLConnection.class);
        when(rejected.getResponseCode()).thenReturn(503);
        Class<?> cache = io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwksCacheService.class;
        Object result = ReflectionTestUtils.invokeMethod(cache, "read", rejected);
        assertThat(result).isNull();
        verify(rejected).disconnect();
        verify(rejected, never()).getInputStream();

        var accepted = mock(java.net.HttpURLConnection.class);
        when(accepted.getResponseCode()).thenReturn(200);
        when(accepted.getInputStream()).thenReturn(new java.io.ByteArrayInputStream(
                "FAKE-body".getBytes(StandardCharsets.UTF_8)));
        Object downloaded = ReflectionTestUtils.invokeMethod(cache, "read", accepted);
        assertThat(downloaded).isNotNull();
        verify(accepted).disconnect();
    }

    @Test
    void shouldDefaultOnlyNewClientsToEnabled_whenSavingWithoutAnExplicitState() {
        SmartClientDao clients = mock(SmartClientDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartAdminService service = new SmartAdminService(mock(SmartPlatformConfigDao.class), clients,
                mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), FIXED_CLOCK);
        String jwksUri = "https://partner.example.test/jwks";
        String scopes = "launch patient/Patient.rs";
        var client = service.registerClient(admin, CLIENT_ID, "Name", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, jwksUri, null, List.of(REDIRECT_URI), scopes);
        assertThat(client.isEnabled()).isTrue();
        client.setId(42L);
        when(clients.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(client));

        service.registerClient(admin, CLIENT_ID, "Name", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, jwksUri, null, List.of(REDIRECT_URI), scopes, false);
        assertThat(client.isEnabled()).isFalse();
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        service.setRevocationCollaborator(revoker);
        service.registerClient(admin, CLIENT_ID, "Rename", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, jwksUri, null, List.of(REDIRECT_URI), scopes);
        assertThat(client.isEnabled()).isFalse();
        verifyNoInteractions(revoker);
        service.registerClient(admin, CLIENT_ID, "Rename", SmartClient.AUTH_PRIVATE_KEY_JWT,
                null, jwksUri, null, List.of(REDIRECT_URI), scopes, true);
        assertThat(client.isEnabled()).isTrue();
        verify(revoker).revokeByClientId(CLIENT_ID, "CLIENT_CONFIG_CHANGED");
    }

    @Test
    void shouldRetainGrants_whenResubmittingSameBasicSecret() {
        SmartClientDao clients = mock(SmartClientDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartAdminService service = new SmartAdminService(mock(SmartPlatformConfigDao.class), clients,
                mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, mock(SmartAuditService.class), FIXED_CLOCK);
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        service.setRevocationCollaborator(revoker);
        String secret = "FAKE-client-secret-for-registration-tests";
        var client = service.registerClient(admin, CLIENT_ID, "Name", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                secret, null, null, List.of(REDIRECT_URI), "launch patient/Patient.rs", true);
        client.setId(42L);
        when(clients.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(client));
        String stored = client.getClientSecretHash();
        service.registerClient(admin, CLIENT_ID, "Rename", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                secret, null, null, List.of(REDIRECT_URI), "launch patient/Patient.rs", true);
        assertThat(client.getClientSecretHash()).isEqualTo(stored);
        verifyNoInteractions(revoker);
        service.registerClient(admin, CLIENT_ID, "Rotate", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                secret + "-changed", null, null, List.of(REDIRECT_URI), "launch patient/Patient.rs", true);
        verify(revoker).revokeByClientId(CLIENT_ID, "CLIENT_CONFIG_CHANGED");
    }

    @ParameterizedTest
    @SmartIssuerCases
    void shouldApplyUpgradeIssuerRules_whenSavingPlatformSettings(String issuer, boolean canonical) {
        var config = new SmartPlatformConfig();
        config.setSmartEnabled(true);
        config.setFhirBaseUrl(BASE_FHIR_URL);
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        var admin = fakeClinician(42, "999998");
        var service = platformAdminService(admin, config, revoker);

        if (canonical) {
            service.savePlatformConfig(admin, true, issuer);
            assertThat(config.getFhirBaseUrl()).isEqualTo(issuer.replaceFirst("/$", ""));
            verify(revoker).revokeAll("SMART_ISSUER_CHANGED");
        } else {
            assertThatThrownBy(() -> service.savePlatformConfig(admin, true, issuer))
                    .isInstanceOf(SmartProtocolException.class);
            assertThat(config.getFhirBaseUrl()).isEqualTo(BASE_FHIR_URL);
            verifyNoInteractions(revoker);
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = BASE_FHIR_URL)
    void shouldRevokeMigratedGrants_whenIssuerIsChangedBeforeEnabling(String legacyIssuer) {
        var config = new SmartPlatformConfig();
        config.setSmartEnabled(false);
        config.setFhirBaseUrl(legacyIssuer);
        var revoker = mock(SmartGrantRevocationCollaborator.class);
        var admin = fakeClinician(42, "999998");
        var service = platformAdminService(admin, config, revoker);

        String newIssuer = "https://new-emr.example.test/carlos/fhir/r4";
        service.savePlatformConfig(admin, false, newIssuer);
        verify(revoker).revokeAll("SMART_ISSUER_CHANGED");
        assertThat(config.isSmartEnabled()).isFalse();
        service.savePlatformConfig(admin, true, newIssuer);
        assertThat(config.isSmartEnabled()).isTrue();
        org.mockito.Mockito.verifyNoMoreInteractions(revoker);
    }

    private SmartAdminService platformAdminService(
            LoggedInInfo admin, SmartPlatformConfig config, SmartGrantRevocationCollaborator revoker) {
        var configs = mock(SmartPlatformConfigDao.class);
        when(configs.findSingletonForUpdate()).thenReturn(Optional.of(config));
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        var service = new SmartAdminService(configs, mock(SmartClientDao.class),
                mock(SmartSigningKeyDao.class), mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), security, null, FIXED_CLOCK);
        service.setRevocationCollaborator(revoker);
        return service;
    }

    @Test
    void shouldAuditOnlyChangedFields_whenSavingPlatformSettings() {
        SmartPlatformConfigDao configs = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig config = new SmartPlatformConfig();
        config.setSmartEnabled(true);
        config.setFhirBaseUrl(BASE_FHIR_URL);
        when(configs.findSingletonForUpdate()).thenReturn(Optional.of(config));
        SmartAuditService audit = mock(SmartAuditService.class);
        SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
        when(keys.findPrimaryActiveKey()).thenReturn(Optional.of(mock(SmartSigningKey.class)));
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartAdminService service = new SmartAdminService(configs, mock(SmartClientDao.class),
                keys, mock(SmartKeyEnvelopeService.class),
                new SmartOriginValidator(), sec, audit, FIXED_CLOCK);
        service.savePlatformConfig(admin, true, BASE_FHIR_URL + "/");
        verifyNoInteractions(audit);
        assertThat(config.getLastUpdateDate()).isNull();

        service.savePlatformConfig(admin, false, null);
        verify(audit).recordSuccess("999998", null, "SMART_PLATFORM_DISABLED", "ADMIN", null, null, null);
        service.savePlatformConfig(admin, true, BASE_FHIR_URL);
        verify(audit).recordSuccess("999998", null, "SMART_PLATFORM_ENABLED", "ADMIN", null, null, null);
        verify(audit, org.mockito.Mockito.times(2)).recordSuccess(
                "999998", null, "SMART_PLATFORM_ISSUER_UPDATED", "ADMIN", null, null, null);
    }

    @Test
    void shouldWriteAdminAuditsAndFallbackBaseUrl_whenConfigChanges() throws Exception {
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartAuditService audit = mock(SmartAuditService.class);
        SmartSigningKeyDao keys = mock(SmartSigningKeyDao.class);
        when(keys.findPrimaryActiveKey()).thenReturn(Optional.of(mock(SmartSigningKey.class)));
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "r", null)).thenReturn(true);

        SmartAdminService adminSvc = new SmartAdminService(
                cfgDao, mock(SmartClientDao.class), keys,
                mock(SmartKeyEnvelopeService.class), new SmartOriginValidator(), sec, audit, FIXED_CLOCK);

        // L-2: Missing singleton row throws 503 SmartProtocolException (not NoSuchElementException).
        when(cfgDao.findSingleton()).thenReturn(Optional.empty());
        assertThatThrownBy(() -> adminSvc.platformConfig(admin))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        // L-2: Changing issuer while already enabled emits SMART_PLATFORM_ISSUER_UPDATED in the same transaction.
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingletonForUpdate()).thenReturn(Optional.of(cfg));
        SmartGrantRevocationCollaborator revoker = mock(SmartGrantRevocationCollaborator.class);
        adminSvc.setRevocationCollaborator(revoker);

        adminSvc.savePlatformConfig(admin, true, "https://new-emr.example.test/carlos/fhir/r4");
        verify(revoker).revokeAll("SMART_ISSUER_CHANGED");
        verify(audit).recordSuccess("999998", null, "SMART_PLATFORM_ISSUER_UPDATED", "ADMIN", null, null, null);

        // L-2: EReferralOutboundRetryDeliveryHandler falls back to SmartPlatformConfigDao.fhirBaseUrl!
        EReferralConfigDao refCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig refCfg = new EReferralConfig();
        refCfg.setEnabled(true);
        refCfg.setDirectMessagingEnabled(true);
        refCfg.setPccgEndpointUrl("https://target.example.test/fhir/r4");
        refCfg.setFhirBaseUrl(" ");
        when(refCfgDao.findSingleton()).thenReturn(Optional.of(refCfg));
        SmartPlatformConfig smartCfg = new SmartPlatformConfig();
        smartCfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(smartCfg));

        EReferralOutboundTransport transport = mock(EReferralOutboundTransport.class);
        when(transport.redeliverViaDirectPartnerWithoutLogging(any(), any(), any(), any()))
                .thenReturn(new EReferralOutboundTransport.DeliveryResult(true, 200, null, "OK", null, "corr-l2", false));
        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest refReq = new EReferralRequest();
        refReq.setId(5L);
        refReq.setFhirServiceRequestId("FAKE-sr-l2");
        refReq.setWorkflowKind(EReferralRequest.WORKFLOW_EREFERRAL);
        refReq.setStatus("active");
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-l2")).thenReturn(Optional.of(refReq));

        EReferralOutboundRetryDeliveryHandler handler = new EReferralOutboundRetryDeliveryHandler(
                transport, refCfgDao, reqDao, mock(EReferralCommunicationDao.class), mock(EReferralDirectMessagingService.class));
        handler.setSmartPlatformConfigDao(cfgDao);

        EReferralMessageLog entry = new EReferralMessageLog();
        entry.setMessageHeaderId("mh-l2");
        entry.setEventCode(EReferralEventCode.NOTIFY_UPDATE_PROCESS_REQUEST.getCode());
        entry.setServiceRequestRef("FAKE-sr-l2");
        entry.setCorrelationId("corr-l2");
        var outcome = handler.attemptRedelivery(entry);
        assertThat(outcome.delivered()).isTrue();
        var bundleCaptor = org.mockito.ArgumentCaptor.forClass(Bundle.class);
        verify(transport).redeliverViaDirectPartnerWithoutLogging(
                eq("https://target.example.test/fhir/r4"), anyString(), bundleCaptor.capture(), eq("corr-l2"));
        assertThat(EReferralMessageBundleBuilder.encode(bundleCaptor.getValue())).contains(BASE_FHIR_URL);
    }

    private static EReferralQuestionnaireResponse storedAnswer(int patient, String value) {
        var row = new EReferralQuestionnaireResponse();
        row.setResponseJson("""
                {"resourceType":"QuestionnaireResponse","status":"completed","subject":{"reference":"Patient/%d"},
                 "item":[{"linkId":"1","answer":[{"valueString":"%s"}]}]}
                """.formatted(patient, value));
        return row;
    }

    private static Stream<Arguments> invalidStoredResponses() {
        var manyItems = new QuestionnaireResponse();
        manyItems.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        for (int i = 1; i <= 501; i++) {
            manyItems.addItem().setLinkId(Integer.toString(i)).addAnswer().setValue(new StringType("yes"));
        }
        var tooMany = new EReferralQuestionnaireResponse();
        tooMany.setResponseJson(EReferralMessageBundleBuilder.encode(manyItems));
        var nested = new QuestionnaireResponse();
        nested.setStatus(QuestionnaireResponse.QuestionnaireResponseStatus.COMPLETED);
        nested.addItem().setLinkId("first").addAnswer().setValue(new StringType("first"));
        var group = nested.addItem().setLinkId("group");
        for (int i = 1; i <= 16; i++) {
            group = group.addItem().setLinkId("level-" + i);
        }
        for (int i = 1; i <= 500; i++) {
            group.addItem().setLinkId("leaf-" + i).addAnswer().setValue(new StringType("nested"));
        }
        var tooDeep = new EReferralQuestionnaireResponse();
        tooDeep.setResponseJson(EReferralMessageBundleBuilder.encode(nested));
        var malformed = new EReferralQuestionnaireResponse();
        malformed.setResponseJson("{");
        return Stream.of(true, false).flatMap(download -> Stream.of(
                Arguments.of(download, "different patient", storedAnswer(2002, "fake-answer")),
                Arguments.of(download, "501 items", tooMany),
                Arguments.of(download, "over-depth items", tooDeep),
                Arguments.of(download, "oversized answer", storedAnswer(1001, "x".repeat(65_537))),
                Arguments.of(download, "malformed JSON", malformed),
                Arguments.of(download, "missing payload", new EReferralQuestionnaireResponse())));
    }

    @ParameterizedTest(name = "download={0}, {1}")
    @MethodSource("invalidStoredResponses")
    void shouldBlockEntireReferralPacket_whenAnyStoredResponseIsInvalid(
            boolean download, String reason, EReferralQuestionnaireResponse invalid) throws Exception {
        var composer = mock(EReferralPdfComposer.class);
        var response = requestReferralPdf(download, List.of(storedAnswer(1001, "valid"), invalid), composer);
        assertThat(response.getStatus()).as(reason).isEqualTo(409);
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(composer);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldPrintAllAnswersInOrder_whenStoredResponsesAreValid(boolean download) throws Exception {
        var composer = mock(EReferralPdfComposer.class);
        var answers = List.of(
                new SdcQuestionnaireService.ExtractedAnswer("1", "1", List.of("first"), false),
                new SdcQuestionnaireService.ExtractedAnswer("1", "1", List.of("second"), false));
        byte[] pdf = "%PDF-test".getBytes(StandardCharsets.US_ASCII);
        when(composer.compose(any(), isNull(), any(), eq(answers), any(), any())).thenReturn(pdf);
        var response = requestReferralPdf(
                download, List.of(storedAnswer(1001, "first"), storedAnswer(1001, "second")), composer);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).isEqualTo(pdf);
    }

    private MockHttpServletResponse requestReferralPdf(boolean download,
            List<EReferralQuestionnaireResponse> rows, EReferralPdfComposer composer) throws Exception {
        var on = new SmartFeatureAvailability(() -> "ON");
        var sec = mock(SecurityInfoManager.class);
        var clinician = fakeClinician(42, "999998");
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", null)).thenReturn(true);
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", "1001")).thenReturn(true);
        when(sec.hasPrivilege(clinician, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(clinician, 1001)).thenReturn(true);
        var requests = mock(EReferralRequestDao.class);
        var referral = new EReferralRequest();
        referral.setId(9L);
        referral.setDemographicNo(1001);
        when(requests.findByFhirServiceRequestId("fake-referral")).thenReturn(Optional.of(referral));
        var responses = mock(EReferralQuestionnaireResponseDao.class);
        when(responses.findByEReferralRequestId(9L)).thenReturn(rows);
        var request = new MockHttpServletRequest("GET", "/carlos/ereferral");
        request.getSession().setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        var response = new MockHttpServletResponse();
        var programs = mock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain("999998", "1001")).thenReturn(true);
        var communications = mock(EReferralCommunicationDao.class);
        var patients = mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class);
        if (download) {
            var action = newController(EReferralPdfDownloadController.class,
                    on, requests, responses, new SdcQuestionnaireService(), composer, sec, programs, communications, patients);
            EReferralPdfDownloadForm form = new EReferralPdfDownloadForm();
            form.setServiceRequestId("fake-referral");
            action.execute(request, response, form);
        } else {
            var action = newController(PrintEReferralPacketController.class,
                    sec, on, requests, responses, new SdcQuestionnaireService(), composer, programs, communications, patients);
            PrintEReferralPacketForm actionForm = new PrintEReferralPacketForm();
            actionForm.setServiceRequestId("fake-referral");
            action.execute(request, response, actionForm);
        }
        return response;
    }

    @Test
    void shouldFailClosedOnInvalidDemographicAndNonGetPdf_inEReferralActions() throws Exception {
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo clinician = fakeClinician(42, "999998");
        when(sec.hasPrivilege(clinician, SmartPrivileges.EREFERRAL, "r", null)).thenReturn(true);
        when(sec.hasPrivilege(clinician, SmartPrivileges.CON, "r", null)).thenReturn(true);

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest badDemoReq = new EReferralRequest();
        badDemoReq.setId(9L);
        badDemoReq.setFhirServiceRequestId("FAKE-sr-baddemo");
        badDemoReq.setDemographicNo(0); // invalid <= 0!
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-baddemo")).thenReturn(Optional.of(badDemoReq));

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/carlos/ereferral/viewDetail");
        getReq.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        MockHttpServletResponse getResp = new MockHttpServletResponse();

        // L-3: ViewEReferralDetailController fails closed with SecurityException when demographicNo <= 0!
        ViewEReferralDetailController viewAction = newController(ViewEReferralDetailController.class, sec, onAvail, reqDao,
                mock(EReferralCommunicationDao.class), mock(EReferralQuestionnaireResponseDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralMessageLogDao.class),
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                mock(EReferralConfigDao.class),
                new io.github.carlos_emr.carlos.integration.ereferral.sdc.SdcQuestionnaireService());
        ViewEReferralDetailForm form = new ViewEReferralDetailForm();
        form.setServiceRequestId("FAKE-sr-baddemo");
        assertThatThrownBy(() -> viewAction.execute(getReq, getResp, form)).isInstanceOf(SecurityException.class);

        // L-3: PDF actions reject POST with 405 Method Not Allowed!
        MockHttpServletRequest postReq = new MockHttpServletRequest("POST", "/carlos/ereferral/downloadPdf");
        postReq.getSession(true).setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
        MockHttpServletResponse postResp1 = new MockHttpServletResponse();

        EReferralPdfDownloadController dlAction = newController(EReferralPdfDownloadController.class,
                onAvail, reqDao, mock(EReferralQuestionnaireResponseDao.class),
                new SdcQuestionnaireService(), mock(EReferralPdfComposer.class), sec);
        dlAction.execute(postReq, postResp1, new EReferralPdfDownloadForm());
        assertThat(postResp1.getStatus()).isEqualTo(405);

        MockHttpServletResponse postResp2 = new MockHttpServletResponse();
        PrintEReferralPacketController printAction = newController(PrintEReferralPacketController.class,
                sec, onAvail, reqDao, mock(EReferralQuestionnaireResponseDao.class),
                new SdcQuestionnaireService(), mock(EReferralPdfComposer.class));
        printAction.execute(postReq, postResp2, new PrintEReferralPacketForm());
        assertThat(postResp2.getStatus()).isEqualTo(405);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRejectSystemScopesAndPublishSearchParams_inDiscoveryAndAdmin() {
        // L-4: discovery omits write scopes when writeScopesEnabled=false and includes them when true.
        List<String> nonOnScopes = (List<String>) SmartDiscoveryDocumentBuilder
                .buildSmartConfiguration(BASE_FHIR_URL, false).get("scopes_supported");
        assertThat(nonOnScopes)
                .contains("user/*.rs", "user/*.read")
                .doesNotContain("user/*.cruds", "user/*.write");
        List<String> onScopes = (List<String>) SmartDiscoveryDocumentBuilder
                .buildSmartConfiguration(BASE_FHIR_URL, true).get("scopes_supported");
        assertThat(onScopes).contains("user/*.cruds", "user/*.write");

        // L-4: registerClient rejects system/* scopes.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);
        SmartAdminService adminSvc = new SmartAdminService(
                mock(SmartPlatformConfigDao.class), mock(SmartClientDao.class), mock(SmartSigningKeyDao.class),
                mock(SmartKeyEnvelopeService.class), new SmartOriginValidator(), sec, null, FIXED_CLOCK);
        assertThatThrownBy(() -> adminSvc.registerClient(
                admin, "FAKE-sys-client", "FAKE Sys", SmartClient.AUTH_CLIENT_SECRET_BASIC,
                "FAKE-strong-secret-0123456789", null, null, List.of(REDIRECT_URI), "system/Patient.rs", true))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getErrorCode()).isEqualTo("invalid_scope"));

        // L-7: CapabilityStatement publishes _id searchParam on Practitioner and practitioner on PractitionerRole!
        String capJson = SmartDiscoveryDocumentBuilder.buildCapabilityStatementJson(BASE_FHIR_URL, false, false);
        assertThat(capJson).contains("\"type\": \"Practitioner\"").contains("\"name\": \"_id\"");
        assertThat(capJson).contains("\"type\": \"PractitionerRole\"").contains("\"name\": \"practitioner\"");
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldEnforcePrivilegeOrderInactivityAndRateLimits_onLaunchAndAuthorize() throws Exception {
        // L-6: CreateSmartLaunchController checks _demographic r BEFORE MFA/HTTPS and rejects demographicNo <= 0 (400).
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo staff = fakeClinician(42, "999998");
        SmartEhrLaunchService launchSvc = mock(SmartEhrLaunchService.class);

        MockHttpServletRequest insecureReq = new MockHttpServletRequest("POST", "/carlos/smart/launch");
        insecureReq.setSecure(false);
        staff.setSession(insecureReq.getSession(true));
        insecureReq.getSession().setAttribute(staff.LOGGED_IN_INFO_KEY, staff);

        // Missing global _demographic r throws SecurityException BEFORE HTTPS/MFA 403!
        CreateSmartLaunchController action = new CreateSmartLaunchController(sec, providerOf(launchSvc));
        CreateSmartLaunchForm form = new CreateSmartLaunchForm();
        form.setDemographicNo(1001);
        assertThatThrownBy(() -> action.execute(insecureReq, new MockHttpServletResponse(), form, PageRequests.noProblems(), PageRequests.messages())).isInstanceOf(SecurityException.class);

        // With global _demographic r + HTTPS + native MFA, demographicNo <= 0 returns 400!
        when(sec.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)).thenReturn(true);
        insecureReq.setSecure(true);
        insecureReq.getSession().setAttribute(
                io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin", 42);
        MockHttpServletResponse badDemoResp = new MockHttpServletResponse();
        CreateSmartLaunchController zeroDemoAction = new CreateSmartLaunchController(sec, providerOf(launchSvc));
        CreateSmartLaunchForm zeroDemoActionForm = new CreateSmartLaunchForm();
        zeroDemoActionForm.setDemographicNo(0);
        zeroDemoAction.execute(insecureReq, badDemoResp, zeroDemoActionForm, PageRequests.noProblems(), PageRequests.messages());
        assertThat(badDemoResp.getStatus()).isEqualTo(400);

        // L-6 + MED-6: SmartJtiReplayDao uses atomic INSERT IGNORE (1=fresh, 0=replay) and propagates DB outages.
        SmartJtiReplayDao jtiDao = new SmartJtiReplayDao();
        EntityManager em = mock(EntityManager.class);
        Query nativeQ = mock(Query.class);
        when(em.createNativeQuery(anyString())).thenReturn(nativeQ);
        when(nativeQ.setParameter(anyString(), any())).thenReturn(nativeQ);
        ReflectionTestUtils.setField(jtiDao, "entityManager", em);

        when(nativeQ.executeUpdate()).thenReturn(1);
        assertThat(jtiDao.recordIfFresh(CLIENT_ID, "FAKE-hash", NOW.plusSeconds(60), NOW)).isTrue();

        when(nativeQ.executeUpdate()).thenReturn(0);
        assertThat(jtiDao.recordIfFresh(CLIENT_ID, "FAKE-hash", NOW.plusSeconds(60), NOW)).isFalse();

        when(nativeQ.executeUpdate()).thenThrow(
                new PersistenceException("down", new SQLException("connection refused", "08001")));
        assertThatThrownBy(() -> jtiDao.recordIfFresh(CLIENT_ID, "FAKE-hash", NOW.plusSeconds(60), NOW))
                .isInstanceOf(PersistenceException.class);

        // L-6: FhirSmartProtocolFilter rejects expired browser session (>60m inactivity on last_request_time).
        SmartAuthorizationService authSvc = mock(SmartAuthorizationService.class);
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(authSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(authSvc.resolveFhirBaseUrl(any(), any())).thenReturn(BASE_FHIR_URL);

        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                authSvc, mock(SmartAdminService.class), List.of(),
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);

        MockHttpServletRequest staleReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/smart/authorize");
        staleReq.setSecure(true);
        staleReq.setContextPath("/carlos");
        staleReq.setServletPath("/fhir/r4/smart/authorize");
        staleReq.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, staff.getLoggedInSecurity());
        staleReq.getSession().setAttribute("user", "999998");
        staleReq.getSession().setAttribute("last_request_time", new Date(NOW.minusSeconds(3700).toEpochMilli()));
        MockHttpServletResponse staleResp = new MockHttpServletResponse();
        filter.doFilter(staleReq, staleResp, mock(FilterChain.class));
        assertThat(staleResp.getStatus()).isEqualTo(401);
        assertThat(staleResp.getContentAsString()).contains("login_required");

        // L-6: carlos.properties includes /smart/launch and /smart/consent in WAF_RATE_LIMIT_PATHS!
        String props = Files.readString(Path.of("src/main/resources/carlos.properties"), StandardCharsets.UTF_8);
        assertThat(props).contains("/smart/launch=60/60").contains("/smart/consent=60/60");
    }

    private static CtlDocument documentLink(int documentNo, int patient, String status) {
        CtlDocument link = new CtlDocument();
        link.setId(new CtlDocumentPK("demographic", patient, documentNo));
        link.setStatus(status);
        return link;
    }

    private static QueueDocumentLink queueLink(int documentNo, int queueNo, String status) {
        QueueDocumentLink link = new QueueDocumentLink();
        link.setDocId(documentNo);
        link.setQueueId(queueNo);
        link.setStatus(status);
        return link;
    }

    private static Document buildDoc(
            int docNo, String doctype, String desc, char status, boolean restrictToProgram, Integer programId) {
        Document doc = new Document();
        doc.setDocumentNo(docNo);
        doc.setDoctype(doctype);
        doc.setDocdesc(desc);
        doc.setContenttype("application/pdf");
        doc.setStatus(status);
        doc.setRestrictToProgram(restrictToProgram);
        doc.setProgramId(programId);
        return doc;
    }

    private static DemographicDao activeChartDao() {
        var patients = mock(DemographicDao.class);
        when(patients.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Pat", "9991112222", "ON", "AC"));
        return patients;
    }

    private static Demographic buildDemo(int demoNo, String lastName, String hin, String hcType, String status) {
        Demographic d = new Demographic();
        d.setDemographicNo(demoNo);
        d.setFirstName("FAKE");
        d.setLastName(lastName);
        d.setHin(hin);
        d.setHcType(hcType);
        d.setPatientStatus(status);
        return d;
    }

    private static Provider buildProvider(String providerNo, String status, String lastName) {
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setStatus(status);
        p.setFirstName("FAKE");
        p.setLastName(lastName);
        return p;
    }

    private static ServiceRequest buildFakeSr(String id) {
        ServiceRequest sr = new ServiceRequest();
        sr.setId(id);
        sr.setStatus(ServiceRequest.ServiceRequestStatus.ACTIVE);
        sr.setIntent(ServiceRequest.ServiceRequestIntent.ORDER);
        return sr;
    }

    private static Patient buildFakePatient(String id, String hin) {
        Patient p = new Patient();
        p.setId(id);
        p.addIdentifier().setSystem(EReferralEventCode.ONTARIO_HCN_SYSTEM).setValue(hin);
        p.addName().setFamily("FAKE-Patient").addGiven("FAKE");
        return p;
    }

    private static LoggedInInfo fakeClinician(int secNo, String provNo) {
        LoggedInInfo info = new LoggedInInfo();
        Security sec = new Security();
        sec.setSecurityNo(secNo);
        sec.setProviderNo(provNo);
        Provider prov = new Provider();
        prov.setProviderNo(provNo);
        prov.setFirstName("FAKE");
        prov.setLastName("Clinician");
        info.setLoggedInSecurity(sec);
        info.setLoggedInProvider(prov);
        info.setSession(new org.springframework.mock.web.MockHttpSession());
        return info;
    }

    private static String signAssertion(ECKey key, String clientId, String aud, String jti, Instant now)
            throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(clientId)
                .subject(clientId)
                .audience(aud)
                .jwtID(jti)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(120)))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new ECDSASigner(key));
        return jwt.serialize();
    }

    private static String s256(String verifier) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }
}
