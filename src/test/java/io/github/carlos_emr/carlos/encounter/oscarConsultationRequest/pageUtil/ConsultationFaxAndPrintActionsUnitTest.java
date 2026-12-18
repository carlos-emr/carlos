/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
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
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.FaxConfigDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.FaxConfig;
import io.github.carlos_emr.carlos.commn.model.FaxJob;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.openpdf.text.Document;
import org.openpdf.text.Paragraph;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Clean-room unit tests for {@link ConsultationFax2Action}, {@link ConsultationFaxSubmissionService},
 * {@link ConsultationPacketPrint2Action}, and {@link ConsultationPacketAssemblerService}.
 *
 * @since 2026-12-18
 */
@DisplayName("Consultation Fax and Print Clean-Room Action/Service Unit Tests")
@Tag("unit")
@Tag("consultation")
class ConsultationFaxAndPrintActionsUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private FaxConfigDao faxConfigDao;
    private FaxManager faxManager;
    private ClinicDAO clinicDao;
    private DocumentAttachmentManager documentAttachmentManager;
    private NioFileManager nioFileManager;
    private ConsultationManager consultationManager;
    private AttachmentOwnershipService attachmentOwnershipService;

    @BeforeEach
    void setUpMocks() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        consultationRequestDao = createAndRegisterMock(ConsultationRequestDao.class);
        faxConfigDao = createAndRegisterMock(FaxConfigDao.class);
        faxManager = createAndRegisterMock(FaxManager.class);
        clinicDao = createAndRegisterMock(ClinicDAO.class);
        documentAttachmentManager = createAndRegisterMock(DocumentAttachmentManager.class);
        nioFileManager = createAndRegisterMock(NioFileManager.class);
        consultationManager = createAndRegisterMock(ConsultationManager.class);
        attachmentOwnershipService = createAndRegisterMock(AttachmentOwnershipService.class);
    }

    @Test
    void shouldShortCircuitCancelBeforeFaxAndPostChecks_inConsultationFax2Action() throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);

        MockHttpServletRequest req = authenticatedRequest("GET", "/encounter/oscarConsultationRequest/ConsultationFormFax");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);

            ConsultationFax2Action action = new ConsultationFax2Action();
            action.setMethod("cancel");
            assertThat(action.execute()).isEqualTo("cancel");
            verify(securityInfoManager, never()).hasPrivilege(any(), eq("_fax"), any(), any());
        }
    }

    @Test
    void shouldRejectConflictingReqIdAlias_inConsultationFax2Action() throws Exception {
        String prevFaxEnabled = CarlosProperties.getInstance().getProperty("consultation_fax_enabled");
        CarlosProperties.getInstance().setProperty("consultation_fax_enabled", "true");
        try {
            stubAuthorizedFaxAccess(42, 100);
            MockHttpServletRequest req = authenticatedRequest("POST", "/encounter/oscarConsultationRequest/ConsultationFormFax");
            req.setParameter("reqId", "999");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
                struts.when(ServletActionContext::getRequest).thenReturn(req);
                struts.when(ServletActionContext::getResponse).thenReturn(resp);

                ConsultationFax2Action action = new ConsultationFax2Action();
                action.setDemographicNo("42");
                action.setRequestId("100");
                assertThatThrownBy(action::execute)
                        .isInstanceOf(SecurityException.class)
                        .hasMessageContaining("conflicting consultation request");
            }
        } finally {
            restoreProperty("consultation_fax_enabled", prevFaxEnabled);
        }
    }

    @Test
    void shouldAbortEntireBatchOnMalformedCopyToJson_inSubmissionService() {
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrfaxAccount("4165550100")));
        ConsultationFaxSubmissionService service = buildFaxSubmissionService();

        MockHttpServletRequest req = authenticatedRequest("POST", "/fax");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ConsultationFaxSubmissionService.SubmissionInput input = new ConsultationFaxSubmissionService.SubmissionInput(
                100, 42, "Dr. FAKE", "4165550199", "FAKE Clinic", "4165550100", "4165550100",
                "note", "consultRequest", new String[] {"not valid json"}, false);

        String result = service.submit(loggedInInfo(req), req, resp, input);
        assertThat(result).isEqualTo(ActionSupport.ERROR);
        assertThat(req.getAttribute("errorMessage")).isNotNull();
        verify(faxManager, never()).persistAndLogConsultationFaxJobs(any(), anyList(), anyInt());
    }

    @Test
    void shouldEnterCorrectionPreview_whenPrimaryFaxNumberRefused() {
        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrfaxAccount("4165550100")));
        ConsultationFaxSubmissionService service = buildFaxSubmissionService();

        MockHttpServletRequest req = authenticatedRequest("POST", "/fax");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ConsultationFaxSubmissionService.SubmissionInput input = new ConsultationFaxSubmissionService.SubmissionInput(
                100, 42, "Dr. FAKE", "123", "FAKE Clinic", "4165550100", "4165550100",
                "note", "otherType", null, false);

        String result = service.submit(loggedInInfo(req), req, resp, input);
        assertThat(result).isEqualTo("preview");
        assertThat(req.getAttribute("phoneFaxError")).isNotNull();
        assertThat(req.getAttribute("transactionType")).isEqualTo("CONSULTATION");
        assertThat(req.getAttribute("faxCorrection")).isNotNull();
    }

    @Test
    void shouldReturn503FaxUncertainAndPreserveAttemptFiles_whenCommitThrowsRuntimeException(@TempDir Path docDir)
            throws Exception {
        Path promotedPdf = docDir.resolve("promoted-consult.pdf");
        writeMinimalPdf(promotedPdf);

        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrfaxAccount("4165550100")));
        when(clinicDao.getClinic()).thenReturn(new Clinic());
        when(documentAttachmentManager.renderConsultationFormWithAttachments(any(), any()))
                .thenReturn(promotedPdf);
        when(nioFileManager.promoteApplicationTempFile(promotedPdf)).thenReturn(promotedPdf);
        when(nioFileManager.getOscarDocument(promotedPdf)).thenReturn(promotedPdf);
        doThrow(new RuntimeException("DB commit ack lost"))
                .when(faxManager).persistAndLogConsultationFaxJobs(any(), anyList(), eq(100));

        ConsultationFaxSubmissionService service = buildFaxSubmissionService();
        MockHttpServletRequest req = authenticatedRequest("POST", "/fax");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ConsultationFaxSubmissionService.SubmissionInput input = new ConsultationFaxSubmissionService.SubmissionInput(
                100, 42, "Dr. FAKE", "416-555-0199", "FAKE Clinic", "4165550100", "4165550100",
                "note", "otherType", null, false);

        String result = service.submit(loggedInInfo(req), req, resp, input);
        assertThat(result).isEqualTo("faxUncertain");
        assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(Files.exists(promotedPdf)).isTrue();
    }

    @Test
    void shouldCleanUnreferencedFilesAndIsolateLegacyAuditFailure_whenCommitSucceeds(@TempDir Path docDir)
            throws Exception {
        Path basePdf = docDir.resolve("base-consult.pdf");
        Path coveredPdf = docDir.resolve("covered-consult.pdf");
        writeMinimalPdf(basePdf);
        writeMinimalPdf(coveredPdf);

        when(faxConfigDao.findAll(null, null)).thenReturn(List.of(activeSrfaxAccount("4165550100")));
        when(clinicDao.getClinic()).thenReturn(new Clinic());
        when(documentAttachmentManager.renderConsultationFormWithAttachments(any(), any())).thenReturn(basePdf);
        when(nioFileManager.promoteApplicationTempFile(basePdf)).thenReturn(basePdf);
        when(faxManager.addCoverPage(any(), eq("Cover memo"), any(), any(), eq(basePdf))).thenReturn(coveredPdf);
        when(nioFileManager.getOscarDocument(basePdf)).thenReturn(basePdf);
        when(nioFileManager.getOscarDocument(coveredPdf)).thenReturn(coveredPdf);
        logActionMock.when(() -> LogAction.addLog(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("audit table locked"));

        ConsultationFaxSubmissionService service = buildFaxSubmissionService();
        MockHttpServletRequest req = authenticatedRequest("POST", "/fax");
        req.setParameter("note", "Cover memo");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        ConsultationFaxSubmissionService.SubmissionInput input = new ConsultationFaxSubmissionService.SubmissionInput(
                100, 42, "Dr. FAKE", "416-555-0199", "FAKE Clinic", "4165550100", "4165550100",
                "fallback", "otherType", null, true);

        String result = service.submit(loggedInInfo(req), req, resp, input);
        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(req.getAttribute("faxSuccessful")).isEqualTo(true);
        assertThat(Files.exists(basePdf)).isFalse();
        assertThat(Files.exists(coveredPdf)).isTrue();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<FaxJob>> jobsCaptor = ArgumentCaptor.forClass(List.class);
        verify(faxManager).persistAndLogConsultationFaxJobs(any(), jobsCaptor.capture(), eq(100));
        assertThat(jobsCaptor.getValue()).hasSize(1);
        assertThat(jobsCaptor.getValue().get(0).getFile_name()).isEqualTo("covered-consult.pdf");
        assertThat(jobsCaptor.getValue().get(0).getStatus()).isEqualTo(FaxJob.STATUS.WAITING);
        assertThat(jobsCaptor.getValue().get(0).getDirection()).isEqualTo(FaxJob.Direction.OUT);
    }

    @Test
    void shouldReturnErrorOnMissingRequestIdAndSecurityExceptionOnUnauthorizedPatient_inPrintAction()
            throws Exception {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);

        MockHttpServletRequest badReq = authenticatedRequest("GET", "/printPdf2");
        badReq.setParameter("reqId", "not-a-number");
        MockHttpServletResponse badResp = new MockHttpServletResponse();
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(badReq);
            struts.when(ServletActionContext::getResponse).thenReturn(badResp);
            assertThat(new ConsultationPacketPrint2Action().execute()).isEqualTo(ActionSupport.ERROR);
            assertThat(badReq.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        }

        ConsultationRequest stored = new ConsultationRequest();
        stored.setDemographicId(77);
        when(consultationRequestDao.find(50)).thenReturn(stored);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(77)))
                .thenReturn(false);

        MockHttpServletRequest deniedReq = authenticatedRequest("GET", "/printPdf2");
        deniedReq.setParameter("reqId", "50");
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(deniedReq);
            struts.when(ServletActionContext::getResponse).thenReturn(new MockHttpServletResponse());
            assertThatThrownBy(() -> new ConsultationPacketPrint2Action().execute())
                    .isInstanceOf(SecurityException.class);
        }
    }

    @Test
    void shouldFailClosedBeforeWritingHeaders_whenConcatSkipsAnyPart() throws Exception {
        when(attachmentOwnershipService.retainOwned(any(), eq(42), any(), any()))
                .thenAnswer(inv -> List.of());
        when(consultationManager.getAttachedEForms("50")).thenReturn(List.of());
        when(consultationManager.getAttachedHRMDocuments(any(), eq("42"), eq("50")))
                .thenReturn(new ArrayList<>());
        when(consultationManager.getAttachedForms(any(), eq(50), eq(42))).thenReturn(List.of());
        when(consultationManager.getAttachedDocumentsByType(any(), eq(50), any())).thenReturn(List.of());

        ConsultationPacketAssemblerService failingConcatService = new ConsultationPacketAssemblerService(
                consultationManager, attachmentOwnershipService, faxManager, nioFileManager) {
            @Override
            protected List<LabResultData> listAttachedLabs(LoggedInInfo info, String demo, String reqId) {
                return List.of();
            }

            @Override
            protected void renderConsultationLetter(
                    LoggedInInfo info, HttpServletRequest request, ByteArrayOutputStream buffer)
                    throws org.openpdf.text.DocumentException {
                writeMinimalPdfToStream(buffer);
            }

            @Override
            protected int concatParts(List<Object> parts, ByteArrayOutputStream combinedPdf) {
                return 1; // Simulate skipped corrupt part
            }
        };

        MockHttpServletRequest req = authenticatedRequest("GET", "/printPdf2");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        try (MockedStatic<EDocUtil> edoc = mockStatic(EDocUtil.class)) {
            edoc.when(() -> EDocUtil.listDocs(any(), eq("42"), eq("50"), eq(EDocUtil.ATTACHED)))
                    .thenReturn(new ArrayList<EDoc>());

            String result = failingConcatService.assembleAndStream(loggedInInfo(req), req, resp, 50, 42);
            assertThat(result).isEqualTo(ActionSupport.ERROR);
            assertThat(req.getAttribute("printError")).isEqualTo(Boolean.TRUE);
            assertThat(resp.getContentType()).isNull();
            assertThat(resp.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldStreamCombinedPdfInline_whenPacketAssemblySucceeds() throws Exception {
        when(attachmentOwnershipService.retainOwned(any(), eq(42), any(), any()))
                .thenAnswer(inv -> List.of());
        when(consultationManager.getAttachedEForms("50")).thenReturn(List.of());
        when(consultationManager.getAttachedHRMDocuments(any(), eq("42"), eq("50")))
                .thenReturn(new ArrayList<>());
        when(consultationManager.getAttachedForms(any(), eq(50), eq(42))).thenReturn(List.of());
        when(consultationManager.getAttachedDocumentsByType(any(), eq(50), any())).thenReturn(List.of());

        ConsultationPacketAssemblerService service = new ConsultationPacketAssemblerService(
                consultationManager, attachmentOwnershipService, faxManager, nioFileManager) {
            @Override
            protected List<LabResultData> listAttachedLabs(LoggedInInfo info, String demo, String reqId) {
                return List.of();
            }

            @Override
            protected void renderConsultationLetter(
                    LoggedInInfo info, HttpServletRequest request, ByteArrayOutputStream buffer)
                    throws org.openpdf.text.DocumentException {
                writeMinimalPdfToStream(buffer);
            }
        };

        MockHttpServletRequest req = authenticatedRequest("GET", "/printPdf2");
        MockHttpServletResponse resp = new MockHttpServletResponse();
        try (MockedStatic<EDocUtil> edoc = mockStatic(EDocUtil.class)) {
            edoc.when(() -> EDocUtil.listDocs(any(), eq("42"), eq("50"), eq(EDocUtil.ATTACHED)))
                    .thenReturn(new ArrayList<EDoc>());

            String result = service.assembleAndStream(loggedInInfo(req), req, resp, 50, 42);
            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getContentType()).isEqualTo("application/pdf");
            assertThat(resp.getHeader("Content-Disposition"))
                    .startsWith("inline; filename=\"combinedPDF-")
                    .endsWith(".pdf\"");
            assertThat(resp.getContentAsByteArray()).isNotEmpty();
        }
    }

    private ConsultationFaxSubmissionService buildFaxSubmissionService() {
        return new ConsultationFaxSubmissionService(
                faxConfigDao, faxManager, clinicDao, documentAttachmentManager,
                nioFileManager, consultationManager);
    }

    private void stubAuthorizedFaxAccess(int demographicNo, int reqId) {
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq(SecurityInfoManager.READ), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_fax"), eq(SecurityInfoManager.WRITE), isNull()))
                .thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(demographicNo)))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(
                any(LoggedInInfo.class), eq("_con"), eq(SecurityInfoManager.WRITE), eq(String.valueOf(demographicNo))))
                .thenReturn(true);
        ConsultationRequest consultation = new ConsultationRequest();
        consultation.setDemographicId(demographicNo);
        when(consultationRequestDao.find(reqId)).thenReturn(consultation);
    }

    private static FaxConfig activeSrfaxAccount(String faxNumber) {
        FaxConfig cfg = new FaxConfig();
        cfg.setActive(true);
        cfg.setFaxNumber(faxNumber);
        cfg.setFaxUser("fake-fax-user");
        cfg.setProviderType(FaxConfig.ProviderType.SRFAX);
        return cfg;
    }

    private static void writeMinimalPdf(Path path) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeMinimalPdfToStream(out);
        Files.write(path, out.toByteArray());
    }

    private static void writeMinimalPdfToStream(ByteArrayOutputStream out)
            throws org.openpdf.text.DocumentException {
        Document doc = new Document();
        PdfWriter.getInstance(doc, out);
        doc.open();
        doc.add(new Paragraph("FAKE Consultation Packet"));
        doc.close();
    }

    private static MockHttpServletRequest authenticatedRequest(String method, String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, uri);
        MockHttpSession session = new MockHttpSession();
        LoggedInInfo info = new LoggedInInfo();
        Provider provider = mock(Provider.class);
        when(provider.getProviderNo()).thenReturn("999998");
        info.setLoggedInProvider(provider);
        info.setLoggedInSecurity(mock(Security.class));
        session.setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", info);
        request.setSession(session);
        return request;
    }

    private static LoggedInInfo loggedInInfo(MockHttpServletRequest request) {
        return LoggedInInfo.getLoggedInInfoFromSession(request);
    }

    private static void restoreProperty(String key, String previousValue) {
        if (previousValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previousValue);
        }
    }
}
