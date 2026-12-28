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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.ConsultDocs;
import io.github.carlos_emr.carlos.commn.model.ConsultationRequest;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.documentManager.AttachmentOwnershipService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.ConsultationManager;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Unit tests for {@link ConsultationPrintPacket2Action} and {@link ConsultationPacketAssemblerService}.
 *
 * @since 2026-12-19
 */
@Tag("unit")
@DisplayName("ConsultationPrintPacket2Action clean-room unit tests")
class ConsultationPrintPacket2ActionUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private ConsultationRequestDao consultationRequestDao;
    private ConsultationManager consultationManager;
    private AttachmentOwnershipService attachmentOwnershipService;
    private FaxManager faxManager;
    private ConsultationPrintPacket2Action action;

    @BeforeEach
    void setUpDependencies() {
        securityInfoManager = createAndRegisterMock(SecurityInfoManager.class);
        consultationRequestDao = createAndRegisterMock(ConsultationRequestDao.class);
        consultationManager = createAndRegisterMock(ConsultationManager.class);
        attachmentOwnershipService = createAndRegisterMock(AttachmentOwnershipService.class);
        faxManager = createAndRegisterMock(FaxManager.class);
        // CommonLabResultData looks these up once, when its class is loaded.
        createAndRegisterMock(PatientLabRoutingDao.class);
        createAndRegisterMock(ProviderLabRoutingDao.class);
        createAndRegisterMock(QueueDocumentLinkDao.class);

        ConsultationPacketAssemblerService service = new ConsultationPacketAssemblerService(
                securityInfoManager,
                consultationRequestDao,
                consultationManager,
                attachmentOwnershipService,
                faxManager);
        action = new ConsultationPrintPacket2Action(securityInfoManager, service);
    }

    @Test
    void shouldTreatBlankReqIdParameterAsAbsent_soServerAttributeIsPreserved() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setAttribute("reqId", "77");
        req.setParameter("reqId", "   ");

        assertThat(ConsultationPacketAssemblerService.resolveRequestId(req)).isEqualTo("77");
    }

    @Test
    void shouldCoerceHrmIdFromNumbersAndAsciiDigits_andRejectMalformedOrOverflowingValues() throws Exception {
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(Integer.valueOf(42))).isEqualTo(42);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(Long.valueOf(123L))).isEqualTo(123);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(BigInteger.valueOf(99))).isEqualTo(99);
        assertThat(ConsultationPacketAssemblerService.coerceHrmId(" 456 ")).isEqualTo(456);

        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId(null))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("-5"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("9999999999999"))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId(12.5d))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> ConsultationPacketAssemblerService.coerceHrmId("abc"))
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldThrowSecurityException_whenPatientScopedAccessDeniedAfterSingleLookup() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setParameter("reqId", "55");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        ConsultationRequest cr = new ConsultationRequest();
        cr.setDemographicId(800);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(consultationRequestDao.find(Integer.valueOf(55))).thenReturn(cr);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(800)))
                .thenReturn(false);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);
            verify(consultationRequestDao, times(1)).find(Integer.valueOf(55));
        }
    }

    @Test
    void shouldReturnErrorWithPrintErrorAttribute_whenConsultationRequestNotFound() {
        MockHttpServletRequest req = authenticatedRequest();
        req.setParameter("reqId", "404");
        MockHttpServletResponse resp = new MockHttpServletResponse();

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), isNull()))
                .thenReturn(true);
        when(consultationRequestDao.find(Integer.valueOf(404))).thenReturn(null);

        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class)) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            assertThat(action.execute()).isEqualTo(ActionSupport.ERROR);
            assertThat(req.getAttribute("printError")).isEqualTo(Boolean.TRUE);
        }
    }

    @Test
    void shouldNameTheDocumentAndItsFormat_whenAnAttachedImageIsJpeg2000(@TempDir Path docDir) throws Exception {
        Files.write(docDir.resolve("scan.jp2"), HexFormat.of().parseHex("0000000C6A5020200D0A870A"));
        EDoc scan = mock(EDoc.class);
        when(scan.getFileName()).thenReturn("scan.jp2");
        when(scan.getDescription()).thenReturn("FAKE old scan");
        when(scan.isPrintable()).thenReturn(true);
        when(scan.isImage()).thenReturn(true);
        MockHttpServletRequest req = authenticatedRequest();

        assertThat(printWithDocuments(req, new MockHttpServletResponse(), docDir, List.of(scan))).isEqualTo(ActionSupport.ERROR);
        assertThat(req.getAttribute("errorMessage")).asString().contains("\"FAKE old scan\"", "JPEG 2000");
    }

    /** The document is deleted, or still there but of a type that cannot be printed; the eForm no longer exists. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPrintANoticePage_whenAnAttachedDocumentAndEFormAreLeftOut(boolean unprintable, @TempDir Path docDir) throws Exception {
        when(consultationManager.getAttachedDocumentsByType(any(), eq(55), eq(ConsultDocs.DOCTYPE_DOC)))
                .thenReturn(List.of(new ConsultDocs(55, 12, ConsultDocs.DOCTYPE_DOC, "999998")));
        when(consultationManager.getAttachedDocumentsByType(any(), eq(55), eq(ConsultDocs.DOCTYPE_EFORM)))
                .thenReturn(List.of(new ConsultDocs(55, 22, ConsultDocs.DOCTYPE_EFORM, "999998")));
        EDoc recording = mock(EDoc.class);
        when(recording.getDocId()).thenReturn("12");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(printWithDocuments(authenticatedRequest(), response, docDir, unprintable ? List.of(recording) : List.of()))
                .isEqualTo(ActionSupport.NONE);

        try (PDDocument packet = Loader.loadPDF(response.getContentAsByteArray())) {
            assertThat(packet.getNumberOfPages()).isEqualTo(2);
            assertThat(new PDFTextStripper().getText(packet).replaceAll("\\s+", " ")).contains("Attachments not included",
                    "An attached document is unavailable or cannot be printed, and has not been included.",
                    "An attached eForm is unavailable and has not been included.");
        }
    }

    /** Prints consultation 55 of patient 800 with a one-page letter and these attached documents. */
    private String printWithDocuments(MockHttpServletRequest req, MockHttpServletResponse resp, Path docDir, List<EDoc> documents)
            throws Exception {
        req.setParameter("reqId", "55");
        ConsultationRequest cr = new ConsultationRequest();
        cr.setDemographicId(800);
        when(consultationRequestDao.find(Integer.valueOf(55))).thenReturn(cr);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(800))).thenReturn(true);
        when(attachmentOwnershipService.retainOwned(any(), any(), any(), any())).thenAnswer(call -> call.getArgument(2));
        String previous = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", docDir.toString());
        try (MockedStatic<ServletActionContext> struts = mockStatic(ServletActionContext.class);
             MockedStatic<EDocUtil> stored = mockStatic(EDocUtil.class);
             MockedConstruction<CommonLabResultData> labs = mockConstruction(CommonLabResultData.class);
             MockedConstruction<ConsultationPDFCreator> letter = mockConstruction(ConsultationPDFCreator.class,
                     (creator, built) -> doAnswer(call -> {
                         try (PDDocument page = new PDDocument()) {
                             page.addPage(new PDPage());
                             page.save((OutputStream) built.arguments().get(1));
                         }
                         return null;
                     }).when(creator).printPdf(any(LoggedInInfo.class)))) {
            struts.when(ServletActionContext::getRequest).thenReturn(req);
            struts.when(ServletActionContext::getResponse).thenReturn(resp);
            stored.when(() -> EDocUtil.listDocs(any(), eq("800"), eq("55"), eq(EDocUtil.ATTACHED))).thenReturn(new ArrayList<>(documents));
            return action.execute();
        } finally {
            if (previous == null) CarlosProperties.getInstance().remove("DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previous);
        }
    }

    private static MockHttpServletRequest authenticatedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/encounter/oscarConsultationRequest/printPdf2");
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
