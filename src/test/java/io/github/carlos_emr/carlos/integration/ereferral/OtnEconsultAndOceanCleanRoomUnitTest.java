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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.enumerator.ConsultationRequestExtKey;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.EConsultController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctDisplayEconsultController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EctSessionBean;
import io.github.carlos_emr.carlos.encounter.pageUtil.NavBarDisplayDAO;
import io.github.carlos_emr.carlos.integration.launch.dto.ContextualLaunchResult;
import io.github.carlos_emr.carlos.integration.launch.service.ContextualLaunchService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.rest.conversion.OtnEconsultConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Clean-room unit tests for the superseded OTN eConsult classes
 * ({@link ConsultationRequestExtKey}, {@link OtnEconsult}, {@link OtnEconsultConverter},
 * {@link EConsultController}, and {@link EctDisplayEconsultController}) using synthetic {@code FAKE-*}
 * fixtures only.
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11b — Clean-Room OTN eConsult & Encounter Display Actions")
class OtnEconsultAndOceanCleanRoomUnitTest {

    @AfterEach
    void tearDown() {
        PageRequests.clear();
        io.github.carlos_emr.carlos.utility.SpringUtils.setBeanFactory(null);
    }

    @Test
    void shouldPreserveConsultationRequestExtKeysAndLookupSafely() {
        assertThat(ConsultationRequestExtKey.EREFERRAL_REF.getKey()).isEqualTo("ereferral_ref");
        assertThat(ConsultationRequestExtKey.EREFERRAL_SERVICE.getKey()).isEqualTo("ereferral_service");
        assertThat(ConsultationRequestExtKey.EREFERRAL_DOCTOR.getKey()).isEqualTo("ereferral_doctor");
        assertThat(ConsultationRequestExtKey.fromKey("EREFERRAL_REF"))
                .contains(ConsultationRequestExtKey.EREFERRAL_REF);
        assertThat(ConsultationRequestExtKey.fromKey("unknown")).isEmpty();
    }

    @Test
    void shouldConvertOtnEconsultWithDeterministicSha256DedupDigestAndSanitizedFilename() {
        OtnEconsult dto = new OtnEconsult();
        assertThat(dto.getDocDescription()).isEqualTo(OtnEconsult.DEFAULT_DOC_DESCRIPTION);
        assertThat(OtnEconsult.getDoctype()).isEqualTo(DocumentDao.DocumentType.ECONSULT);
        assertThat(OtnEconsult.getDoctypecode()).isEqualTo('A');

        byte[] pdfBytes = "%PDF-1.4\nFAKE-OTN-ECONSULT-PAYLOAD".getBytes(StandardCharsets.UTF_8);
        dto.setDemographicNo(1001);
        dto.setConsultId(55);
        dto.setFileName("../../evil/FAKE_consult.pdf");
        dto.setContentType("application/pdf");
        dto.setContents(pdfBytes);
        dto.setImportDate(Date.from(Instant.parse("2026-12-21T07:00:00Z")));

        LoggedInInfo info = fakeLoggedInInfo("999998");
        OtnEconsultConverter converter = new OtnEconsultConverter();
        Document doc1 = converter.getAsDomainObject(info, dto);
        Document doc2 = converter.getAsDomainObject(info, dto);

        assertThat(doc1.getDoctype()).isEqualTo("econsult");
        assertThat(doc1.getDocfilename()).isEqualTo("FAKE_consult.pdf");
        assertThat(doc1.getDocxml()).startsWith("<otn-import sha256=\"").endsWith("\"/>");
        assertThat(doc1.getDocxml()).isEqualTo(doc2.getDocxml());

        // Changed bytes must produce a distinct SHA-256 digest
        dto.setContents("%PDF-1.4\nFAKE-CHANGED".getBytes(StandardCharsets.UTF_8));
        Document doc3 = converter.getAsDomainObject(info, dto);
        assertThat(doc3.getDocxml()).isNotEqualTo(doc1.getDocxml());

        OtnEconsult roundTripped = converter.getAsTransferObject(info, doc1);
        assertThat(roundTripped.getFileName()).isEqualTo("FAKE_consult.pdf");
        assertThat(roundTripped.getContents()).isEqualTo(pdfBytes);

        // Item 5: document.docdesc (VARCHAR(255) utf8mb4) contract:
        // 1. null and blank default to "OTN eConsult Consultation"
        dto.setDocDescription(null);
        assertThat(converter.getAsDomainObject(info, dto).getDocdesc()).isEqualTo("OTN eConsult Consultation");
        dto.setDocDescription("   ");
        assertThat(converter.getAsDomainObject(info, dto).getDocdesc()).isEqualTo("OTN eConsult Consultation");

        // 2. Text with HTML metacharacters is stored as written: every page encodes it when it shows it
        dto.setDocDescription("Cardiology reply & plan");
        assertThat(converter.getAsDomainObject(info, dto).getDocdesc()).isEqualTo("Cardiology reply & plan");

        // 3. 4-byte emoji (surrogate pairs) truncated by Unicode code points without splitting surrogates
        dto.setDocDescription("\uD83D\uDE00".repeat(300));
        String emojiBounded = converter.getAsDomainObject(info, dto).getDocdesc();
        assertThat(emojiBounded).isEqualTo("\uD83D\uDE00".repeat(255));
        assertThat(emojiBounded.codePointCount(0, emojiBounded.length())).isEqualTo(Document.DESCRIPTION_MAX_LENGTH);
        assertThat(Document.descriptionFits(emojiBounded)).isTrue();
    }

    @Test
    void shouldEnforcePrivilegesAndRedirectThroughContextualLaunchAndOneIdStepUp() throws Exception {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        ContextualLaunchService launch = mock(ContextualLaunchService.class);
        CaseManagementManager programs = mock(CaseManagementManager.class);
        when(programs.isClientInProgramDomain("999998", "1001")).thenReturn(true);
        EConsultController action = new EConsultController(sec, new SmartFeatureAvailability(() -> "ON"), providerOf(launch),
                programs, mock(DemographicDao.class));

        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/econsult");
        req.setContextPath("/carlos");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        LoggedInInfo info = fakeLoggedInInfo("999998");
        req.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, info.getLoggedInSecurity());
        req.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER, info.getLoggedInProvider());
        req.getSession().setAttribute(info.LOGGED_IN_INFO_KEY, info);

        PageRequests.clear();
        PageRequests.request(req);
        PageRequests.response(resp);

        // Missing _con r privilege throws SecurityException
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq(null))).thenReturn(false);
        action.setDemographicNo("1001");
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);

        // Granted _con r (global + per-patient) + _demographic r, STEP_UP_REQUIRED -> renders CSRF-protected stepUp JSP
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq(null))).thenReturn(true);
        when(sec.hasPrivilege(any(), eq("_demographic"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        // Per-patient _con$1001 denied -> throws SecurityException (HIGH-6)
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(false);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);

        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        when(launch.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.stepUpRequired(OneIdReturnDestination.ECONSULT_RESUME, "NO_ACTIVE_GRANT"));
        String stepUpResult = action.execute();
        assertThat(stepUpResult).isEqualTo("stepUp");
        assertThat(resp.getRedirectedUrl()).isNull();
        assertThat(req.getAttribute("econsultResumeStatus")).isEqualTo("STEP_UP_REQUIRED");
        assertThat(req.getAttribute("econsultStepUpDestination")).isEqualTo("ECONSULT_RESUME");
        assertThat(req.getAttribute("econsultResumeLocale")).isNotNull();

        // READY -> redirects directly to validated HTTPS OTNhub launch URL
        MockHttpServletResponse readyResp = new MockHttpServletResponse();
        PageRequests.response(readyResp);
        when(launch.prepareLaunch(any(), any(), any())).thenReturn(
                ContextualLaunchResult.ready(
                        "https://otnhub.example.test/econsult?launch=opaque", "opaque",
                        Instant.parse("2026-12-21T07:10:00Z"), "topic-1", "uao-1"));
        action.execute();
        assertThat(readyResp.getRedirectedUrl()).isEqualTo("https://otnhub.example.test/econsult?launch=opaque");

        // Unsupported HTTP method PUT -> 405 Method Not Allowed
        MockHttpServletRequest putReq = new MockHttpServletRequest("PUT", "/carlos/econsult");
        MockHttpServletResponse putResp = new MockHttpServletResponse();
        PageRequests.request(putReq);
        PageRequests.response(putResp);
        action.execute();
        assertThat(putResp.getStatus()).isEqualTo(405);
    }

    @Test
    void shouldIncludeCsrfGuardEliminateInlineScriptsHardenOceanJsAndDefineI18nKeys() throws Exception {
        // Phase C M1: all POST JSPs include /csrfguard and smart/denied.jsp has zero inline <script>
        for (String jsp : List.of(
                "src/main/webapp/WEB-INF/jsp/integration/smart/adminClients.jsp",
                "src/main/webapp/WEB-INF/jsp/integration/ereferral/adminSettings.jsp",
                "src/main/webapp/WEB-INF/jsp/integration/ereferral/detail.jsp",
                "src/main/webapp/WEB-INF/jsp/launch/econsultResume.jsp")) {
            String text = java.nio.file.Files.readString(java.nio.file.Path.of(jsp), StandardCharsets.UTF_8);
            assertThat(text).as("%s must include /csrfguard", jsp).contains("/csrfguard");
        }
        String resumeJsp = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/launch/econsultResume.jsp"), StandardCharsets.UTF_8);
        assertThat(resumeJsp).contains("/oneId/connect").contains("returnDestination");

        String deniedJsp = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/WEB-INF/jsp/smart/denied.jsp"), StandardCharsets.UTF_8);
        assertThat(deniedJsp)
                .doesNotContain("<script>")
                .doesNotContain("data-redirect-url")
                .contains("smartDeniedReturn");

        // Phase C Minor 17: Ocean JS rejects IPv4 & local/internal TLDs and has zero vendor brand names
        for (String js : List.of(
                "src/main/webapp/js/custom/ocean/global.js",
                "src/main/webapp/js/custom/ocean/cme.js",
                "src/main/webapp/js/custom/ocean/conreq.js")) {
            String src = java.nio.file.Files.readString(java.nio.file.Path.of(js), StandardCharsets.UTF_8);
            assertThat(src).doesNotContainIgnoringCase("cognisantmd")
                    .contains("IPV4_PATTERN")
                    .contains(".localhost")
                    .contains(".local")
                    .contains(".internal");
        }

        // Phase C Minor 18: localized confirm attribute and all 5 i18n bundles define encounter.LeftNavBar.eConsult
        String uiJs = java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/webapp/js/integration/ereferral-ui.js"), StandardCharsets.UTF_8);
        assertThat(uiJs).contains("data-confirm-message").doesNotContain("Revoke this referral");
        for (String locale : List.of("en", "es", "fr", "pl", "pt_BR")) {
            String props = java.nio.file.Files.readString(
                    java.nio.file.Path.of("src/main/resources/oscarResources_" + locale + ".properties"),
                    StandardCharsets.UTF_8);
            assertThat(props)
                    .contains("encounter.LeftNavBar.eConsult=")
                    .contains("ereferral.confirm.revoke=")
                    .contains("smart.launch.stepup.notice=")
                    .contains("smart.launch.stepup.btn=");
        }
    }

    @Test
    void shouldRenderEncounterEconsultSidebarWithSafeHtmlEncoding_andReturnFalseWhenDenied() {
        SecurityInfoManager sec = mock(SecurityInfoManager.class);
        ConsultationManager consultMgr = mock(ConsultationManager.class);
        org.springframework.beans.factory.support.StaticListableBeanFactory bf =
                new org.springframework.beans.factory.support.StaticListableBeanFactory();
        bf.addBean("securityInfoManager", sec);
        bf.addBean("consultationManager", consultMgr);
        io.github.carlos_emr.carlos.utility.SpringUtils.setBeanFactory(bf);

        LoggedInInfo info = fakeLoggedInInfo("999998");
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/carlos/encounter/displayEconsultation");
        req.setContextPath("/carlos");
        req.getSession(true).setAttribute(SessionConstants.LOGGED_IN_SECURITY, info.getLoggedInSecurity());
        req.getSession().setAttribute(SessionConstants.LOGGED_IN_PROVIDER, info.getLoggedInProvider());
        req.getSession().setAttribute(info.LOGGED_IN_INFO_KEY, info);
        PageRequests.clear();
        PageRequests.request(req);
        PageRequests.response(new MockHttpServletResponse());

        EctDisplayEconsultController action = newController(EctDisplayEconsultController.class, sec, consultMgr);
        EctSessionBean bean = new EctSessionBean();
        bean.demographicNo = "1001";

        // Item 4: denied when _con r for demographicNo fails -> returns false with 0 calls to consultationManager
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(false);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        assertThat(action.getInfo(bean, req, new NavBarDisplayDAO())).isFalse();
        org.mockito.Mockito.verify(consultMgr, org.mockito.Mockito.never()).getEconsultDocuments(any(), org.mockito.ArgumentMatchers.anyInt());

        // Item 4: denied when #3903 isAllowedAccessToPatientRecord fails -> returns false with 0 calls to consultationManager
        when(sec.hasPrivilege(any(), eq("_con"), eq("r"), eq("1001"))).thenReturn(true);
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(false);
        assertThat(action.getInfo(bean, req, new NavBarDisplayDAO())).isFalse();
        org.mockito.Mockito.verify(consultMgr, org.mockito.Mockito.never()).getEconsultDocuments(any(), org.mockito.ArgumentMatchers.anyInt());

        // Authorized via _con r (demoNo), isAllowedAccessToPatientRecord and the rights to open a document -> renders encoded title
        when(sec.isAllowedAccessToPatientRecord(any(), eq(1001))).thenReturn(true);
        for (String object : List.of("_con", "_edoc", "_newCasemgmt.documents")) {
            when(sec.hasPrivilege(any(), eq(object), eq("r"), org.mockito.ArgumentMatchers.isNull())).thenReturn(true);
        }
        Document doc = new Document();
        doc.setDocumentNo(77);
        doc.setDocdesc("FAKE <script>alert(1)</script> eConsult");
        doc.setObservationdate(Date.from(Instant.parse("2026-12-20T12:00:00Z")));
        when(consultMgr.getEconsultDocuments(any(), eq(1001))).thenReturn(List.of(doc));

        NavBarDisplayDAO dao = new NavBarDisplayDAO();
        boolean ok = action.getInfo(bean, req, dao);
        assertThat(ok).isTrue();
        assertThat(action.getCmd()).isEqualTo("eConsult");
        assertThat(dao.getItem(0).getTitle())
                .doesNotContain("<script>")
                .contains("&lt;script&gt;");
    }

    private static LoggedInInfo fakeLoggedInInfo(String providerNo) {
        LoggedInInfo info = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo(providerNo);
        p.setFirstName("FAKE");
        p.setLastName("Clinician");
        Security s = new Security();
        s.setSecurityNo(42);
        s.setProviderNo(providerNo);
        info.setLoggedInProvider(p);
        info.setLoggedInSecurity(s);
        return info;
    }
}
