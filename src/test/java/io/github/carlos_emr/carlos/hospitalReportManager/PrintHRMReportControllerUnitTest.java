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
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("PrintHRMReportController")
@Tag("unit")
@Tag("hrm")
@Isolated
class PrintHRMReportControllerUnitTest extends CarlosUnitTestBase {

    private static final byte[] PDF_BYTES = {
            '%', 'P', 'D', 'F', '-', '1', '.', '4', 0x0A,
            '%', 'C', 'A', 'R', 'L', 'O', 'S', ' ', 't', 'e', 's', 't', ' ',
            'H', 'R', 'M', ' ', 'P', 'D', 'F', 0x0A
    };

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private DemographicDao demographicDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private LoggedInInfo loggedInInfo;
    private String previousDocumentDir;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void registerActionDependencies() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();

        securityInfoManager = mock(SecurityInfoManager.class);
        demographicDao = mock(DemographicDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        loggedInInfo = mock(LoggedInInfo.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(DemographicDao.class, demographicDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);

        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_hrm"), eq("r"), isNull()))
                .thenReturn(true);
        // The staged reports are filed to patients 1 and 2, whom this provider may read. A test of
        // a locked patient takes one of these answers away.
        for (int patient : new int[] {1, 2}) {
            permitPatient(patient);
        }

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
    }

    @AfterEach
    void closeStaticMocks() {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should return none when HRM PDF is streamed")
    void shouldReturnNone_whenHrmPdfIsStreamed() throws Exception {
        stageSingleHrmReport();
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            String result = newController(PrintHRMReportController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("attachment; filename=\"HRMReport_")
                    .doesNotContain("Stone")
                    .doesNotContain("Pat");
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
        }
    }

    @Test
    @DisplayName("should return none when response stream cannot be opened")
    void shouldReturnNone_whenResponseStreamCannotBeOpened() throws Exception {
        stageSingleHrmReport();
        HttpServletResponse failingResponse = mock(HttpServletResponse.class);
        when(failingResponse.isCommitted()).thenReturn(false);
        doThrow(new IOException("stream unavailable")).when(failingResponse).getOutputStream();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(failingResponse);

        String result;
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class)) {
            result = newController(PrintHRMReportController.class).execute();
        }

        assertThat(result).isEqualTo(PageSupport.NONE);
        verify(failingResponse).resetBuffer();
        verify(failingResponse).setContentType("text/html;charset=UTF-8");
        verify(failingResponse).sendError(500, "Unable to generate HRM PDF");
    }

    @Test
    @DisplayName("should refuse a report filed to a patient the provider is locked out of, before any header or file")
    void shouldRefuseBeforeAnyOutput_whenPatientIsLocked() {
        stageSingleHrmReport();
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 1)).thenReturn(false);

        try (MockedConstruction<HRMPDFCreator> creators = mockConstruction(HRMPDFCreator.class)) {
            assertThatThrownBy(() -> newController(PrintHRMReportController.class).execute())
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required patient read access");

            assertThat(creators.constructed()).isEmpty();
        }
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(tempDir).isEmptyDirectory();
    }

    @Test
    @DisplayName("should refuse the whole packet when one of several reports is filed to a locked patient")
    void shouldRefuseWholePacket_whenOneReportIsFiledToLockedPatient() {
        request.setParameter("hrmReportId", "101", "102");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(101)).thenReturn(List.of(hrmMapping(1)));
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(102)).thenReturn(List.of(hrmMapping(2)));
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "2")).thenReturn(false);

        try (MockedConstruction<HRMPDFCreator> creators = mockConstruction(HRMPDFCreator.class)) {
            assertThatThrownBy(() -> newController(PrintHRMReportController.class).execute()).isInstanceOf(SecurityException.class);

            assertThat(creators.constructed()).isEmpty();
        }
        assertThat(response.getContentType()).isNull();
        assertThat(tempDir).isEmptyDirectory();
    }

    @Test
    @DisplayName("should print a report filed to no patient on the module right alone")
    void shouldPrint_whenReportIsFiledToNoPatient() throws Exception {
        request.addParameter("hrmReportId", "103");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(103)).thenReturn(List.of());
        try (MockedConstruction<HRMPDFCreator> creators = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            assertThat(newController(PrintHRMReportController.class).execute()).isEqualTo(PageSupport.NONE);

            assertThat(creators.constructed()).hasSize(1);
            assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
        }
        verify(securityInfoManager, org.mockito.Mockito.never()).isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(103));
    }

    @Test
    @DisplayName("should record each printed report with its patient before the PDF is sent")
    void shouldRecordEachReportWithItsPatient_beforeThePdfIsSent() throws Exception {
        request.setParameter("hrmReportId", "101", "102", "103");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(101)).thenReturn(List.of(hrmMapping(1)));
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(102)).thenReturn(List.of(hrmMapping(2)));
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(103)).thenReturn(List.of());

        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, "print", "hrm", "101", "1", null));
                        logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, "print", "hrm", "102", "2", null));
                        logActionMock.verify(() -> LogAction.addLogStrict(loggedInInfo, "print", "hrm", "103", null, null));
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            newController(PrintHRMReportController.class).execute();

            logActionMock.verifyNoMoreInteractions();
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).startsWith(PDF_BYTES);
    }

    @Test
    @DisplayName("should send no report when the print cannot be recorded")
    void shouldSendNoReport_whenThePrintCannotBeRecorded() throws Exception {
        stageSingleHrmReport();
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            logActionMock.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), any(), any(), any(), any(), any()))
                    .thenThrow(new IllegalStateException("audit unavailable"));

            newController(PrintHRMReportController.class).execute();

            concatPdfMock.verifyNoInteractions();
        }
        assertThat(response.getStatus()).isEqualTo(500);
    }

    @Test
    @DisplayName("should reject request when HRM report id is invalid")
    void shouldRejectRequest_whenHrmReportIdIsInvalid() throws Exception {
        request.setParameter("hrmReportId", "101", "../patient-name");

        String result = newController(PrintHRMReportController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Invalid HRM report id");
    }

    @Test
    @DisplayName("should reject request when HRM report id is missing")
    void shouldRejectRequest_whenHrmReportIdIsMissing() throws Exception {
        String result = newController(PrintHRMReportController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("Missing HRM report id");
        assertThat(response.getContentType()).isNull();
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @Test
    @DisplayName("should reject missing document directory before creating temp files")
    void shouldRejectMissingDocumentDirectory_beforeCreatingTempFiles() {
        Path missingDir = tempDir.resolve("missing-document-dir");

        assertThatThrownBy(() -> PrintHRMReportController.validatedDocumentDirectory(missingDir.toString()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not an existing directory");
    }

    @Test
    @DisplayName("should reject blank document directory before creating temp files")
    void shouldRejectBlankDocumentDirectory_beforeCreatingTempFiles() {
        assertThatThrownBy(() -> PrintHRMReportController.validatedDocumentDirectory(" "))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not configured");
    }

    @Test
    @DisplayName("should reject invalid document directory path before creating temp files")
    void shouldRejectInvalidDocumentDirectoryPath_beforeCreatingTempFiles() {
        assertThatThrownBy(() -> PrintHRMReportController.validatedDocumentDirectory("bad\u0000path"))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not a valid path");
    }

    @Test
    @DisplayName("should reject file configured as document directory before creating temp files")
    void shouldRejectFileConfiguredAsDocumentDirectory_beforeCreatingTempFiles() throws IOException {
        Path notDirectory = Files.createFile(tempDir.resolve("document-dir-file"));

        assertThatThrownBy(() -> PrintHRMReportController.validatedDocumentDirectory(notDirectory.toString()))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not an existing directory");
    }

    @Test
    @DisplayName("should return normalized absolute document directory")
    void shouldReturnNormalizedAbsoluteDocumentDirectory_whenDirectoryExists() throws IOException {
        Path configuredDirectory = Files.createDirectory(tempDir.resolve("document-dir"));

        assertThat(PrintHRMReportController.validatedDocumentDirectory(configuredDirectory.toString()))
                .isEqualTo(configuredDirectory.toAbsolutePath().normalize());
    }

    @Test
    @DisplayName("should delete all temp files when multiple HRM reports are streamed")
    void shouldDeleteAllTempFiles_whenMultipleHrmReportsAreStreamed() throws Exception {
        request.addParameter("hrmReportId", "101", "102");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(101)).thenReturn(List.of(hrmMapping(1)));
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(102)).thenReturn(List.of(hrmMapping(2)));
        when(demographicDao.getDemographicById(1)).thenReturn(demographic("Alpha", "One"));
        when(demographicDao.getDemographicById(2)).thenReturn(demographic("Beta", "Two"));

        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenAnswer(invocation -> {
                        ((OutputStream) invocation.getArgument(1)).write(PDF_BYTES);
                        return null;
                    });

            String result = newController(PrintHRMReportController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
        }

        try (Stream<Path> files = Files.list(tempDir)) {
            assertThat(files.toList()).isEmpty();
        }
    }

    @Test
    @DisplayName("should send error when PDF merge throws runtime exception")
    void shouldSendError_whenPdfMergeThrowsRuntimeException() throws Exception {
        stageSingleHrmReport();
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenThrow(new RuntimeException("merge failed"));

            String result = newController(PrintHRMReportController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate HRM PDF");
        }
    }

    @Test
    @DisplayName("should send the existing error response when an HRM report cannot be converted to PDF")
    void shouldSendExistingError_whenPrintPdfThrowsPdfGenerationException() throws Exception {
        stageSingleHrmReport();
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class,
                (creator, context) -> doThrow(new PDFGenerationException("HTML HRM report could not be converted to PDF"))
                        .when(creator).printPdf());
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class)) {

            String result = newController(PrintHRMReportController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getErrorMessage()).isEqualTo("Unable to generate HRM PDF");
            concatPdfMock.verifyNoInteractions();
        }

        try (Stream<Path> files = Files.list(tempDir)) {
            assertThat(files.toList()).as("the temporary file of the failed report is deleted").isEmpty();
        }
    }

    @Test
    @DisplayName("should ask for the download instead when the attachment is a type that cannot be printed")
    void shouldAskForTheDownload_whenAttachmentTypeCannotBePrinted() throws Exception {
        stageSingleHrmReport();
        HRMDocument stored = new HRMDocument();
        stored.setReportFile("FAKE-rich-text.xml");
        HRMDocumentDao documents = mock(HRMDocumentDao.class);
        when(documents.findById(101)).thenReturn(List.of(stored));
        registerMock(HRMDocumentDao.class, documents);
        HRMReport report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getFileExtension()).thenReturn(".rtf");
        when(report.getBinaryContent()).thenReturn("{\\rtf1 FAKE report}".getBytes(StandardCharsets.US_ASCII));

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class);
                LogCapture capture = LogCapture.forLogger(PrintHRMReportController.class)) {
            parser.when(() -> HRMReportParser.parseReport(loggedInInfo, "FAKE-rich-text.xml")).thenReturn(report);

            assertThat(newController(PrintHRMReportController.class).execute()).isEqualTo(PageSupport.NONE);

            assertThat(response.getStatus()).isEqualTo(422);
            assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("hrm.print.attachmentNotPrintable");
            assertThat(response.getContentType()).startsWith("text/html");
            assertThat(response.getHeader("Content-Disposition")).isEqualTo("inline");
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(capture.events()).noneMatch(event -> event.getLevel().isMoreSpecificThan(Level.ERROR));
        }
        assertThat(tempDir).isEmptyDirectory();
    }

    @Test
    @DisplayName("should log committed response when PDF merge fails after commit")
    void shouldLogCommittedResponse_whenPdfMergeFailsAfterCommit() throws Exception {
        stageSingleHrmReport();
        CommittedMockHttpServletResponse committedResponse = new CommittedMockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(committedResponse);

        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> concatPdfMock = mockStatic(ConcatPDF.class);
                LogCapture capture = LogCapture.forLogger(PrintHRMReportController.class)) {
            concatPdfMock.when(() -> ConcatPDF.concatRequired(any(ArrayList.class), any(OutputStream.class)))
                    .thenThrow(new RuntimeException("merge failed after commit"));

            String result = newController(PrintHRMReportController.class).execute();

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("after response commit")
                        .contains("responseCommitted=true");
            });
        }
    }

    @Test
    @DisplayName("should show no page at the print address, because every answer is written directly")
    void shouldShowNoPage_atThePrintAddress() {
        PageRoutes.Route print = PageRoutes.of("/hospitalReportManager/PrintHRMReport");

        assertThat(print.controllerType()).isEqualTo(PrintHRMReportController.class);
        assertThat(print.outcomes()).isEmpty();
    }

    private HRMDocumentToDemographic hrmMapping(int demographicNo) {
        HRMDocumentToDemographic mapping = new HRMDocumentToDemographic();
        mapping.setDemographicNo(demographicNo);
        return mapping;
    }

    private Demographic demographic(String lastName, String firstName) {
        Demographic demographic = new Demographic();
        demographic.setLastName(lastName);
        demographic.setFirstName(firstName);
        return demographic;
    }

    private void permitPatient(int patient) {
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", Integer.toString(patient))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", Integer.toString(patient))).thenReturn(true);
    }

    private void stageSingleHrmReport() {
        request.addParameter("hrmReportId", "101");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(101)).thenReturn(List.of(hrmMapping(1)));
        when(demographicDao.getDemographicById(1)).thenReturn(demographic("Alpha", "One"));
    }

    private static class CommittedMockHttpServletResponse extends MockHttpServletResponse {
        @Override
        public boolean isCommitted() {
            return true;
        }
    }
}
