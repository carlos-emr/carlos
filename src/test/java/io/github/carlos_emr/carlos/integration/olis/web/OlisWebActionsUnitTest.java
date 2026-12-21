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
package io.github.carlos_emr.carlos.integration.olis.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.documentManager.data.LabAttachmentReference;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisVaultStatus;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisAlertEventDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisPollRunDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisProviderPollStateDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisRequestNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisResultNomenclatureDao;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisTransactionLogDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirConsentDetector;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryResult;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisInboxIngestionService;
import io.github.carlos_emr.carlos.integration.olis.ingest.OlisIngestionResult;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.nomenclature.OlisNomenclatureLoaderService;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisFhirBundleParser;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisPollingOrchestrator;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests covering OntarioMD OLIS clinician and administration Struts 7 actions and
 * {@link OlisWebReplies} security invariants (RBAC, HTTP verb enforcement, Ontario region /
 * enabled gating, PCOI CSP {@code frame-src}, PRG relative redirect validation, zero secret echo,
 * and POST-only patient last-name filtering).
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Track 2 Batch 10c — OLIS Clinician & Admin Struts 7 Actions")
class OlisWebActionsUnitTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-20T18:00:00Z"), ZoneOffset.UTC);

    private SecurityInfoManager securityInfoManager;
    private OlisFeatureAvailability featureAvailability;
    private OlisConfigDao configDao;
    private DemographicDao demographicDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo loggedInInfo;
    private OlisConfig enabledConfig;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        featureAvailability = mock(OlisFeatureAvailability.class);
        configDao = mock(OlisConfigDao.class);
        demographicDao = mock(DemographicDao.class);

        when(featureAvailability.isAvailable()).thenReturn(true);

        enabledConfig = new OlisConfig();
        enabledConfig.setEnabled(true);
        enabledConfig.setFhirEnabled(true);
        enabledConfig.setHl7SoapEnabled(true);
        when(configDao.findSingleton()).thenReturn(Optional.of(enabledConfig));

        request = new MockHttpServletRequest();
        request.setContextPath("/carlos");
        response = new MockHttpServletResponse();

        loggedInInfo = new LoggedInInfo();
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        loggedInInfo.setLoggedInProvider(provider);
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);

        ActionContext.of().bind();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
    }

    @AfterEach
    void tearDown() {
        ActionContext.clear();
    }

    @Test
    void shouldRejectInvalidRelativeRedirects_andEscapeHtmlInJsonReplies() throws Exception {
        assertThatThrownBy(() -> OlisWebReplies.validateRelativeRedirectPath("https://evil.example/olis"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OlisWebReplies.validateRelativeRedirectPath("//evil.example/olis"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OlisWebReplies.validateRelativeRedirectPath("/admin/olis/settings\r\nX-Injected: 1"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OlisWebReplies.validateRelativeRedirectPath("/admin\\olis"))
                .isInstanceOf(IllegalArgumentException.class);

        OlisWebReplies.sendValidatedPrgRedirect(request, response, "/admin/olis/settings?outcome=saved");
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=saved");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");

        MockHttpServletResponse jsonResp = new MockHttpServletResponse();
        OlisWebReplies.writeJson(jsonResp, 200, Map.of("msg", "<script>&alert(1)</script>"));
        assertThat(jsonResp.getContentAsString())
                .contains("\\u003cscript\\u003e\\u0026alert(1)\\u003c/script\\u003e")
                .doesNotContain("<script>");
        assertThat(jsonResp.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
    }

    @Test
    void shouldEmitPcoiFrameSrcCsp_whenViewingOlisSearchInOntario() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), eq("1001"))).thenReturn(true);

        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setLastName("FAKE-DOE");
        demo.setFirstName("FAKE-JANE");
        demo.setHin("9999999901");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OlisNomenclatureLoaderService nomenclature = mock(OlisNomenclatureLoaderService.class);
        when(nomenclature.searchRequestCodes(anyString(), anyInt())).thenReturn(List.of());
        when(nomenclature.searchResultCodes(anyString(), anyInt())).thenReturn(List.of());

        PcoiFramePolicyResolver framePolicyResolver = mock(PcoiFramePolicyResolver.class);
        when(framePolicyResolver.frameOrigins()).thenReturn(List.of("https://pcoi.example.invalid"));

        request.setMethod("GET");
        request.setParameter("demographicNo", "1001");

        ViewOlisSearch2Action action = new ViewOlisSearch2Action(
                securityInfoManager, featureAvailability, configDao, demographicDao, nomenclature, framePolicyResolver);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(response.getHeader("Content-Security-Policy"))
                .contains("frame-src https://pcoi.example.invalid")
                .contains("object-src 'none'");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(request.getAttribute("olisPatient")).isSameAs(demo);
    }

    @Test
    void shouldThrowSecurityException_whenMissingLabPrivilegeOnSearch() {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(false);
        request.setMethod("GET");

        ViewOlisSearch2Action action = new ViewOlisSearch2Action(
                securityInfoManager, featureAvailability, configDao, demographicDao,
                mock(OlisNomenclatureLoaderService.class), mock(PcoiFramePolicyResolver.class));

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_lab)");
    }

    @Test
    void shouldReturn404_whenOutsideOntarioOrDisabledForClinicianRoutes() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        when(featureAvailability.isAvailable()).thenReturn(false);
        request.setMethod("GET");

        ResumeOlisSearch2Action resume = new ResumeOlisSearch2Action(
                securityInfoManager, featureAvailability, configDao);
        assertThat(resume.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);

        response = new MockHttpServletResponse();
        ServletActionContext.setResponse(response);
        when(featureAvailability.isAvailable()).thenReturn(true);
        enabledConfig.setEnabled(false);
        assertThat(resume.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(404);
    }

    @Test
    void shouldReturnJsonConsentWarnings_whenExecutingFhirQuery() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), eq("1001"))).thenReturn(true);
        Demographic demo = new Demographic();
        demo.setDemographicNo(1001);
        demo.setHin("9999999901");
        demo.setYearOfBirth("1984");
        demo.setMonthOfBirth("05");
        demo.setDateOfBirth("14");
        when(demographicDao.getDemographicById(1001)).thenReturn(demo);

        OlisQueryGateway gateway = mock(OlisQueryGateway.class);
        OlisFhirConsentDetector.ConsentDetectionResult consent = new OlisFhirConsentDetector.ConsentDetectionResult(
                true, false, List.of("320"), List.of("Test request consent block 320"));
        OlisFhirQueryResult queryResult = new OlisFhirQueryResult(
                OlisTransactionLog.Outcome.BLOCKED_320, 200, List.of(), List.of(), consent,
                "FAKE-REQ-001", "FAKE-CORR-001", "FAKE-GTWY-001", "FAKE-LOB-001", "FAKE-SUP-001",
                false, null, "320", 1, 0, 12L);
        when(gateway.executeFhirPatientQuery(any(), any(), any(), isNull())).thenReturn(queryResult);

        OlisConsentOverrideCoordinator consentCoordinator = mock(OlisConsentOverrideCoordinator.class);
        when(consentCoordinator.allowedFrameOrigins()).thenReturn(List.of("https://pcoi.example.invalid"));

        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("transport", "FHIR_R4");
        request.setParameter("startDate", "2026-01-01");

        ExecuteOlisQuery2Action action = new ExecuteOlisQuery2Action(
                securityInfoManager, featureAvailability, configDao, demographicDao, gateway,
                new OlisFhirBundleParser(), new OlisHl7v251ResponseParser(), consentCoordinator);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString())
                .contains("\"blocked320\":true")
                .contains("\"supportRef\":\"FAKE-SUP-001\"");
    }

    @Test
    void shouldStreamPdfWithSecurityHeaders_whenPrintingStoredOlisLab() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), isNull())).thenReturn(true);
        String hl7 = "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-PRT-1|P|2.5.1\r"
                + "PID|1||9999999901^ON^^JHN^ON||FAKE-PRINT^FAKE-USER||19840514|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-PRT||CM\r"
                + "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500|||||||||||||||20261220090000-0500||CH|F\r"
                + "OBX|1|NM|14749-6^Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F\r";
        Hl7TextMessage stored = new Hl7TextMessage();
        stored.setType("OLIS_HL7");
        stored.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(hl7.getBytes(StandardCharsets.UTF_8)));

        Hl7TextMessageDao msgDao = mock(Hl7TextMessageDao.class);
        when(msgDao.find(Integer.valueOf(501))).thenReturn(stored);

        request.setMethod("GET");
        request.setParameter("labNo", "501");

        PrintOlisReport2Action action = new PrintOlisReport2Action(
                securityInfoManager, featureAvailability, configDao, msgDao,
                new OlisFhirBundleParser(), new OlisHl7v251ResponseParser(),
                new OlisLabPdfComposer(), FIXED_CLOCK);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(response.getContentAsByteArray()).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    void shouldExposeOnlyNonSecretVaultStatus_whenViewingAdminSettingsWhileDisabled() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(false);

        OlisVaultStatus status = new OlisVaultStatus(
                false, false, false, "OLIS", "/DiagnosticReport", "https://hial.example.invalid/olis",
                "CARLOS", "FAKE-CLINIC", "FAKE-HIC", "FAKE-HIC-NAME", 15, 10, 60, 4_194_304, 3, 0,
                "pcoi", "fhir", true, "CN=FAKE-MTLS", Instant.parse("2028-01-01T00:00:00Z"),
                true, "CN=FAKE-WSS", Instant.parse("2028-01-01T00:00:00Z"), true, true, null, null, null);
        OlisCredentialVaultService vaultService = mock(OlisCredentialVaultService.class);
        when(vaultService.getStatus(any())).thenReturn(status);

        OlisProviderPollStateDao pollStateDao = mock(OlisProviderPollStateDao.class);
        OlisPollRunDao pollRunDao = mock(OlisPollRunDao.class);
        OlisAlertEventDao alertEventDao = mock(OlisAlertEventDao.class);
        OlisRequestNomenclatureDao reqDao = mock(OlisRequestNomenclatureDao.class);
        OlisResultNomenclatureDao resDao = mock(OlisResultNomenclatureDao.class);
        when(pollStateDao.findAllTargets()).thenReturn(List.of());
        when(pollRunDao.findRecent(anyInt())).thenReturn(List.of());
        when(alertEventDao.findUnacknowledged(anyInt())).thenReturn(List.of());
        when(reqDao.countAll()).thenReturn(12L);
        when(resDao.countAll()).thenReturn(24L);

        request.setMethod("GET");

        ViewOlisSettings2Action action = new ViewOlisSettings2Action(
                securityInfoManager, featureAvailability, vaultService, pollStateDao,
                pollRunDao, alertEventDao, reqDao, resDao);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute("olisStatus")).isSameAs(status);
        assertThat(request.getAttribute("olisCanWrite")).isEqualTo(false);
        assertThat(request.getAttribute("olisRequestNomenclatureCount")).isEqualTo(12L);
        assertThat(request.getAttribute("olisResultNomenclatureCount")).isEqualTo(24L);
    }

    @Test
    void shouldFilterConsentReportByLastNameOnlyOnPost_andIgnoreGetLastNameParam() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);

        OlisConsentOverrideLog row1 = new OlisConsentOverrideLog();
        row1.setDemographicNo(101);
        OlisConsentOverrideLog row2 = new OlisConsentOverrideLog();
        row2.setDemographicNo(102);

        OlisConsentOverrideLogDao dao = mock(OlisConsentOverrideLogDao.class);
        when(dao.findRecent(anyInt())).thenReturn(List.of(row1, row2));

        Demographic d1 = new Demographic();
        d1.setDemographicNo(101);
        d1.setLastName("FAKE-ALPHA");
        Demographic d2 = new Demographic();
        d2.setDemographicNo(102);
        d2.setLastName("FAKE-BETA");
        when(demographicDao.getDemographicById(101)).thenReturn(d1);
        when(demographicDao.getDemographicById(102)).thenReturn(d2);

        ViewOlisConsentReport2Action action = new ViewOlisConsentReport2Action(
                securityInfoManager, featureAvailability, dao, demographicDao);

        request.setMethod("GET");
        request.setParameter("patientLastName", "ALPHA");
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat((List<?>) request.getAttribute("olisConsentRows")).hasSize(2);
        assertThat(request.getAttribute("olisLastNameFilter")).isEqualTo("");

        request = new MockHttpServletRequest("POST", "/carlos/admin/olis/consentReport");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("patientLastName", "ALPHA");
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(new MockHttpServletResponse());

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat((List<?>) request.getAttribute("olisConsentRows")).hasSize(1);
        assertThat(request.getAttribute("olisLastNameFilter")).isEqualTo("ALPHA");
    }

    @Test
    void shouldHandleImportViewletPollAndTransactionLogActions_withStrictGuards() throws Exception {
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_lab"), eq("w"), any())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.olis"), eq("w"), isNull())).thenReturn(true);

        // ImportOlisResult2Action
        OlisInboxIngestionService ingestion = mock(OlisInboxIngestionService.class);
        when(ingestion.ingestNormalizedReport(any(), eq(1001), eq("999998"), eq("999998")))
                .thenReturn(new OlisIngestionResult(
                        OlisIngestionResult.Status.INGESTED, 777, "FAKE-FP", 1001,
                        List.of("999998"), List.of(), false, 1,
                        LabAttachmentReference.stored("HL7", 777)));
        String hl7 = "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|FAKE-CLINIC|20261220100000-0500||ORU^R01|FAKE-IMP-1|P|2.5.1\r"
                + "PID|1||9999999901^ON^^JHN^ON||FAKE-IMP^FAKE-USER||19840514|F\r"
                + "ORC|RE|FAKE-P1|FAKE-F1|FAKE-PGN-IMP||CM\r"
                + "OBR|1|FAKE-P1|FAKE-F1|TR10001-1^Glucose^HL79901|||20261220080000-0500|||||||||||||||20261220090000-0500||CH|F\r"
                + "OBX|1|NM|14749-6^Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F\r";
        request.setMethod("POST");
        request.setParameter("demographicNo", "1001");
        request.setParameter("format", "HL7");
        request.setParameter("payload", hl7);
        ImportOlisResult2Action importAction = new ImportOlisResult2Action(
                securityInfoManager, featureAvailability, configDao, ingestion, new OlisHl7v251ResponseParser());
        assertThat(importAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString()).contains("777");

        // RecordOlisViewletAttempt2Action & RecordOlisViewletOutcome2Action
        OlisAuditLogService auditLogService = mock(OlisAuditLogService.class);
        request = new MockHttpServletRequest("POST", "/carlos/olis/viewletAttempt");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("status", "LOADED");
        response = new MockHttpServletResponse();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
        RecordOlisViewletAttempt2Action attemptAction = new RecordOlisViewletAttempt2Action(
                securityInfoManager, featureAvailability, configDao, auditLogService);
        assertThat(attemptAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(200);

        OlisConsentOverrideCoordinator coordinator = mock(OlisConsentOverrideCoordinator.class);
        when(coordinator.completeFhirPcoiSession(any(), any(), any(), anyInt(), any(), any(), any(), any(), anyInt()))
                .thenReturn(DhdrConsentCodes.FinalOutcome.OVERRIDE_REPORTED);
        request = new MockHttpServletRequest("POST", "/carlos/olis/viewletOutcome");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        request.setParameter("ending", "MESSAGE");
        response = new MockHttpServletResponse();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
        RecordOlisViewletOutcome2Action outcomeAction = new RecordOlisViewletOutcome2Action(
                securityInfoManager, featureAvailability, configDao, coordinator, auditLogService);
        assertThat(outcomeAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getContentAsString()).contains("\"overrideGranted\":true");

        // TriggerOlisPoll2Action PRG redirect
        OlisPollingOrchestrator orchestrator = mock(OlisPollingOrchestrator.class);
        request = new MockHttpServletRequest("POST", "/carlos/admin/olis/pollNow");
        request.setContextPath("/carlos");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        response = new MockHttpServletResponse();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
        TriggerOlisPoll2Action pollAction = new TriggerOlisPoll2Action(
                securityInfoManager, featureAvailability, orchestrator);
        assertThat(pollAction.execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(303);
        assertThat(response.getHeader("Location")).isEqualTo("/carlos/admin/olis/settings?outcome=POLLED");
        verify(orchestrator).runManualPoll(loggedInInfo);

        // ViewOlisTransactionLog2Action
        OlisTransactionLogDao txDao = mock(OlisTransactionLogDao.class);
        when(txDao.findRecent(anyInt())).thenReturn(List.of());
        request = new MockHttpServletRequest("GET", "/carlos/admin/olis/transactionLog");
        request.getSession(true).setAttribute(loggedInInfo.LOGGED_IN_INFO_KEY, loggedInInfo);
        response = new MockHttpServletResponse();
        ServletActionContext.setRequest(request);
        ServletActionContext.setResponse(response);
        ViewOlisTransactionLog2Action txAction = new ViewOlisTransactionLog2Action(
                securityInfoManager, featureAvailability, txDao);
        assertThat(txAction.execute()).isEqualTo(ActionSupport.SUCCESS);
    }
}
