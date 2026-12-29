/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormShape;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ConsultationFaxSubmitController} and {@link ConsultationFaxSubmissionService}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ConsultationFaxSubmitController clean-room unit tests")
class ConsultationFaxSubmitControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private FaxConfigDao faxConfigDao;
    private FaxManager faxManager;
    private ClinicDAO clinicDao;
    private DocumentAttachmentManager documentAttachmentManager;
    private NioFileManager nioFileManager;
    private ConsultationManager consultationManager;
    private ConsultationFaxSubmitController action;

    @BeforeEach
    void setUpDependencies() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        consultationRequestDao = createAndRegisterMock(ConsultationRequestDao.class);
        faxConfigDao = createAndRegisterMock(FaxConfigDao.class);
        faxManager = createAndRegisterMock(FaxManager.class);
        clinicDao = createAndRegisterMock(ClinicDAO.class);
        documentAttachmentManager = createAndRegisterMock(DocumentAttachmentManager.class);
        nioFileManager = createAndRegisterMock(NioFileManager.class);
        consultationManager = createAndRegisterMock(ConsultationManager.class);

        ConsultationFaxSubmissionService service = new ConsultationFaxSubmissionService(
                securityInfoManager,
                consultationRequestDao,
                faxConfigDao,
                faxManager,
                clinicDao,
                documentAttachmentManager,
                nioFileManager,
                new ConsultationFaxCoverAttachmentsLoader(mock(AttachmentOwnershipService.class), consultationManager));
        action = new ConsultationFaxSubmitController(securityInfoManager, service);
    }

    @Test
    void shouldAcceptNoFormField_toPreventPropertyBinding() {
        // The service reads and checks the posted values itself.
        assertThat(FormShape.of(ConsultationFaxSubmitController.class).names()).isEmpty();
    }

    @Test
    void shouldReturnCancelWithoutRequiringPostOrFaxPrivilege_whenMethodIsCancel() {
        MockHttpServletRequest req = authenticatedRequest("GET");
        req.setParameter("method", "cancel");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);

        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo("cancel");
        }
    }

    @Test
    void shouldThrowSecurityException_whenReqIdAliasConflictsWithRequestId() {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("reqId", "99");
        req.setParameter("demographicNo", "200");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        grantAllPrivileges(200);

        String prevFax = setConsultFaxEnabled("yes");
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
        }
    }

    @Test
    void shouldAbortAllOrNothing_whenAnyCopyToRecipientJsonIsMalformed() {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165550100");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        req.setParameter("faxRecipients", new String[]{"\"name\":\"OK\",\"fax\":\"4165550188\"", "not-valid-json"});
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));

        String prevFax = setConsultFaxEnabled("yes");
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
            assertThat(req.getAttribute("errorMessage")).isNotNull();
            verify(faxManager, never()).persistAndLogConsultationFaxJobs(any(), anyList(), anyInt());
            verify(consultationRequestDao, times(1)).find(Integer.valueOf(10));
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
        }
    }

    @Test
    void shouldReturnExpectedErrorWording_whenSenderAccountIsNotConfigured() {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165559999");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));

        String prevFax = setConsultFaxEnabled("yes");
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
            String msg = String.valueOf(req.getAttribute("errorMessage")).toLowerCase();
            assertThat(msg).contains("could not be sent").contains("not configured");
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
        }
    }

    @Test
    void shouldNameTheDocumentAndItsFormat_whenAnAttachedImageIsJpeg2000() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165550100");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));
        when(documentAttachmentManager.renderConsultationFormWithAttachments(req, resp)).thenThrow(
                new PDFGenerationException("PRIVATE_RENDER_MESSAGE",
                        new UnsupportedImageFormatException("FAKE old scan", "JPEG 2000")));

        String prevFax = setConsultFaxEnabled("yes");
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
            assertThat(req.getAttribute("errorMessage")).asString()
                    .contains("\"FAKE old scan\"", "JPEG 2000")
                    .doesNotContain("PRIVATE_RENDER_MESSAGE");
            verify(faxManager, never()).persistAndLogConsultationFaxJobs(any(), anyList(), anyInt());
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
        }
    }

    @Test
    void shouldReturn503AndPreserveAttemptFiles_whenTransactionalCommitThrowsRuntimeException(@TempDir Path docDir)
            throws Exception {
        Path appTempDir = Files.createDirectories(
                Paths.get(System.getProperty("java.io.tmpdir"), "carlos-temp"));
        Path tempPdf = Files.createTempFile(appTempDir, "combinedPDF_200_", ".pdf");
        Files.write(tempPdf, new byte[]{1, 2, 3});
        Path promotedPdf = docDir.resolve("promoted_consult.pdf");
        Files.write(promotedPdf, new byte[]{4, 5, 6});

        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165550100");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        req.setParameter("coverpage", "false");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));
        when(clinicDao.getClinic()).thenReturn(mock(Clinic.class));
        when(documentAttachmentManager.renderConsultationFormWithAttachments(req, resp)).thenReturn(tempPdf);
        when(nioFileManager.promoteApplicationTempFile(tempPdf)).thenReturn(promotedPdf);
        doThrow(new IllegalStateException("commit ack lost"))
                .when(faxManager).persistAndLogConsultationFaxJobs(any(), anyList(), eq(10));

        String prevFax = setConsultFaxEnabled("yes");
        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class);
                MockedStatic<EDocUtil> edocMock = mockStatic(EDocUtil.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            edocMock.when(() -> EDocUtil.getPDFPageCount(promotedPdf.toString())).thenReturn(2);

            assertThat(action.execute()).isEqualTo("faxUncertain");
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            // Promoted file MUST NOT be deleted on uncertain commit!
            assertThat(Files.exists(promotedPdf)).isTrue();
            // Application temp file SHOULD be cleaned up in finally.
            assertThat(Files.exists(tempPdf)).isFalse();
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    @Test
    void shouldReturnSuccessAndToleratePostCommitAuditFailure_whenCommitSucceeds(@TempDir Path docDir)
            throws Exception {
        Path appTempDir = Files.createDirectories(
                Paths.get(System.getProperty("java.io.tmpdir"), "carlos-temp"));
        Path tempPdf = Files.createTempFile(appTempDir, "combinedPDF_200_", ".pdf");
        Files.write(tempPdf, new byte[]{1, 2, 3});
        Path promotedPdf = docDir.resolve("promoted_ok.pdf");
        Files.write(promotedPdf, new byte[]{4, 5, 6});

        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165550100");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        req.setParameter("coverpage", "false");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));
        when(clinicDao.getClinic()).thenReturn(mock(Clinic.class));
        when(documentAttachmentManager.renderConsultationFormWithAttachments(req, resp)).thenReturn(tempPdf);
        when(nioFileManager.promoteApplicationTempFile(tempPdf)).thenReturn(promotedPdf);

        logActionMock.when(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                        any(String.class), any(String.class), any(String.class), any(String.class)))
                .thenThrow(new RuntimeException("audit store temporary blip"));

        String prevFax = setConsultFaxEnabled("yes");
        String prevDocDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class);
                MockedStatic<EDocUtil> edocMock = mockStatic(EDocUtil.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);
            edocMock.when(() -> EDocUtil.getPDFPageCount(promotedPdf.toString())).thenReturn(1);

            assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(req.getAttribute("faxSuccessful")).isEqualTo(Boolean.TRUE);
            assertThat(Files.exists(promotedPdf)).isTrue();
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
            restoreProperty("DOCUMENT_DIR", prevDocDir);
        }
    }

    @Test
    void shouldAskForAShorterNote_whenTheCoverPageCannotShowAllOfIt() throws Exception {
        MockHttpServletRequest req = authenticatedRequest("POST");
        req.setParameter("requestId", "10");
        req.setParameter("demographicNo", "200");
        req.setParameter("senderFaxNumber", "4165550100");
        req.setParameter("recipient", "Dr. FAKE");
        req.setParameter("recipientFaxNumber", "4165550199");
        req.setParameter("coverpage", "true");
        req.setParameter("comments", "FAKE instruction for the receiving clinic.\n".repeat(80));
        MockHttpServletResponse resp = new MockHttpServletResponse();

        grantAllPrivileges(200);
        stubConsultation(10, 200);
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrFaxConfig("4165550100")));

        String prevFax = setConsultFaxEnabled("yes");
        try (MockedStatic<CurrentRequest> current = mockStatic(CurrentRequest.class)) {
            current.when(CurrentRequest::getRequest).thenReturn(req);
            current.when(CurrentRequest::getResponse).thenReturn(resp);

            assertThat(action.execute()).isEqualTo("preview");
            assertThat(String.valueOf(req.getAttribute("faxCorrection"))).contains("cover page");
            assertThat(req.getAttribute("fax")).isEqualTo("4165550199");
            verify(documentAttachmentManager, never()).renderConsultationFormWithAttachments(any(), any());
            verify(faxManager, never()).persistAndLogConsultationFaxJobs(any(), anyList(), anyInt());
        } finally {
            restoreProperty("consultation_fax_enabled", prevFax);
        }
    }

    private void grantAllPrivileges(int demographicNo) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq("w"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(demographicNo)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(
                        any(LoggedInInfo.class), eq("_con"), eq("w"), eq(Integer.toString(demographicNo))))
                .thenReturn(true);
    }

    private void stubConsultation(int requestId, int demographicNo) {
        ConsultationRequest cr = new ConsultationRequest();
        cr.setDemographicId(demographicNo);
        when(consultationRequestDao.find(Integer.valueOf(requestId))).thenReturn(cr);
    }

    private static FaxConfig activeSrFaxConfig(String faxNumber) {
        FaxConfig cfg = new FaxConfig();
        cfg.setFaxNumber(faxNumber);
        cfg.setAccountName("FAKE Clinic Fax");
        cfg.setFaxUser("fakeuser");
        cfg.setActive(true);
        cfg.setProviderType(FaxConfig.ProviderType.SRFAX);
        return cfg;
    }

    private static String setConsultFaxEnabled(String value) {
        String prev = CarlosProperties.getInstance().getProperty("consultation_fax_enabled");
        CarlosProperties.getInstance().setProperty("consultation_fax_enabled", value);
        return prev;
    }

    private static void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }

    private static MockHttpServletRequest authenticatedRequest(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/encounter/oscarConsultationRequest/ConsultationFormFax");
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo loggedInInfo = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        loggedInInfo.setLoggedInProvider(provider);
        loggedInInfo.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);
        request.setSession(session);
        return request;
    }
}
