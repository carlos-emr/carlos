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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyOperation;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.admin.service.ProviderPrivilegeService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.CtlDocumentPK;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.QueueDocumentLink;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralCommunicationDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralConfigDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralQuestionnaireResponseDao;
import io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestDao;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import io.github.carlos_emr.carlos.integration.fhir.r4.ClinicalResourceMapper;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4ResourcePolicy;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestEndpointDispatcher;
import io.github.carlos_emr.carlos.integration.fhir.r4.FhirR4RestService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.protocol.SmartOriginValidator;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartIdTokenIssuer;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartJwtAssertionVerifier;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartKeyEnvelopeService;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuditLogDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartAuthorizationDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartClientDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartJtiReplayDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartLaunchContextDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartPlatformConfigDao;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuthorization;
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import io.github.carlos_emr.carlos.integration.smart.model.SmartLaunchContext;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuditService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAuthorizationService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartDirectOneIdVerifier;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.integration.smart.service.SmartReplayProtectionService;
import io.github.carlos_emr.carlos.demographic.cdsimport.web.CdsImportMaintenanceFilter;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchController;
import io.github.carlos_emr.carlos.integration.smart.web.CreateSmartLaunchForm;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartAuthorizeFilter;
import io.github.carlos_emr.carlos.integration.smart.web.FhirSmartProtocolFilter;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyController;
import io.github.carlos_emr.carlos.integration.smart.web.RotateSmartSigningKeyForm;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientController;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartClientForm;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfigController;
import io.github.carlos_emr.carlos.integration.smart.web.SaveSmartConfigForm;
import io.github.carlos_emr.carlos.integration.smart.web.SmartBrowser;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.persistence.LockModeType;
import jakarta.servlet.FilterChain;
import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.hibernate.exception.LockAcquisitionException;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.DocumentReference;
import org.hl7.fhir.r4.model.Patient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.owasp.csrfguard.CsrfGuard;
import org.owasp.csrfguard.session.LogicalSession;
import org.owasp.csrfguard.token.service.TokenService;
import org.owasp.csrfguard.token.storage.LogicalSessionExtractor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Adversarial multi-agent security remediation tests for PR #7562 covering SMART OAuth2,
 * transaction boundaries, FHIR R4 search/allowlist/batching/pagination, admin actions,
 * and privilege revocation edge cases. Uses synthetic {@code FAKE-*} fixtures only.
 *
 * @since 2026-12-27
 */
@Tag("unit")
@Tag("security")
@DisplayName("PR #7562 — Adversarial SMART OAuth2, FHIR R4 & Admin Security Remediations")
class Pr7562SmartFhirRemediationUnitTest {

    private static final String BASE_FHIR_URL = "https://clinic.example.test/carlos/fhir/r4";
    private static final String CLIENT_ID = "FAKE-smart-client-adv";
    private static final Instant NOW = Instant.parse("2026-12-27T04:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Test
    void shouldRejectUnrecognizedSearchParamsAndSupportPatientIdAndCrossPatientReferralFilters_onFhirSearch() {
        EReferralConfigDao refCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig refCfg = new EReferralConfig();
        refCfg.setEnabled(true);
        refCfg.setDirectMessagingEnabled(true);
        when(refCfgDao.findSingleton()).thenReturn(Optional.of(refCfg));
        FhirR4ResourcePolicy policy = new FhirR4ResourcePolicy(
                new SmartFeatureAvailability(() -> "ON"), refCfgDao);

        DemographicDao demoDao = mock(DemographicDao.class);
        Demographic demo1001 = buildDemo(1001, "FAKE-Alpha", "ABCD12345678", "QC", "AC");
        Demographic demo2002 = buildDemo(2002, "FAKE-Beta", "9992223333", "ON", "AC");
        when(demoDao.getDemographicById(1001)).thenReturn(demo1001);
        when(demoDao.getDemographicById(2002)).thenReturn(demo2002);
        when(demoDao.searchByNormalizedHealthCard("abcd12345678")).thenReturn(List.of(demo1001));

        EReferralRequestDao reqDao = mock(EReferralRequestDao.class);
        EReferralRequest sr2002 = new EReferralRequest();
        sr2002.setId(202L);
        sr2002.setFhirServiceRequestId("FAKE-sr-2002");
        sr2002.setDemographicNo(2002);
        sr2002.setStatus("active");
        sr2002.setAppointmentsJson("""
                [{"id":"fake-visit","status":"booked","start":"2027-02-01T14:30:00Z","end":"2027-02-01T15:00:00Z"}]
                """);
        sr2002.setTaskStatus("requested");
        sr2002.setLastUpdateDate(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        when(reqDao.findByFhirServiceRequestId("FAKE-sr-2002")).thenReturn(Optional.of(sr2002));
        when(reqDao.searchActive(
                eq(new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("EXT-2002"))),
                eq(0), anyInt()))
                .thenReturn(List.of(sr2002));
        when(reqDao.countActive(
                eq(new io.github.carlos_emr.carlos.integration.ereferral.dao.EReferralRequestCriteria(null, null, null, null, null, java.util.Set.of("EXT-2002"))))).thenReturn(1L);

        EReferralCommunicationDao commDao = mock(EReferralCommunicationDao.class);
        EReferralCommunication comm = new EReferralCommunication();
        comm.setId(303L);
        comm.setFhirCommunicationId("FAKE-comm-2002");
        comm.setEreferralRequestId(202L);
        comm.setDirection("INBOUND");
        comm.setSenderRole("REQUESTER");
        comm.setMessageText("FAKE note");
        comm.setSentAt(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        when(commDao.findByEReferralRequestId(202L)).thenReturn(List.of(comm));

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(sec.readOnlySnapshot(any(), any())).thenCallRealMethod();
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        for (int id : List.of(1001, 2002)) {
            when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq(String.valueOf(id)))).thenReturn(true);
            when(sec.isAllowedAccessToPatientRecord(any(), eq(id))).thenReturn(true);
            when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), eq(String.valueOf(id)))).thenReturn(true);
        }
        when(sec.hasPrivilege(any(), eq("_ereferral"), eq("r"), isNull())).thenReturn(true);

        SmartAuditService audit = mock(SmartAuditService.class);
        FhirR4RestService rest = new FhirR4RestService(
                policy, demoDao, mock(ProviderDao.class), mock(DocumentDao.class),
                reqDao, commDao, mock(EReferralQuestionnaireResponseDao.class), sec, audit);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));

        SmartAuthorizationService.SmartPrincipal userWithLaunch1001 = new SmartAuthorizationService.SmartPrincipal(
                "g-u1", CLIENT_ID, "999998", 42, 1001, null, null,
                "user/Patient.rs user/DocumentReference.rs user/ServiceRequest.rs user/Task.rs user/Communication.rs user/Appointment.rs",
                null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        SmartAuthorizationService.SmartPrincipal patient1001 = new SmartAuthorizationService.SmartPrincipal(
                "g-p1", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        // H-1: Unrecognized search parameters fail closed with HTTP 400 across all resource types.
        assertThatThrownBy(() -> rest.searchResources(userWithLaunch1001, "Patient", Map.of("gender", "male"), BASE_FHIR_URL, "c1"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));
        assertThatThrownBy(() -> rest.searchResources(userWithLaunch1001, "DocumentReference", Map.of("subject", "Patient/2002"), BASE_FHIR_URL, "c2"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));
        assertThatThrownBy(() -> rest.searchResources(userWithLaunch1001, "Task", Map.of("for", "Patient/2002"), BASE_FHIR_URL, "c3"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));
        assertThatThrownBy(() -> rest.searchResources(userWithLaunch1001, "Appointment", Map.of("actor", "Practitioner/1"), BASE_FHIR_URL, "c4"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // H-1: Patient?_id= enforces patient compartment (empty bundle + DENIED audit without DAO lookup) and works for user/Patient.rs.
        Bundle crossIdDenied = rest.searchResources(patient1001, "Patient", Map.of("_id", "2002"), BASE_FHIR_URL, "c5");
        assertThat(crossIdDenied.getEntry()).isEmpty();
        verify(demoDao, never()).getDemographicById(2002);
        verify(audit).record(eq("999998"), eq(2002), eq("FHIR_SEARCH:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c5"), eq("CROSS_PATIENT_ACCESS_DENIED"));
        Bundle idMatch = rest.searchResources(userWithLaunch1001, "Patient", Map.of("_id", "2002"), BASE_FHIR_URL, "c6");
        assertThat(idMatch.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart()).containsExactly("2002");

        // Case-insensitive Quebec RAMQ HIN matching works.
        Bundle qcHin = rest.searchResources(userWithLaunch1001, "Patient", Map.of("identifier", "abcd12345678"), BASE_FHIR_URL, "c7");
        assertThat(qcHin.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart()).containsExactly("1001");
        when(sec.hasPrivilegeReadOnly(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(false);
        Bundle deniedHin = rest.searchResources(userWithLaunch1001, "Patient",
                Map.of("identifier", "abcd12345678"), BASE_FHIR_URL, "c7-denied");
        assertThat(deniedHin.getEntry()).isEmpty();
        verify(audit).record(eq("999998"), eq(1001), eq("FHIR_SEARCH:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c7-denied"), eq("CHART_ACCESS_DENIED"));

        // H-1: user/* queries with explicit cross-patient focus/based-on/identifier find patient 2002 even when launch patient is 1001.
        Bundle taskCross = rest.searchResources(userWithLaunch1001, "Task", Map.of("focus", "ServiceRequest/FAKE-sr-2002"), BASE_FHIR_URL, "c8");
        assertThat(taskCross.getEntry()).hasSize(1);
        Bundle commCross = rest.searchResources(userWithLaunch1001, "Communication", Map.of("based-on", "ServiceRequest/FAKE-sr-2002"), BASE_FHIR_URL, "c9");
        assertThat(commCross.getEntry()).hasSize(1);
        Bundle srCross = rest.searchResources(userWithLaunch1001, "ServiceRequest", Map.of("identifier", "EXT-2002"), BASE_FHIR_URL, "c10");
        assertThat(srCross.getEntry()).hasSize(1);

        // Neither punctuation loss nor an unverifiable issuer should match the other chart's order.
        assertThat(rest.searchResources(userWithLaunch1001, "ServiceRequest", Map.of("identifier", "EXT-/2002"),
                BASE_FHIR_URL, "punctuated-id").getEntry()).isEmpty();
        assertThatThrownBy(() -> rest.searchResources(userWithLaunch1001, "ServiceRequest",
                Map.of("identifier", "urn:clinic|EXT-2002"), BASE_FHIR_URL, "qualified-id"))
                .isInstanceOfSatisfying(SmartProtocolException.class, ex -> assertThat(ex.getHttpStatus()).isEqualTo(400));

        for (String type : List.of("Task", "Communication", "Appointment")) {
            String parameter = "Task".equals(type) ? "focus" : "based-on";
            String path = "/ServiceRequest/FAKE-sr-2002";
            for (String reference : List.of("FAKE-sr-2002", BASE_FHIR_URL + path,
                    "HTTPS://CLINIC.example.test:443/carlos/fhir/r4" + path)) {
                assertThat(rest.searchResources(userWithLaunch1001, type, Map.of(parameter, reference),
                        BASE_FHIR_URL, "local-reference").getEntry()).as("%s local reference", type).hasSize(1);
            }
            for (String prefix : List.of("https://remote.example.test/fhir/r4", BASE_FHIR_URL + "/other", "other",
                    "https://clinic.example.test:8443/carlos/fhir/r4", "https://clinic.example.test/Carlos/fhir/r4")) {
                assertThat(rest.searchResources(userWithLaunch1001, type, Map.of(parameter, prefix + path),
                        BASE_FHIR_URL, "foreign-reference").getEntry()).as("%s nonlocal reference", type).isEmpty();
            }
        }

        // Wrong resource type prefix in focus= returns empty bundle (never strips Patient/ to match ServiceRequest/FAKE-sr-2002).
        Bundle wrongPrefixTask = rest.searchResources(
                userWithLaunch1001, "Task", Map.of("focus", "Patient/FAKE-sr-2002"), BASE_FHIR_URL, "c11");
        assertThat(wrongPrefixTask.getEntry()).isEmpty();

        // M-8: Locked patient targeted probe via Patient?_id=3003 returns empty bundle AND records DENIED audit.
        Demographic lockedDemo = buildDemo(3003, "FAKE-Locked", "9993334444", "ON", "AC");
        when(demoDao.getDemographicById(3003)).thenReturn(lockedDemo);
        Bundle lockedProbe = rest.searchResources(userWithLaunch1001, "Patient", Map.of("_id", "3003"), BASE_FHIR_URL, "c12");
        assertThat(lockedProbe.getEntry()).isEmpty();
        verify(audit).record(eq("999998"), eq(3003), eq("FHIR_SEARCH:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c12"), eq("CHART_ACCESS_DENIED"));

        demo2002.setPatientStatus("MERGED");
        assertThat(rest.searchResources(userWithLaunch1001, "Patient", Map.of("_id", "2002"), BASE_FHIR_URL, "c13")
                .getEntry()).isEmpty();
        verify(audit).record(eq("999998"), eq(2002), eq("FHIR_SEARCH:Patient"),
                eq("POS_SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c13"), eq("CHART_ACCESS_DENIED"));
    }

    @Test
    void shouldUseBatchOwnershipLoadingAndCacheProgramDomain_onDocumentReferenceSearch() {
        DocumentDao docDao = mock(DocumentDao.class);
        CtlDocumentDao ctlDao = mock(CtlDocumentDao.class);
        PatientLabRoutingDao plrDao = mock(PatientLabRoutingDao.class);
        QueueDocumentLinkDao queueDao = mock(QueueDocumentLinkDao.class);
        ProgramManager2 programMgr = mock(ProgramManager2.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), anyString(), eq("r"), org.mockito.ArgumentMatchers.nullable(String.class)))
                .thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        List<Document> docs = new ArrayList<>();
        List<CtlDocument> links = new ArrayList<>();
        for (int i = 10; i >= 1; i--) {
            Document d = new Document();
            d.setDocumentNo(i);
            d.setDoctype("lab");
            d.setDocdesc("FAKE doc " + i);
            d.setStatus('A');
            d.setRestrictToProgram(true);
            d.setProgramId(55);
            docs.add(d);
            CtlDocument link = new CtlDocument();
            link.setId(new CtlDocumentPK("demographic", 1001, i));
            link.setStatus("A");
            links.add(link);
        }
        when(docDao.findActiveByDemographicId(eq(1001), isNull(), anyInt())).thenReturn(docs);
        when(docDao.findActiveByDemographicId(eq(1001), eq(1), anyInt())).thenReturn(List.of());
        when(ctlDao.findDemographicLinksByDocumentNos(any())).thenReturn(links);
        when(plrDao.findDocRoutesByDocumentNos(any())).thenReturn(List.of());
        QueueDocumentLink qLink = new QueueDocumentLink();
        qLink.setDocId(10);
        qLink.setQueueId(7);
        qLink.setStatus("A");
        when(queueDao.findQueueLinksByDocumentIds(any())).thenReturn(List.of(qLink));
        ProgramProvider pp = new ProgramProvider();
        pp.setProgramId(55L);
        when(programMgr.getProgramDomain(any(), eq("999998"))).thenReturn(List.of(pp));

        DemographicDao demoDao = mock(DemographicDao.class);
        when(demoDao.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Alpha", "9991112222", "BC", "AC"));
        FhirR4RestService rest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                demoDao, mock(ProviderDao.class), docDao, ctlDao,
                mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(mock(DemographicMergedDao.class));
        rest.setPatientLabRoutingDao(plrDao);
        rest.setQueueDocumentLinkDao(queueDao);
        rest.setProgramManager2(programMgr);

        SmartAuthorizationService.SmartPrincipal principal = new SmartAuthorizationService.SmartPrincipal(
                "g-batch", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/DocumentReference.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        Bundle result = rest.searchResources(principal, "DocumentReference", Map.of("_count", "10"), BASE_FHIR_URL, "corr-batch");
        assertThat(result.getEntry()).hasSize(10);

        // H-2: Batch DAOs called once per chunk; single-doc N+1 DAOs NEVER called; programDomain loaded once!
        verify(ctlDao, times(1)).findDemographicLinksByDocumentNos(any());
        verify(plrDao, times(1)).findDocRoutesByDocumentNos(any());
        verify(queueDao, times(1)).findQueueLinksByDocumentIds(any());
        verify(ctlDao, never()).findByDocumentNoAndModule(anyInt(), anyString());
        verify(plrDao, never()).findByLabNoAndLabType(anyInt(), anyString());
        verify(queueDao, never()).getQueueFromDocument(anyInt());
        verify(programMgr, times(1)).getProgramDomain(any(), eq("999998"));
        verify(demoDao).getDemographicById(1001);
    }

    @Test
    void shouldBatchChartChecksAndPageOnlyVisiblePatients_onPatientFamilySearch() {
        DemographicDao demoDao = mock(DemographicDao.class);
        List<Demographic> page1 = new ArrayList<>();
        List<String> firstObjects = new ArrayList<>(List.of("_demographic"));
        for (int i = 1; i <= 200; i++) {
            page1.add(buildDemo(i, "FAKE-Common", "999000" + String.format("%04d", i), "BC", "AC"));
            firstObjects.add("_demographic$" + i);
            firstObjects.add("_eChart$" + i);
        }
        List<Demographic> page2 = new ArrayList<>();
        for (int i = 201; i <= 207; i++) {
            page2.add(buildDemo(i, "FAKE-Common", "9990000" + i, "BC", i == 201 ? " MERGED " : "AC"));
        }
        List<Integer> firstIds = page1.stream().map(Demographic::getDemographicNo).toList();
        List<Integer> secondIds = page2.stream().map(Demographic::getDemographicNo).toList();
        when(demoDao.findNumbersByIdentity(any())).thenReturn(
                java.util.stream.Stream.concat(firstIds.stream(), secondIds.stream()).toList());
        when(demoDao.getDemographics(firstIds)).thenReturn(page1);
        when(demoDao.getDemographics(secondIds)).thenReturn(page2);
        DemographicMergedDao merges = mock(DemographicMergedDao.class);
        DemographicMerged merged = new DemographicMerged();
        merged.setDemographicNo(202);
        merged.setMergedTo(200);
        when(merges.findCurrentByDemographicNos(any())).thenReturn(List.of()).thenReturn(List.of(merged));

        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        var access = mock(SecurityInfoManager.PrivilegeSnapshot.class);
        when(sec.readOnlySnapshot(any(), any())).thenReturn(access);
        when(access.hasPrivilege(eq("_demographic"), eq("r"), anyString())).thenReturn(true);
        when(access.hasPrivilege("_demographic", "r", "203")).thenReturn(false);
        when(access.isAllowedAccessToPatientRecord(anyInt())).thenReturn(true);
        when(access.isAllowedAccessToPatientRecord(204)).thenReturn(false);
        CaseManagementManager programs = mock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain(eq("999998"), anyString())).thenReturn(true);
        when(programs.isClientInProgramDomain("999998", "205")).thenReturn(false);

        FhirR4RestService rest = new FhirR4RestService(
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")),
                demoDao, mock(ProviderDao.class), mock(DocumentDao.class), mock(CtlDocumentDao.class),
                mock(ClinicDAO.class), sec, null);
        rest.setDemographicMergedDao(merges);
        rest.setCaseManagementManager(programs);

        SmartAuthorizationService.SmartPrincipal userPrincipal = new SmartAuthorizationService.SmartPrincipal(
                "g-fam", CLIENT_ID, "999998", 42, null, null, null,
                "user/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        Bundle found = rest.searchResources(userPrincipal, "Patient",
                Map.of("family", "FAKE-Common", "_count", "2", "_offset", "199"), BASE_FHIR_URL, "corr-fam");
        assertThat(found.getEntry()).extracting(e -> e.getResource().getIdElement().getIdPart())
                .containsExactly("200", "206");
        assertThat(found.getTotal()).isEqualTo(202);
        assertThat(found.getLink("next").getUrl()).contains("_offset=201");
        verify(merges, times(2)).findCurrentByDemographicNos(any());
        verify(merges).findCurrentByDemographicNos(page1.stream().map(Demographic::getDemographicNo).toList());
        verify(merges).findCurrentByDemographicNos(List.of(202, 203, 204, 205, 206, 207));
        verify(merges, never()).findCurrentByDemographicNo(anyInt());
        verify(sec, times(2)).readOnlySnapshot(any(), any());
        verify(sec).readOnlySnapshot(any(), eq(firstObjects));
        verify(sec).readOnlySnapshot(any(), eq(List.of("_demographic", "_demographic$203", "_eChart$203",
                "_demographic$204", "_eChart$204", "_demographic$205", "_eChart$205",
                "_demographic$206", "_eChart$206", "_demographic$207", "_eChart$207")));
        verify(sec, never()).hasPrivilege(any(), anyString(), anyString(), anyString());
        verify(sec, never()).isAllowedAccessToPatientRecord(any(), anyInt());

        // When global _demographic r is revoked, user/Patient.rs search fails closed with 403.
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(false);
        assertThatThrownBy(() -> rest.searchResources(
                userPrincipal, "Patient", Map.of("family", "FAKE-Common"), BASE_FHIR_URL, "corr-fam-deny"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(403));
    }

    @Test
    void shouldAcquireConfigLockAndRetryLockAcquisitionException_onSmartGrantRevocation() {
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        AtomicInteger attempts = new AtomicInteger(0);
        when(authDao.revokeAll(eq("GLOBAL_TEST"), eq(NOW))).thenAnswer(inv -> {
            if (attempts.incrementAndGet() == 1) {
                throw new LockAcquisitionException("deadlock", new SQLException("Deadlock found", "40001", 1213));
            }
            return 3;
        });

        PlatformTransactionManager txManager = new PlatformTransactionManager() {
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
        SmartGrantRevocationCollaborator collab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), authDao, mock(SmartLaunchContextDao.class), FIXED_CLOCK);
        collab.setPlatformConfigDao(cfgDao);
        collab.setTransactionManager(txManager);
        int revoked = collab.revokeAll("GLOBAL_TEST");
        assertThat(revoked).isEqualTo(3);
        assertThat(attempts.get()).isEqualTo(2);
        verify(cfgDao, times(2)).findSingletonForUpdate();
    }

    @Test
    void shouldNeverNestRequiresNewTransactions_onSmartOAuthFlow() throws Exception {
        // Recording PlatformTransactionManager that fails hard if PROPAGATION_REQUIRES_NEW runs while outer TX depth > 0.
        AtomicInteger activeTxDepth = new AtomicInteger(0);
        AtomicInteger nestedRequiresNewCount = new AtomicInteger(0);
        PlatformTransactionManager txManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                if (definition != null
                        && definition.getPropagationBehavior() == TransactionDefinition.PROPAGATION_REQUIRES_NEW
                        && activeTxDepth.get() > 0) {
                    nestedRequiresNewCount.incrementAndGet();
                }
                activeTxDepth.incrementAndGet();
                return new SimpleTransactionStatus();
            }

            @Override
            public void commit(TransactionStatus status) {
                activeTxDepth.decrementAndGet();
            }

            @Override
            public void rollback(TransactionStatus status) {
                activeTxDepth.decrementAndGet();
            }
        };

        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        cfg.setAccessTokenTtlSeconds(900);
        cfg.setRefreshTokenTtlSeconds(3600);
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(cfg));

        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setEnabled(true);
        client.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        client.setClientSecretHash(SmartSecretHasher.hashClientSecret("FAKE-secret-1234567890"));
        client.setAllowedScopes("patient/Patient.rs offline_access");
        client.setRedirectUrisJson("[\"https://app.example.test/cb\"]");
        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(client));
        when(clientDao.findByClientIdWithLock(eq(CLIENT_ID), any())).thenReturn(Optional.of(client));

        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartAuthorization prior = new SmartAuthorization();
        prior.setId(55L);
        prior.setRedirectUri("https://app.example.test/cb");
        prior.setGrantId("FAKE-grant-1");
        prior.setRefreshFamilyId("FAKE-fam-1");
        prior.setClientId(CLIENT_ID);
        prior.setProviderNo("999998");
        prior.setSecurityNo(42);
        prior.setDemographicNo(1001);
        prior.setGrantedScopes("patient/Patient.rs offline_access");
        prior.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        prior.setStatus(SmartAuthorization.STATUS_ACTIVE);
        prior.setExpiresAt(NOW.plusSeconds(3600));
        when(authDao.findByRefreshTokenHash(anyString())).thenReturn(Optional.of(prior));
        when(authDao.consumeRefreshAtomically(eq(55L), any())).thenReturn(1);
        when(authDao.confirmRotatedNotRevokedAtomically(eq(55L), any())).thenReturn(1);

        SmartReplayProtectionService replay = new SmartReplayProtectionService(authDao, null);
        SmartAuditService audit = mock(SmartAuditService.class);
        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, mock(SmartLaunchContextDao.class), authDao, replay,
                mock(SmartJwtAssertionVerifier.class), mock(SmartIdTokenIssuer.class),
                mock(SmartDirectOneIdVerifier.class), new SmartOriginValidator(),
                mock(SecurityInfoManager.class), audit, FIXED_CLOCK);
        authSvc.setTransactionManager(txManager);

        // Narrowing the access token leaves the original offline grant intact.
        String basic = "Basic " + java.util.Base64.getEncoder().encodeToString(
                (CLIENT_ID + ":FAKE-secret-1234567890").getBytes(StandardCharsets.UTF_8));
        Map<String, Object> tokenResp = authSvc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "refresh_token", null, null, null,
                "FAKE-refresh-raw-token", null, null, null,
                basic, BASE_FHIR_URL, "patient/Patient.rs"), "corr-ref-narrow");
        assertThat(tokenResp).containsKeys("access_token", "refresh_token");
        assertThat(tokenResp.get("refresh_token")).isNotEqualTo("FAKE-refresh-raw-token");
        assertThat(tokenResp.get("scope")).isEqualTo("patient/Patient.rs");
        assertThat(nestedRequiresNewCount.get()).isZero();
        assertThat(activeTxDepth.get()).isZero();

        // M-9: Persisted invalid fhir_base_url fails closed with 503 at runtime!
        cfg.setFhirBaseUrl("http://insecure.example.test/fhir/r4");
        assertThatThrownBy(() -> authSvc.exchangeToken(new SmartAuthorizationService.TokenRequest(
                "refresh_token", null, null, null,
                "FAKE-refresh-raw-token", null, null, null,
                basic, BASE_FHIR_URL, null), "corr-bad-url"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));
    }

    @Test
    void shouldEnforceAdminActionModesKillSwitchAndLaunchClientIdValidation_onAdminAndLaunchActions() throws Exception {
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey aes = kg.generateKey();
        SmartKeyEnvelopeService envelope = new SmartKeyEnvelopeService(aes);
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        SmartPlatformConfig existingCfg = new SmartPlatformConfig();
        existingCfg.setSmartEnabled(true);
        existingCfg.setFhirBaseUrl("http://corrupted.local/fhir/r4");
        when(cfgDao.findSingletonForUpdate()).thenReturn(Optional.of(existingCfg));
        when(cfgDao.findSingleton()).thenReturn(Optional.of(existingCfg));

        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartClient disabledClient = new SmartClient();
        disabledClient.setId(1L);
        disabledClient.setClientId(CLIENT_ID);
        disabledClient.setDisplayName("FAKE Old Name");
        disabledClient.setEnabled(false);
        disabledClient.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        disabledClient.setClientSecretHash(SmartSecretHasher.hashClientSecret("FAKE-secret-1234567890"));
        disabledClient.setRedirectUrisJson("[\"https://app.example.test/cb\"]");
        disabledClient.setAllowedScopes("patient/Patient.rs");
        when(clientDao.findByClientIdCaseInsensitive(CLIENT_ID, LockModeType.PESSIMISTIC_WRITE))
                .thenReturn(Optional.of(disabledClient));

        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);

        SmartAdminService adminSvc = new SmartAdminService(
                cfgDao, clientDao, keyDao, envelope, new SmartOriginValidator(),
                sec, mock(SmartAuditService.class), FIXED_CLOCK);

        // M-9: Disabling SMART succeeds even when pre-filled URL is invalid (clears URL to null).
        adminSvc.savePlatformConfig(admin, false, "http://corrupted.local/fhir/r4");
        assertThat(existingCfg.isSmartEnabled()).isFalse();
        assertThat(existingCfg.getFhirBaseUrl()).isNull();

        // M-4: Editing metadata of a disabled client via SaveSmartClientController preserves enabled=false!
        MockHttpServletRequest saveReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/saveClient");
        saveReq.setContextPath("/carlos");
        saveReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse saveResp = new MockHttpServletResponse();
        SaveSmartClientController saveAction = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm form = new SaveSmartClientForm();
        form.setActionMode("save");
        form.setClientId(CLIENT_ID);
        form.setDisplayName("FAKE Updated Name");
        form.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        form.setClientSecret("FAKE-secret-1234567890");
        form.setRedirectUris("https://app.example.test/cb");
        form.setAllowedScopes("patient/Patient.rs");
        saveAction.execute(saveReq, saveResp, form);
        assertThat(saveResp.getStatus()).isEqualTo(303);
        assertThat(disabledClient.getDisplayName()).isEqualTo("FAKE Updated Name");
        assertThat(disabledClient.isEnabled()).isFalse();

        // Unknown actionMode -> 400.
        MockHttpServletResponse badModeResp = new MockHttpServletResponse();
        SaveSmartClientController badMode = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm badModeForm = new SaveSmartClientForm();
        badModeForm.setActionMode("bogus");
        badMode.execute(saveReq, badModeResp, badModeForm);
        assertThat(badModeResp.getStatus()).isEqualTo(400);

        // Toggle without enabled -> 400.
        MockHttpServletResponse noEnabledResp = new MockHttpServletResponse();
        SaveSmartClientController noEnabled = new SaveSmartClientController(sec, providerOf(adminSvc));
        SaveSmartClientForm noEnabledForm = new SaveSmartClientForm();
        noEnabledForm.setActionMode("toggle");
        noEnabledForm.setClientId(CLIENT_ID);
        noEnabled.execute(saveReq, noEnabledResp, noEnabledForm);
        assertThat(noEnabledResp.getStatus()).isEqualTo(400);

        // M-5: RotateSmartSigningKeyController rejects missing actionMode or blank deactivateKid with 400 without rotating!
        MockHttpServletRequest rotReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/rotateKey");
        rotReq.setContextPath("/carlos");
        rotReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse rotResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController missingMode = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        missingMode.execute(rotReq, rotResp, new RotateSmartSigningKeyForm());
        assertThat(rotResp.getStatus()).isEqualTo(400);

        MockHttpServletResponse blankKidResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController blankKid = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm blankKidForm = new RotateSmartSigningKeyForm();
        blankKidForm.setActionMode("deactivate");
        blankKidForm.setDeactivateKid("   ");
        blankKid.execute(rotReq, blankKidResp, blankKidForm);
        assertThat(blankKidResp.getStatus()).isEqualTo(400);
        verify(keyDao, never()).persist(any());

        // M-12b: SaveSmartConfigController POST enable/disable/400/405/403 paths.
        MockHttpServletRequest cfgReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/saveConfig");
        cfgReq.setContextPath("/carlos");
        cfgReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse cfgResp = new MockHttpServletResponse();
        SaveSmartConfigController cfgAction = new SaveSmartConfigController(sec, providerOf(adminSvc));
        SaveSmartConfigForm cfgActionForm = new SaveSmartConfigForm();
        cfgActionForm.setSmartEnabled(true);
        cfgActionForm.setFhirBaseUrl(BASE_FHIR_URL);
        cfgAction.execute(cfgReq, cfgResp, cfgActionForm);
        assertThat(cfgResp.getStatus()).isEqualTo(303);
        assertThat(cfgResp.getHeader("Location")).endsWith("/admin/smart/viewClients?configured=1");

        MockHttpServletResponse badCfgResp = new MockHttpServletResponse();
        SaveSmartConfigController badCfg = new SaveSmartConfigController(sec, providerOf(adminSvc));
        SaveSmartConfigForm badCfgForm = new SaveSmartConfigForm();
        badCfgForm.setSmartEnabled(true);
        badCfgForm.setFhirBaseUrl("http://bad.example.test/fhir/r4");
        badCfg.execute(cfgReq, badCfgResp, badCfgForm);
        assertThat(badCfgResp.getStatus()).isEqualTo(400);

        MockHttpServletRequest getReq = new MockHttpServletRequest("GET", "/carlos/admin/smart/saveConfig");
        getReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse getResp = new MockHttpServletResponse();
        new SaveSmartConfigController(sec, providerOf(adminSvc)).execute(getReq, getResp, new SaveSmartConfigForm());
        assertThat(getResp.getStatus()).isEqualTo(405);

        // M-6: Blank clientId rejected with 400 in CreateSmartLaunchController & SmartEhrLaunchService, and valid clientId audited!
        SmartPlatformConfig okCfg = new SmartPlatformConfig();
        okCfg.setSmartEnabled(true);
        okCfg.setFhirBaseUrl(BASE_FHIR_URL);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(okCfg));
        SmartAuditService launchAudit = mock(SmartAuditService.class);
        when(sec.hasPrivilege(admin, "_demographic", "r", null)).thenReturn(true);
        when(sec.hasPrivilege(admin, "_demographic", "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(admin, 1001)).thenReturn(true);
        SmartClient enabledClient = new SmartClient();
        enabledClient.setClientId(CLIENT_ID);
        enabledClient.setEnabled(true);
        when(clientDao.findByClientIdWithLock(CLIENT_ID, LockModeType.PESSIMISTIC_READ))
                .thenReturn(Optional.of(enabledClient));

        SmartEhrLaunchService launchSvc = new SmartEhrLaunchService(
                cfgDao, mock(SmartLaunchContextDao.class), sec, launchAudit, FIXED_CLOCK);
        launchSvc.setClientDao(clientDao);
        supplyLaunchChart(launchSvc, admin);
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(okCfg));

        assertThatThrownBy(() -> launchSvc.createEhrLaunch(admin, 1001, null, null, null, "corr-blank", "   "))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        launchSvc.createEhrLaunch(admin, 1001, null, null, null, "corr-bound", CLIENT_ID);
        verify(launchAudit).recordSuccess(eq("999998"), eq(1001), eq("SMART_LAUNCH_CREATE"),
                eq("CLINICIAN"), eq(CLIENT_ID), eq("corr-bound"), isNull());

        // Serialize the actual launch binding stored by the container.
        var sessionAttributes = java.util.Collections.list(admin.getSession().getAttributeNames());
        assertThat(sessionAttributes).hasSize(1);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ObjectOutputStream oos = new ObjectOutputStream(baos)) {
            oos.writeObject(admin.getSession().getAttribute(sessionAttributes.getFirst()));
        }
        assertThat(baos.size()).isGreaterThan(0);

        MockHttpServletRequest launchReq = new MockHttpServletRequest("POST", "/carlos/smart/createLaunch");
        launchReq.setSecure(true);
        var session = launchReq.getSession(true);
        session.setAttribute(
                io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin",
                Integer.valueOf(42));
        admin.setSession(session);
        session.setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse launchResp = new MockHttpServletResponse();
        CreateSmartLaunchController launchAction = new CreateSmartLaunchController(sec, providerOf(launchSvc));
        CreateSmartLaunchForm launchActionForm = new CreateSmartLaunchForm();
        launchActionForm.setDemographicNo(1001);
        launchActionForm.setClientId("   ");
        launchAction.execute(launchReq, launchResp, launchActionForm, PageRequests.noProblems(), PageRequests.messages());
        assertThat(launchResp.getStatus()).isEqualTo(400);
    }

    @Test
    void shouldRejectNonVerifyKeyOpsAndValidateAuditTimestampAndFilterSearchCaps_onSecurityBoundaries() throws Exception {
        // M-7: SmartJwtAssertionVerifier rejects JWK whose key_ops excludes VERIFY.
        ECKey baseKey = new ECKeyGenerator(Curve.P_384).keyID("FAKE-enc-kid").generate();
        ECKey encryptOnlyPub = new ECKey.Builder(baseKey.toPublicJWK())
                .keyOperations(new LinkedHashSet<>(List.of(KeyOperation.ENCRYPT)))
                .build();
        SmartJtiReplayDao jtiDao = mock(SmartJtiReplayDao.class);
        when(jtiDao.recordIfFresh(anyString(), anyString(), any(), any())).thenReturn(true);
        SmartJwtAssertionVerifier verifier = new SmartJwtAssertionVerifier(
                jtiDao, uri -> new JWKSet(encryptOnlyPub).toString(), FIXED_CLOCK);
        SmartClient client = new SmartClient();
        client.setClientId(CLIENT_ID);
        client.setAuthMethod(SmartClient.AUTH_PRIVATE_KEY_JWT);
        client.setJwksUri("https://app.example.org/jwks.json");
        String tokenEndpoint = BASE_FHIR_URL + "/smart/token";
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(CLIENT_ID).subject(CLIENT_ID).audience(tokenEndpoint)
                .jwtID("FAKE-jti-keyops").expirationTime(Date.from(NOW.plusSeconds(120)))
                .issueTime(Date.from(NOW)).build();
        SignedJWT signed = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID("FAKE-enc-kid").build(), claims);
        signed.sign(new ECDSASigner(baseKey));
        assertThatThrownBy(() -> verifier.verify(
                client, SmartJwtAssertionVerifier.CLIENT_ASSERTION_TYPE_JWT_BEARER, signed.serialize(), tokenEndpoint))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(401));

        // M-10: SmartAuditService sets lastUpdateDate == createdAt on both record() and recordInTransaction().
        SmartAuditLogDao auditDao = mock(SmartAuditLogDao.class);
        SmartAuditService auditService = new SmartAuditService(auditDao, FIXED_CLOCK);
        auditService.recordInTransaction("999998", 1001, "TEST_OP", "SMART_SERVER", CLIENT_ID, "SUCCESS", "corr-ts", null);
        ArgumentCaptor<SmartAuditLog> logCaptor = ArgumentCaptor.forClass(SmartAuditLog.class);
        verify(auditDao).persist(logCaptor.capture());
        assertThat(logCaptor.getValue().getCreatedAt()).isEqualTo(NOW);
        assertThat(logCaptor.getValue().getLastUpdateDate()).isEqualTo(NOW);

        // M-12b + Lows: FhirSmartProtocolFilter bounds POST /fhir/r4/*/_search body size (413) & missing Content-Length (400).
        SmartAuthorizationService mockAuth = mock(SmartAuthorizationService.class);
        when(mockAuth.loadEnabledSmartConfig()).thenReturn(Optional.of(enabledConfig()));
        when(mockAuth.authenticateBearerToken(anyString(), anyString())).thenReturn(
                new SmartAuthorizationService.SmartPrincipal(
                        "g-f", CLIENT_ID, "999998", 42, 1001, null, null,
                        "patient/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA));
        FhirR4ResourcePolicy bcPolicy = new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC"));
        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                mockAuth, mock(SmartAdminService.class),
                List.of(mock(FhirR4RestEndpointDispatcher.class)), bcPolicy, FIXED_CLOCK);

        MockHttpServletRequest hugeSearch = new MockHttpServletRequest("POST", "/carlos/fhir/r4/Patient/_search");
        hugeSearch.setSecure(true);
        hugeSearch.setContextPath("/carlos");
        hugeSearch.setServletPath("/fhir/r4/Patient/_search");
        hugeSearch.addHeader("Authorization", "Bearer FAKE-token");
        hugeSearch.setContentType("application/x-www-form-urlencoded");
        hugeSearch.setContent(new byte[20_000]);
        MockHttpServletResponse hugeResp = new MockHttpServletResponse();
        filter.doFilter(hugeSearch, hugeResp, mock(FilterChain.class));
        assertThat(hugeResp.getStatus()).isEqualTo(413);

        // FhirR4RestEndpointDispatcher rejects >32 params, >512-char value, and missing RESOLVED_FHIR_BASE_URL_ATTR (503).
        FhirR4RestService mockRest = mock(FhirR4RestService.class);
        when(mockRest.supports("Patient")).thenReturn(true);
        FhirR4RestEndpointDispatcher dispatcher = new FhirR4RestEndpointDispatcher(mockRest);
        SmartAuthorizationService.SmartPrincipal p = new SmartAuthorizationService.SmartPrincipal(
                "g-d", CLIENT_ID, "999998", 42, 1001, null, null,
                "patient/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);

        MockHttpServletRequest noBaseReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient");
        assertThatThrownBy(() -> dispatcher.handle(noBaseReq, new MockHttpServletResponse(), p, "/Patient", "c-nobase"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        MockHttpServletRequest tooManyReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient");
        tooManyReq.setAttribute(FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR, BASE_FHIR_URL);
        for (int i = 0; i < 33; i++) {
            tooManyReq.addParameter("p" + i, "v");
        }
        assertThatThrownBy(() -> dispatcher.handle(tooManyReq, new MockHttpServletResponse(), p, "/Patient", "c-33"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        MockHttpServletRequest longValReq = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient");
        longValReq.setAttribute(FhirSmartProtocolFilter.RESOLVED_FHIR_BASE_URL_ATTR, BASE_FHIR_URL);
        longValReq.addParameter("family", "A".repeat(513));
        assertThatThrownBy(() -> dispatcher.handle(longValReq, new MockHttpServletResponse(), p, "/Patient", "c-513"))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(400));

        // ClinicalResourceMapper tolerates malformed legacy DOB and blank contenttype.
        Demographic malformedDob = buildDemo(1009, "FAKE-Legacy", "9990001009", "BC", "AC");
        malformedDob.setYearOfBirth("1990");
        malformedDob.setMonthOfBirth("99");
        malformedDob.setDateOfBirth("45");
        Patient mapped = ClinicalResourceMapper.toFhirPatient(malformedDob);
        assertThat(mapped.hasBirthDate()).isFalse();

        Document blankCtDoc = new Document();
        blankCtDoc.setDocumentNo(88);
        blankCtDoc.setContenttype("   ");
        blankCtDoc.setDocdesc("FAKE scan");
        DocumentReference mappedDoc = ClinicalResourceMapper.toFhirDocumentReference(blankCtDoc, 1009);
        assertThat(mappedDoc.getContentFirstRep().getAttachment().getContentType()).isEqualTo("application/pdf");
    }

    @Test
    void shouldVerifyOntarioObjectProviderPathsAndCommaObjectRevocation_onOneIdAndPrivilegeServices() {
        // M-12b: SmartDirectOneIdVerifier Ontario ObjectProvider paths (allowed, denied, null check, unavailable).
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        OneIdGrantEnforcementService mockEnforcement = mock(OneIdGrantEnforcementService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<OneIdGrantEnforcementService> provider = mock(ObjectProvider.class);
        SmartDirectOneIdVerifier verifier = new SmartDirectOneIdVerifier(onAvail);
        verifier.setEnforcementServiceProvider(provider);

        when(provider.getIfAvailable()).thenReturn(null);
        assertThat(verifier.verify(77L).valid()).isFalse();
        assertThat(verifier.verify(77L).refusalReason()).isEqualTo("ONEID_ENFORCEMENT_UNAVAILABLE");

        when(provider.getIfAvailable()).thenReturn(mockEnforcement);
        when(mockEnforcement.validateDirectGrantById(77L)).thenReturn(null);
        assertThat(verifier.verify(77L).refusalReason()).isEqualTo("ONEID_GRANT_INVALID");

        when(mockEnforcement.validateDirectGrantById(77L))
                .thenReturn(OneIdGrantEnforcementService.DirectGrantCheckResult.denied("REVOKED"));
        assertThat(verifier.verify(77L).valid()).isFalse();
        assertThat(verifier.verify(77L).refusalReason()).isEqualTo("REVOKED");

        Instant cap = NOW.plusSeconds(1200);
        when(mockEnforcement.validateDirectGrantById(77L))
                .thenReturn(OneIdGrantEnforcementService.DirectGrantCheckResult.allowed(cap));
        var ok = verifier.verify(77L);
        assertThat(ok.valid()).isTrue();
        assertThat(ok.lifetimeCap()).isEqualTo(cap);

        // Low: ProviderPrivilegeService rejects comma-containing EVERYONE (_all) objectName and revokes all grants!
        SecObjPrivilegeDao sopDao = mock(SecObjPrivilegeDao.class);
        SecRoleDao roleDao = mock(SecRoleDao.class);
        SecUserRoleDao userRoleDao = mock(SecUserRoleDao.class);
        UserAdminTargetValidator validator = mock(UserAdminTargetValidator.class);
        SmartGrantRevocationCollaborator revocation = mock(SmartGrantRevocationCollaborator.class);
        LoggedInInfo superAdmin = fakeClinician(1, "999990");
        when(validator.isFullAdmin(superAdmin)).thenReturn(true);
        when(validator.isSuperAdmin(superAdmin)).thenReturn(true);

        String everyoneRole = io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.EVERYONE;
        SecObjPrivilege existing = new SecObjPrivilege();
        existing.setId(new SecObjPrivilegePrimaryKey(everyoneRole, "_demographic,_edoc$1001"));
        existing.setPrivilege("x");
        existing.setPriority(0);
        when(sopDao.find(new SecObjPrivilegePrimaryKey(everyoneRole, "_demographic,_edoc$1001"))).thenReturn(existing);

        ProviderPrivilegeService privSvc = new ProviderPrivilegeService(
                sopDao, roleDao, mock(RecycleBinDao.class), validator, userRoleDao, revocation);
        privSvc.updatePrivilege(superAdmin, everyoneRole, "_demographic,_edoc$1001", "r", "0", "127.0.0.1", Locale.CANADA);
        verify(revocation).revokeAll("GLOBAL_PRIVILEGE_CHANGED");
        verify(revocation, never()).revokeByDemographicNo(eq(1001), anyString());

        // Non-super-admin ceiling check with 'o' privilege and invalid '$' prefix object name.
        LoggedInInfo delegatedAdmin = fakeClinician(2, "999991");
        when(validator.isFullAdmin(delegatedAdmin)).thenReturn(true);
        when(validator.isSuperAdmin(delegatedAdmin)).thenReturn(false);
        when(validator.hasPrivilegeCeilingFor(delegatedAdmin, "bad/prefix$1001", "r")).thenReturn(true);
        when(validator.hasPrivilegeCeilingFor(delegatedAdmin, "bad/prefix$1001", "x")).thenReturn(true);
        when(validator.mayAssignRole(delegatedAdmin, "doctor")).thenReturn(true);
        when(roleDao.findByName("doctor")).thenReturn(new io.github.carlos_emr.carlos.commn.model.SecRole());
        SecObjPrivilege oExisting = new SecObjPrivilege();
        oExisting.setId(new SecObjPrivilegePrimaryKey("doctor", "bad/prefix$1001"));
        oExisting.setPrivilege("o");
        oExisting.setPriority(0);
        when(sopDao.find(new SecObjPrivilegePrimaryKey("doctor", "bad/prefix$1001"))).thenReturn(oExisting);
        io.github.carlos_emr.carlos.PMmodule.model.SecUserRole holder =
                new io.github.carlos_emr.carlos.PMmodule.model.SecUserRole();
        holder.setProviderNo("999998");
        holder.setActive(true);
        when(userRoleDao.getSecUserRolesByRoleName("doctor")).thenReturn(List.of(holder));
        privSvc.updatePrivilege(delegatedAdmin, "doctor", "bad/prefix$1001", "r", "0", "127.0.0.1", Locale.CANADA);
        verify(revocation).revokeByProviderNos(List.of("999998", "doctor"), "PROVIDER_OR_ROLE_CHANGED");

        oExisting.setPrivilege("o");
        when(validator.hasPrivilegeCeilingFor(delegatedAdmin, "bad/prefix$1001", "x")).thenReturn(false);
        assertThatThrownBy(() -> privSvc.updatePrivilege(
                delegatedAdmin, "doctor", "bad/prefix$1001", "r", "0", "127.0.0.1", Locale.CANADA))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldCoverResourcePolicyProvidersRetryInterruptLaunchAdminAndFilterPaths_onRemediationGuards() throws Exception {
        // FhirR4ResourcePolicy ObjectProvider resolution & null type safety.
        SmartFeatureAvailability onAvail = new SmartFeatureAvailability(() -> "ON");
        FhirR4ResourcePolicy lazyPolicy = new FhirR4ResourcePolicy(onAvail);
        assertThat(lazyPolicy.activeReferralConfig()).isEmpty();
        assertThat(lazyPolicy.supports(null)).isFalse();
        assertThat(lazyPolicy.supports("ServiceRequest")).isFalse();

        @SuppressWarnings("unchecked")
        ObjectProvider<EReferralConfigDao> cfgDaoProvider = mock(ObjectProvider.class);
        lazyPolicy.setConfigDaoProvider(cfgDaoProvider);
        when(cfgDaoProvider.getIfAvailable()).thenReturn(null);
        assertThat(lazyPolicy.activeReferralConfig()).isEmpty();

        EReferralConfigDao refCfgDao = mock(EReferralConfigDao.class);
        EReferralConfig enabledRefCfg = new EReferralConfig();
        enabledRefCfg.setEnabled(true);
        when(refCfgDao.findSingleton()).thenReturn(Optional.of(enabledRefCfg));
        when(cfgDaoProvider.getIfAvailable()).thenReturn(refCfgDao);
        assertThat(lazyPolicy.activeReferralConfig()).isPresent();
        assertThat(lazyPolicy.supports("ServiceRequest")).isTrue();
        assertThat(lazyPolicy.supports("UnknownResource")).isFalse();

        // SmartGrantRevocationCollaborator interrupted retry preserves thread interrupt flag cleanly.
        SmartAuthorizationDao authDao = mock(SmartAuthorizationDao.class);
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        AtomicInteger revAttempts = new AtomicInteger(0);
        when(authDao.revokeAll(eq("INT_TEST"), eq(NOW))).thenAnswer(inv -> {
            if (revAttempts.incrementAndGet() == 1) {
                Thread.currentThread().interrupt();
                throw new LockAcquisitionException("deadlock", new SQLException("Deadlock", "40001", 1213));
            }
            return 1;
        });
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
        SmartGrantRevocationCollaborator collab = new SmartGrantRevocationCollaborator(
                new SmartFeatureAvailability(() -> "BC"), authDao, mock(SmartLaunchContextDao.class), FIXED_CLOCK);
        collab.setPlatformConfigDao(cfgDao);
        collab.setTransactionManager(txMgr);
        try {
            assertThat(collab.revokeAll("INT_TEST")).isEqualTo(1);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }

        // SmartEhrLaunchService: invalid non-HTTPS configured URL -> 503; trailing slash trimmed cleanly.
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        LoggedInInfo admin = fakeClinician(42, "999998");
        when(sec.hasPrivilege(admin, SmartPrivileges.DEMOGRAPHIC, "r", null)).thenReturn(true);
        when(sec.hasPrivilege(admin, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(admin, 1001)).thenReturn(true);
        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(true);

        SmartPlatformConfig badUrlCfg = new SmartPlatformConfig();
        badUrlCfg.setSmartEnabled(true);
        badUrlCfg.setFhirBaseUrl("http://insecure.example.test/carlos/fhir/r4");
        when(cfgDao.findSingleton()).thenReturn(Optional.of(badUrlCfg));
        SmartEhrLaunchService launchSvc = new SmartEhrLaunchService(
                cfgDao, mock(SmartLaunchContextDao.class), sec, mock(SmartAuditService.class), FIXED_CLOCK);
        supplyLaunchChart(launchSvc, admin);
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(badUrlCfg));
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(admin, 1001, null, null, null, "c-bad", null))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        badUrlCfg.setFhirBaseUrl(BASE_FHIR_URL + "?q=1");
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(admin, 1001, null, null, null, "c-query", null))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        badUrlCfg.setFhirBaseUrl("https://clinic.example.test/carlos/wrong-path");
        assertThatThrownBy(() -> launchSvc.createEhrLaunch(admin, 1001, null, null, null, "c-path", null))
                .isInstanceOf(SmartProtocolException.class)
                .satisfies(ex -> assertThat(((SmartProtocolException) ex).getHttpStatus()).isEqualTo(503));

        badUrlCfg.setFhirBaseUrl(BASE_FHIR_URL + "/");
        var issued = launchSvc.createEhrLaunch(admin, 1001, null, null, null, "c-slash", null);
        assertThat(issued.fhirBaseUrl()).isEqualTo(BASE_FHIR_URL);

        // SmartAdminService revokeGrants transactional retry (deadlock + interrupt + exhaustion + non-conflict rethrow) & savePlatformConfig URL checks.
        KeyGenerator kg = KeyGenerator.getInstance("AES");
        kg.init(256);
        SecretKey kek = kg.generateKey();
        SmartKeyEnvelopeService envelope = new SmartKeyEnvelopeService(kek);
        SmartClientDao clientDao = mock(SmartClientDao.class);
        SmartSigningKeyDao keyDao = mock(SmartSigningKeyDao.class);
        SmartAdminService adminSvc = new SmartAdminService(
                cfgDao, clientDao, keyDao, envelope, new SmartOriginValidator(),
                sec, mock(SmartAuditService.class), FIXED_CLOCK);
        SmartGrantRevocationCollaborator mockRevoker = mock(SmartGrantRevocationCollaborator.class);
        AtomicInteger adminRevAttempts = new AtomicInteger(0);
        when(mockRevoker.revokeByProviderNo("999998", "ADMIN_SMART_REVOKE")).thenAnswer(inv -> {
            if (adminRevAttempts.incrementAndGet() == 1) {
                Thread.currentThread().interrupt();
                throw new LockAcquisitionException("deadlock", new SQLException("Deadlock", "40001", 1213));
            }
            return 2;
        });
        adminSvc.setRevocationCollaborator(mockRevoker);
        adminSvc.setTransactionManager(txMgr);
        try {
            adminSvc.revokeGrants(admin, null, "999998", false);
            assertThat(adminRevAttempts.get()).isEqualTo(2);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }

        when(mockRevoker.revokeByClientId("FAKE-exhaust", "ADMIN_SMART_CLIENT_REVOKE"))
                .thenThrow(new LockAcquisitionException("deadlock", new SQLException("Deadlock", "40001", 1213)));
        assertThatThrownBy(() -> adminSvc.revokeGrants(admin, "FAKE-exhaust", null, false))
                .isInstanceOf(LockAcquisitionException.class);

        when(mockRevoker.revokeAll("ADMIN_SMART_REVOKE_ALL")).thenThrow(new IllegalStateException("non-conflict"));
        assertThatThrownBy(() -> adminSvc.revokeGrants(admin, null, null, true))
                .isInstanceOf(IllegalStateException.class);

        when(cfgDao.findSingletonForUpdate()).thenReturn(Optional.of(badUrlCfg));
        when(cfgDao.saveOrUpdate(any())).thenAnswer(inv -> inv.getArgument(0));
        adminSvc.savePlatformConfig(admin, false, BASE_FHIR_URL + "?bad=1");
        assertThat(badUrlCfg.getFhirBaseUrl()).isNull();
        adminSvc.savePlatformConfig(admin, false, "https://clinic.example.test/carlos/wrong-path");
        assertThat(badUrlCfg.getFhirBaseUrl()).isNull();
        adminSvc.savePlatformConfig(admin, false, "https://" + "a".repeat(520) + "/fhir/r4");
        assertThat(badUrlCfg.getFhirBaseUrl()).isNull();

        // CreateSmartLaunchController: missing patient privilege (SecurityException), blank issuer (503), protocol error (404).
        MockHttpServletRequest launchReq = new MockHttpServletRequest("POST", "/carlos/smart/createLaunch");
        launchReq.setSecure(true);
        var sess = launchReq.getSession(true);
        sess.setAttribute(
                io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin",
                Integer.valueOf(42));
        admin.setSession(sess);
        sess.setAttribute(admin.LOGGED_IN_INFO_KEY, admin);

        SmartEhrLaunchService mockLaunchSvc = mock(SmartEhrLaunchService.class);
        when(mockLaunchSvc.createEhrLaunch(any(), eq(1001), isNull(), isNull(), isNull(), isNull(), isNull()))
                .thenReturn(new SmartEhrLaunchService.IssuedLaunch("FAKE-tok", NOW.plusSeconds(180), "  "))
                .thenThrow(new SmartProtocolException(404, "not_found", "Disabled"));
        when(sec.hasPrivilege(admin, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(false);
        CreateSmartLaunchController deniedAct = new CreateSmartLaunchController(sec, providerOf(mockLaunchSvc));
        CreateSmartLaunchForm form = new CreateSmartLaunchForm();
        form.setDemographicNo(1001);
        assertThatThrownBy(() -> deniedAct.execute(launchReq, new MockHttpServletResponse(), form, PageRequests.noProblems(), PageRequests.messages())).isInstanceOf(SecurityException.class);

        when(sec.hasPrivilege(admin, SmartPrivileges.DEMOGRAPHIC, "r", "1001")).thenReturn(true);
        MockHttpServletResponse r503 = new MockHttpServletResponse();
        CreateSmartLaunchController blankAct = new CreateSmartLaunchController(sec, providerOf(mockLaunchSvc));
        CreateSmartLaunchForm blankActForm = new CreateSmartLaunchForm();
        blankActForm.setDemographicNo(1001);
        blankAct.execute(launchReq, r503, blankActForm, PageRequests.noProblems(), PageRequests.messages());
        assertThat(r503.getStatus()).isEqualTo(503);

        MockHttpServletResponse r404 = new MockHttpServletResponse();
        CreateSmartLaunchController errAct = new CreateSmartLaunchController(sec, providerOf(mockLaunchSvc));
        CreateSmartLaunchForm errActForm = new CreateSmartLaunchForm();
        errActForm.setDemographicNo(1001);
        errAct.execute(launchReq, r404, errActForm, PageRequests.noProblems(), PageRequests.messages());
        assertThat(r404.getStatus()).isEqualTo(404);

        // RotateSmartSigningKeyController: rotate+deactivateKid->400, valid rotate->303, IllegalArgumentException->400, missing privilege->SecurityException.
        MockHttpServletRequest rotReq = new MockHttpServletRequest("POST", "/carlos/admin/smart/rotateKey");
        rotReq.setContextPath("/carlos");
        rotReq.getSession(true).setAttribute(admin.LOGGED_IN_INFO_KEY, admin);
        MockHttpServletResponse clashResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController clash = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm clashForm = new RotateSmartSigningKeyForm();
        clashForm.setActionMode("rotate");
        clashForm.setAlgorithm("ES384");
        clashForm.setDeactivateKid("FAKE-kid-1");
        clash.execute(rotReq, clashResp, clashForm);
        assertThat(clashResp.getStatus()).isEqualTo(400);

        MockHttpServletResponse okRotResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController okRot = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm okRotForm = new RotateSmartSigningKeyForm();
        okRotForm.setActionMode("rotate");
        okRotForm.setAlgorithm("ES384");
        okRot.execute(rotReq, okRotResp, okRotForm);
        assertThat(okRotResp.getStatus()).isEqualTo(303);
        assertThat(okRotResp.getHeader("Location")).endsWith("/admin/smart/viewClients?rotated=1");

        MockHttpServletResponse badAlgResp = new MockHttpServletResponse();
        RotateSmartSigningKeyController badAlg = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        RotateSmartSigningKeyForm badAlgForm = new RotateSmartSigningKeyForm();
        badAlgForm.setActionMode("rotate");
        badAlgForm.setAlgorithm("HS256");
        badAlg.execute(rotReq, badAlgResp, badAlgForm);
        assertThat(badAlgResp.getStatus()).isEqualTo(400);

        when(sec.hasPrivilege(admin, SmartPrivileges.SMART_ADMIN, "w", null)).thenReturn(false);
        RotateSmartSigningKeyController noPriv = new RotateSmartSigningKeyController(sec, providerOf(adminSvc));
        assertThatThrownBy(() -> noPriv.execute(rotReq, badAlgResp, new RotateSmartSigningKeyForm())).isInstanceOf(SecurityException.class);

        // FhirSmartProtocolFilter: POST /fhir/r4/Patient/_search with Transfer-Encoding -> 400; 410/415/500 FHIR error mapping.
        SmartAuthorizationService mockAuth = mock(SmartAuthorizationService.class);
        when(mockAuth.loadEnabledSmartConfig()).thenReturn(Optional.of(enabledConfig()));
        when(mockAuth.authenticateBearerToken(anyString(), anyString())).thenReturn(
                new SmartAuthorizationService.SmartPrincipal(
                        "g-pf", CLIENT_ID, "999998", 42, 1001, null, null,
                        "patient/Patient.rs", null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA));
        FhirR4RestEndpointDispatcher mockDisp = mock(FhirR4RestEndpointDispatcher.class);
        when(mockDisp.handles("/Patient/1001", "GET")).thenReturn(true);
        Mockito.doThrow(new SmartProtocolException(410, "deleted", "Gone"))
                .doThrow(new SmartProtocolException(415, "unsupported", "Media"))
                .doThrow(new SmartProtocolException(500, "server_error", "Err"))
                .when(mockDisp).handle(any(), any(), any(), eq("/Patient/1001"), anyString());
        FhirSmartProtocolFilter filter = new FhirSmartProtocolFilter(
                mockAuth, mock(SmartAdminService.class), List.of(mockDisp),
                new FhirR4ResourcePolicy(new SmartFeatureAvailability(() -> "BC")), FIXED_CLOCK);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        filter.setMaintenanceFilter(maintOff);

        MockHttpServletRequest chunkedSearch = new MockHttpServletRequest("POST", "/carlos/fhir/r4/Patient/_search");
        chunkedSearch.setSecure(true);
        chunkedSearch.setContextPath("/carlos");
        chunkedSearch.setServletPath("/fhir/r4/Patient/_search");
        chunkedSearch.addHeader("Authorization", "Bearer FAKE-token");
        chunkedSearch.addHeader("Transfer-Encoding", "chunked");
        MockHttpServletResponse chunkedResp = new MockHttpServletResponse();
        filter.doFilter(chunkedSearch, chunkedResp, mock(FilterChain.class));
        assertThat(chunkedResp.getStatus()).isEqualTo(400);

        for (int expectedStatus : List.of(410, 415, 500)) {
            MockHttpServletRequest r = new MockHttpServletRequest("GET", "/carlos/fhir/r4/Patient/1001");
            r.setSecure(true);
            r.setContextPath("/carlos");
            r.setServletPath("/fhir/r4/Patient/1001");
            r.addHeader("Authorization", "Bearer FAKE-token");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            filter.doFilter(r, resp, mock(FilterChain.class));
            assertThat(resp.getStatus()).isEqualTo(expectedStatus);
        }
    }

    @Test
    void shouldAuditConsentDenialsAndFlushPendingAudits_onAuthorizeFilterAndAuthService() throws Exception {
        SmartPlatformConfig cfg = enabledConfig();
        SmartPlatformConfigDao cfgDao = mock(SmartPlatformConfigDao.class);
        when(cfgDao.findSingleton()).thenReturn(Optional.of(cfg));
        when(cfgDao.findSingletonForReadLock()).thenReturn(Optional.of(cfg));

        SmartClient enabledClient = new SmartClient();
        enabledClient.setClientId(CLIENT_ID);
        enabledClient.setDisplayName("FAKE App");
        enabledClient.setEnabled(true);
        enabledClient.setAuthMethod(SmartClient.AUTH_CLIENT_SECRET_BASIC);
        enabledClient.setAllowedScopes("launch patient/Patient.rs");
        enabledClient.setRedirectUrisJson("[\"https://app.example.test/cb\",\"http://insecure.invalid/cb\"]");

        SmartClientDao clientDao = mock(SmartClientDao.class);
        when(clientDao.findAllOrdered()).thenReturn(List.of(enabledClient));
        when(clientDao.findEnabledRedirectUrisJson()).thenReturn(List.of(enabledClient.getRedirectUrisJson()));
        when(clientDao.findByClientId(CLIENT_ID)).thenReturn(Optional.of(enabledClient));
        when(clientDao.findByClientIdWithLock(eq(CLIENT_ID), any())).thenReturn(Optional.of(enabledClient));

        SmartLaunchContext launchCtx = new SmartLaunchContext();
        launchCtx.setId(88L);
        launchCtx.setClientId(CLIENT_ID);
        launchCtx.setProviderNo("999998");
        launchCtx.setSecurityNo(42);
        launchCtx.setDemographicNo(1001);
        launchCtx.setAuthMethod(SmartLaunchContext.AUTH_METHOD_NATIVE_MFA);
        launchCtx.setExpiresAt(NOW.plusSeconds(180));
        SmartLaunchContextDao launchDao = mock(SmartLaunchContextDao.class);
        when(launchDao.findByLaunchTokenHash(anyString())).thenReturn(Optional.of(launchCtx));

        SmartAuditService audit = mock(SmartAuditService.class);
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        when(sec.hasPrivilege(any(), eq(SmartPrivileges.DEMOGRAPHIC), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);

        SmartAuthorizationService authSvc = new SmartAuthorizationService(
                cfgDao, clientDao, launchDao, mock(SmartAuthorizationDao.class),
                mock(SmartReplayProtectionService.class), mock(SmartJwtAssertionVerifier.class),
                mock(SmartIdTokenIssuer.class), mock(SmartDirectOneIdVerifier.class),
                new SmartOriginValidator(), sec, audit, FIXED_CLOCK);

        var charts = mock(DemographicDao.class);
        when(charts.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Alpha", "9991112222", "ON", "AC"));
        authSvc.setDemographicDao(charts);
        authSvc.setDemographicMergedDao(mock(DemographicMergedDao.class));

        // resolveRegisteredCorsOrigins returns only valid HTTPS origins.
        assertThat(authSvc.resolveRegisteredCorsOrigins()).containsExactly("https://app.example.test");

        // stageAuthorizeRequest flushes pending audit after transaction completes.
        String pkce = "FAKE_PKCE_CHALLENGE_012345678901234567890123456789";
        var staged1 = authSvc.stageAuthorizeRequest(
                CLIENT_ID, "https://app.example.test/cb", "code", "launch patient/Patient.rs",
                "st1", BASE_FHIR_URL, "FAKE-launch-1", pkce, "S256", BASE_FHIR_URL, "c-stage-1", 42, "999998");
        verify(audit).record(eq("999998"), eq(1001), eq("SMART_AUTHORIZE_STAGE"),
                eq("SMART_SERVER"), eq(CLIENT_ID), eq("SUCCESS"), eq("c-stage-1"), isNull());

        // denyPendingConsentOnGet consumes launch when sameClinician=true and audits the explicit denial reason.
        LoggedInInfo clinician = fakeClinician(42, "999998");
        authSvc.denyPendingConsentOnGet(staged1.handle(), clinician, true, "CHART_ACCESS_DENIED", "c-deny-get");
        verify(launchDao).consumeAtomically(88L, NOW);
        verify(audit).record(eq("999998"), eq(1001), eq("SMART_CONSENT_DECISION"),
                eq("SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c-deny-get"), eq("CHART_ACCESS_DENIED"));
        // Calling again on consumed handle is a no-op.
        authSvc.denyPendingConsentOnGet(staged1.handle(), clinician, true, "CHART_ACCESS_DENIED", "c-deny-noop");

        // decideConsent with explicitDenialReason records DENIED with that reason and flushes audit.
        var staged2 = authSvc.stageAuthorizeRequest(
                CLIENT_ID, "https://app.example.test/cb", "code", "launch patient/Patient.rs",
                "st2", BASE_FHIR_URL, "FAKE-launch-2", pkce, "S256", BASE_FHIR_URL, "c-stage-2", 42, "999998");
        var deniedOutcome = authSvc.decideConsent(staged2.handle(), clinician, false, "ASSURANCE_UNVERIFIED", "c-deny-post");
        assertThat(deniedOutcome.errorCode()).isEqualTo("access_denied");
        verify(audit).record(eq("999998"), eq(1001), eq("SMART_CONSENT_DECISION"),
                eq("SMART_SERVER"), eq(CLIENT_ID), eq("DENIED"), eq("c-deny-post"), eq("ASSURANCE_UNVERIFIED"));

        // FhirSmartAuthorizeFilter: GET denial reasons (SESSION_MISMATCH, ASSURANCE_UNVERIFIED, CHART_ACCESS_DENIED, ONEID_SESSION_INVALID) & POST ASSURANCE_UNVERIFIED.
        SmartAuthorizationService mockAuthSvc = mock(SmartAuthorizationService.class);
        when(mockAuthSvc.loadEnabledSmartConfig()).thenReturn(Optional.of(cfg));
        when(mockAuthSvc.resolveFhirBaseUrl(any(), any())).thenReturn(BASE_FHIR_URL);
        SmartDirectOneIdVerifier mockOneId = mock(SmartDirectOneIdVerifier.class);
        when(mockOneId.verify(77L)).thenReturn(SmartDirectOneIdVerifier.VerificationResult.denied("REVOKED"));

        FhirSmartAuthorizeFilter authFilter = new FhirSmartAuthorizeFilter(mockAuthSvc, mockOneId, sec);
        CdsImportMaintenanceFilter maintOff = mock(CdsImportMaintenanceFilter.class);
        when(maintOff.blocksClinicalAccess(any())).thenReturn(false);
        authFilter.setMaintenanceFilter(maintOff);

        CsrfGuard mockGuard = mock(CsrfGuard.class);
        LogicalSessionExtractor extractor = mock(LogicalSessionExtractor.class);
        LogicalSession logicalSession = mock(LogicalSession.class);
        TokenService tokenService = mock(TokenService.class);
        when(mockGuard.isEnabled()).thenReturn(true);
        when(mockGuard.getTokenName()).thenReturn("CSRF-TOKEN");
        when(mockGuard.getLogicalSessionExtractor()).thenReturn(extractor);
        when(mockGuard.getTokenService()).thenReturn(tokenService);
        when(extractor.extract(any())).thenReturn(logicalSession);
        when(logicalSession.getKey()).thenReturn("FAKE-session-key");
        when(tokenService.getMasterToken("FAKE-session-key")).thenReturn("FAKE-csrf-token");

        try (var csrfStatic = Mockito.mockStatic(CsrfGuard.class)) {
            csrfStatic.when(CsrfGuard::getInstance).thenReturn(mockGuard);
            long nowEpoch = Instant.now().getEpochSecond();

            // 1. GET SESSION_MISMATCH
            String hMismatch = String.format("FAKEhandle%033d", 1);
            var pMismatch = new SmartAuthorizationService.PendingConsent(hMismatch, CLIENT_ID, "FAKE App", "https://app.example.test/cb",
                    "patient/Patient.rs", List.of("patient/Patient.rs"), "s1", null, pkce, 88L, "999999", 99, 1001,
                    null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                    NOW.plusSeconds(300));
            when(mockAuthSvc.getPendingConsent(hMismatch)).thenReturn(Optional.of(pMismatch));
            MockHttpServletRequest r1 = new MockHttpServletRequest("GET", "/carlos/smart/consent");
            r1.setSecure(true);
            r1.setContextPath("/carlos");
            r1.setServletPath("/smart/consent");
            r1.setParameter("request", hMismatch);
            var s1 = r1.getSession(true);
            clinician.setSession(s1);
            s1.setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
            s1.setAttribute(SessionConstants.LOGGED_IN_SECURITY, clinician.getLoggedInSecurity());
            SmartBrowser.stage(r1, hMismatch, nowEpoch);
            authFilter.doFilter(r1, new MockHttpServletResponse(), mock(FilterChain.class));
            verify(mockAuthSvc).denyPendingConsentOnGet(eq(hMismatch), eq(clinician), eq(false), eq("SESSION_MISMATCH"), anyString());

            // 2. GET ASSURANCE_UNVERIFIED (same clinician, no MFA attribute)
            String hNoMfa = String.format("FAKEhandle%033d", 2);
            var pNoMfa = new SmartAuthorizationService.PendingConsent(hNoMfa, CLIENT_ID, "FAKE App", "https://app.example.test/cb",
                    "patient/Patient.rs", List.of("patient/Patient.rs"), "s2", null, pkce, 88L, "999998", 42, 1001,
                    null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                    NOW.plusSeconds(300));
            when(mockAuthSvc.getPendingConsent(hNoMfa)).thenReturn(Optional.of(pNoMfa));
            MockHttpServletRequest r2 = new MockHttpServletRequest("GET", "/carlos/smart/consent");
            r2.setSecure(true);
            r2.setContextPath("/carlos");
            r2.setServletPath("/smart/consent");
            r2.setParameter("request", hNoMfa);
            var s2 = r2.getSession(true);
            clinician.setSession(s2);
            s2.setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
            s2.setAttribute(SessionConstants.LOGGED_IN_SECURITY, clinician.getLoggedInSecurity());
            SmartBrowser.stage(r2, hNoMfa, nowEpoch);
            authFilter.doFilter(r2, new MockHttpServletResponse(), mock(FilterChain.class));
            verify(mockAuthSvc).denyPendingConsentOnGet(eq(hNoMfa), eq(clinician), eq(true), eq("NATIVE_MFA_REQUIRED"), anyString());

            // 3. GET CHART_ACCESS_DENIED (same clinician + MFA verified, chart denied)
            String hNoChart = String.format("FAKEhandle%033d", 3);
            var pNoChart = new SmartAuthorizationService.PendingConsent(hNoChart, CLIENT_ID, "FAKE App", "https://app.example.test/cb",
                    "patient/Patient.rs", List.of("patient/Patient.rs"), "s3", null, pkce, 88L, "999998", 42, 2002,
                    null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                    NOW.plusSeconds(300));
            when(mockAuthSvc.getPendingConsent(hNoChart)).thenReturn(Optional.of(pNoChart));
            MockHttpServletRequest r3 = new MockHttpServletRequest("GET", "/carlos/smart/consent");
            r3.setSecure(true);
            r3.setContextPath("/carlos");
            r3.setServletPath("/smart/consent");
            r3.setParameter("request", hNoChart);
            var s3 = r3.getSession(true);
            s3.setAttribute(io.github.carlos_emr.carlos.mobile.MobileBrowser.class.getName() + ".verifiedLogin", Integer.valueOf(42));
            clinician.setSession(s3);
            s3.setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
            s3.setAttribute(SessionConstants.LOGGED_IN_SECURITY, clinician.getLoggedInSecurity());
            SmartBrowser.stage(r3, hNoChart, nowEpoch);
            authFilter.doFilter(r3, new MockHttpServletResponse(), mock(FilterChain.class));
            verify(mockAuthSvc).denyPendingConsentOnGet(eq(hNoChart), eq(clinician), eq(true), eq("CHART_ACCESS_DENIED"), anyString());

            // 4. GET ONEID_SESSION_INVALID (Direct ONE ID grant revoked)
            String hOneId = String.format("FAKEhandle%033d", 4);
            var pOneId = new SmartAuthorizationService.PendingConsent(hOneId, CLIENT_ID, "FAKE App", "https://app.example.test/cb",
                    "patient/Patient.rs", List.of("patient/Patient.rs"), "s4", null, pkce, 88L, "999998", 42, 1001,
                    null, null, 77L, SmartLaunchContext.AUTH_METHOD_ONEID_DIRECT, BASE_FHIR_URL, NOW,
                    NOW.plusSeconds(300));
            when(mockAuthSvc.getPendingConsent(hOneId)).thenReturn(Optional.of(pOneId));
            MockHttpServletRequest r4 = new MockHttpServletRequest("GET", "/carlos/smart/consent");
            r4.setSecure(true);
            r4.setContextPath("/carlos");
            r4.setServletPath("/smart/consent");
            r4.setParameter("request", hOneId);
            var s4 = r4.getSession(true);
            s4.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, "FAKE-oneid-handle");
            clinician.setSession(s4);
            s4.setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
            s4.setAttribute(SessionConstants.LOGGED_IN_SECURITY, clinician.getLoggedInSecurity());
            SmartBrowser.stage(r4, hOneId, nowEpoch);
            authFilter.doFilter(r4, new MockHttpServletResponse(), mock(FilterChain.class));
            verify(mockAuthSvc).denyPendingConsentOnGet(eq(hOneId), eq(clinician), eq(true), eq("ONEID_SESSION_INVALID"), anyString());

            // 5. POST ASSURANCE_UNVERIFIED -> passes explicitDenialReason="ASSURANCE_UNVERIFIED" and redirects with access_denied.
            String hPost = String.format("FAKEhandle%033d", 5);
            var pPost = new SmartAuthorizationService.PendingConsent(hPost, CLIENT_ID, "FAKE App", "https://app.example.test/cb",
                    "patient/Patient.rs", List.of("patient/Patient.rs"), "s5", null, pkce, 88L, "999998", 42, 1001,
                    null, null, null, SmartLaunchContext.AUTH_METHOD_NATIVE_MFA, BASE_FHIR_URL, NOW,
                    NOW.plusSeconds(300));
            when(mockAuthSvc.getPendingConsent(hPost)).thenReturn(Optional.of(pPost));
            MockHttpServletRequest r5 = new MockHttpServletRequest("POST", "/carlos/smart/consent");
            r5.setSecure(true);
            r5.setContextPath("/carlos");
            r5.setServletPath("/smart/consent");
            r5.setParameter("request", hPost);
            r5.setParameter("decision", "approve");
            r5.setParameter("CSRF-TOKEN", "FAKE-csrf-token");
            var s5 = r5.getSession(true);
            clinician.setSession(s5);
            s5.setAttribute(clinician.LOGGED_IN_INFO_KEY, clinician);
            s5.setAttribute(SessionConstants.LOGGED_IN_SECURITY, clinician.getLoggedInSecurity());
            SmartBrowser.stage(r5, hPost, nowEpoch);
            MockHttpServletResponse postResp = new MockHttpServletResponse();
            authFilter.doFilter(r5, postResp, mock(FilterChain.class));
            assertThat(postResp.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/smart/denied.jsp");
            assertThat(r5.getAttribute("smartDeniedReturn").toString()).contains("error=access_denied");
            verify(mockAuthSvc).denyPendingConsentOnGet(eq(hPost), eq(clinician), eq(true),
                    eq("NATIVE_MFA_REQUIRED"), anyString());
        }
    }

    private static SmartPlatformConfig enabledConfig() {
        SmartPlatformConfig cfg = new SmartPlatformConfig();
        cfg.setSmartEnabled(true);
        cfg.setFhirBaseUrl(BASE_FHIR_URL);
        return cfg;
    }

    private static void supplyLaunchChart(SmartEhrLaunchService launch, LoggedInInfo clinician) {
        var charts = mock(DemographicDao.class);
        when(charts.getDemographicById(1001)).thenReturn(buildDemo(1001, "FAKE-Alpha", "9991112222", "ON", "AC"));
        launch.setDemographicDao(charts);
        launch.setDemographicMergedDao(mock(DemographicMergedDao.class));
        clinician.setSession(new MockHttpServletRequest().getSession(true));
    }

    private static Demographic buildDemo(int id, String lastName, String hin, String hcType, String status) {
        Demographic d = new Demographic();
        d.setDemographicNo(id);
        d.setLastName(lastName);
        d.setFirstName("FAKE-First");
        d.setHin(hin);
        d.setHcType(hcType);
        d.setPatientStatus(status);
        return d;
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

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
