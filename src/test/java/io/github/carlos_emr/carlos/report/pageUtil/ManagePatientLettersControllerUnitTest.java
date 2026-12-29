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
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateDto;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link ManagePatientLettersController}: authorization, HTML vocabulary parsing,
 * trial printing, problem reporting, and stored file-name sanitization.
 */
@DisplayName("ManagePatientLettersController")
@Tag("unit")
@Tag("report")
class ManagePatientLettersControllerUnitTest extends CarlosUnitTestBase {

    private static final String MINIMAL_HTML = "<!DOCTYPE html><html><body><p>Hello ${today}</p></body></html>";

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private SecurityInfoManager securityInfoManager;
    private ReportLettersDao reportLettersDao;
    private PatientLetterTokenLoader tokenLoader;
    private PatientLetterPdfService pdfService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private File uploadTemp;

    @BeforeEach
    void setUp() throws Exception {
        securityInfoManager = mock(SecurityInfoManager.class);
        reportLettersDao = mock(ReportLettersDao.class);
        tokenLoader = mock(PatientLetterTokenLoader.class);
        pdfService = mock(PatientLetterPdfService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(tokenLoader.knownTokens()).thenReturn(Set.of("today"));
        when(pdfService.preview(any(PatientLetterTemplateDto.class)))
                .thenReturn("%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ReportLettersDao.class, reportLettersDao);
        registerMock(LogLettersDao.class, mock(LogLettersDao.class));
        registerMock(PatientLetterTokenLoader.class, tokenLoader);
        registerMock(PatientLetterPdfService.class, pdfService);

        request = new MockHttpServletRequest("POST", "/carlos/report/ManageLetters");
        request.getSession().setAttribute("user", "999998");
        request.addParameter("reportName", "FAKE reminder letter");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.reporting"), eq("w"), isNull()))
                .thenReturn(true);

        uploadTemp = File.createTempFile("upload_", ".tmp");
        Files.writeString(uploadTemp.toPath(), MINIMAL_HTML, StandardCharsets.UTF_8);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (uploadTemp != null) {
            Files.deleteIfExists(uploadTemp.toPath());
        }
    }

    private UploadedFile upload(String inputName, String originalName) {
        UploadedFile upload = mock(UploadedFile.class);
        when(upload.isFile()).thenReturn(true);
        when(upload.getInputName()).thenReturn(inputName);
        when(upload.getOriginalName()).thenReturn(originalName);
        when(upload.getContentType()).thenReturn("text/html");
        when(upload.getContent()).thenReturn(uploadTemp);
        when(upload.getAbsolutePath()).thenReturn(uploadTemp.getAbsolutePath());
        return upload;
    }

    private static byte[] fixture(String relativePath) throws IOException {
        try (var stream = ManagePatientLettersControllerUnitTest.class
                .getResourceAsStream("/patient-letter-templates/" + relativePath)) {
            assertThat(stream).as("fixture %s", relativePath).isNotNull();
            return stream.readAllBytes();
        }
    }

    @Test
    void shouldThrowSecurityException_whenCallerHasOnlyReportRights() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.reporting"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                .thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("w"), isNull()))
                .thenReturn(true);

        var action = newController(ManagePatientLettersController.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(PatientLetterTemplateAccess.DENIED_MESSAGE);
        verifyNoInteractions(reportLettersDao, pdfService);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStoreCanonicalHtml_whenTemplateIsAccepted() throws Exception {
        byte[] uploadBytes = fixture("accepted/export-noise.html");
        Files.write(uploadTemp.toPath(), uploadBytes);
        String expectedCanonical = new PatientLetterTemplateParser(Set.of("today")).parse(uploadBytes).canonicalHtml();

        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "Clinic Letter.html")));

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        ArgumentCaptor<ReportLetters> saved = ArgumentCaptor.forClass(ReportLetters.class);
        verify(reportLettersDao).persist(saved.capture());
        assertThat(saved.getValue().getFileName()).isEqualTo("Clinic_Letter.html");
        assertThat(new String(saved.getValue().getReportFile(), StandardCharsets.UTF_8))
                .isEqualTo(expectedCanonical);
        verify(pdfService).preview(any(PatientLetterTemplateDto.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRefuseUpload_whenTemplateContainsAScript() throws Exception {
        Files.write(uploadTemp.toPath(), fixture("refused/script.html"));

        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "bad-script.html")));

        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        List<Problem> problems = (List<Problem>) request.getAttribute("letterUploadProblems");
        assertThat(problems).containsExactly(new Problem(Reason.UNSUPPORTED_ELEMENT, "script"));
        verify(reportLettersDao, never()).persist(any());
        verifyNoInteractions(pdfService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRefuseUpload_whenTrialPrintFails() throws Exception {
        when(pdfService.preview(any(PatientLetterTemplateDto.class)))
                .thenThrow(new PatientLetterRenderException(PatientLetterRenderException.Reason.NOT_PRINTABLE));

        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));

        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        List<Problem> problems = (List<Problem>) request.getAttribute("letterUploadProblems");
        assertThat(problems).containsExactly(new Problem(Reason.CANNOT_PRINT, ""));
        verify(reportLettersDao, never()).persist(any());
    }

    @Test
    void shouldAnswerServiceUnavailable_whenTrialPrintIsBusy() throws Exception {
        when(pdfService.preview(any(PatientLetterTemplateDto.class)))
                .thenThrow(new PatientLetterRenderException(PatientLetterRenderException.Reason.BUSY));

        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));

        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        verify(reportLettersDao, never()).persist(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRefuseUpload_whenFileExceedsOneMebibyte() throws Exception {
        byte[] tooBig = ("<!DOCTYPE html><html><body><p>" + "a".repeat(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES)
                + "</p></body></html>").getBytes(StandardCharsets.UTF_8);
        assertThat(tooBig.length).isGreaterThan(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES);
        Files.write(uploadTemp.toPath(), tooBig);

        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "large.html")));

        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        List<Problem> problems = (List<Problem>) request.getAttribute("letterUploadProblems");
        assertThat(problems).containsExactly(new Problem(Reason.TOO_LARGE, ""));
        verify(reportLettersDao, never()).persist(any());
    }

    @Test
    void shouldShowLocalizedValidationFailure_whenUploadContentIsRejected() {
        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "valid.html")));
        UploadedFile rejected = mock(UploadedFile.class);
        when(rejected.getInputName()).thenReturn("reportFile");
        // Not a file of the upload directory.
        when(rejected.getContent()).thenReturn(new File("pom.xml"));

        action.withUploadedFiles(List.of(rejected));

        assertThat(action.getReportFile()).isNull();
        assertThat(action.getReportFileFileName()).isNull();
        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        verifyNoInteractions(reportLettersDao);
        verify(rejected, never()).getOriginalName();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1_048_577})
    @DisplayName("should reject empty or oversized uploads before persisting")
    void shouldRejectInvalidUploadSize_beforeCompilingOrPersisting(int size) throws Exception {
        try (var file = new java.io.RandomAccessFile(uploadTemp, "rw")) {
            file.setLength(size);
        }
        var action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));
        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        verifyNoInteractions(reportLettersDao);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "legacy/java-expression.jrxml",
            "legacy/pre-jr7-dtd.jrxml"
    })
    @SuppressWarnings("unchecked")
    void shouldRefuseUpload_whenFileIsAJasperTemplate(String fixturePath) throws Exception {
        System.clearProperty("carlos.test.letter.marker");
        try {
            Files.write(uploadTemp.toPath(), fixture(fixturePath));
            var action = newController(ManagePatientLettersController.class);
            action.withUploadedFiles(List.of(upload("reportFile", "legacy.jrxml")));

            assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
            List<Problem> problems = (List<Problem>) request.getAttribute("letterUploadProblems");
            assertThat(problems).containsExactly(new Problem(Reason.LEGACY_FORMAT, ""));
            verifyNoInteractions(reportLettersDao, pdfService);
            assertThat(System.getProperty("carlos.test.letter.marker")).isNull();
        } finally {
            System.clearProperty("carlos.test.letter.marker");
        }
    }

    @Nested
    @DisplayName("upload")
    class Upload {

        @Test
        @DisplayName("should bind only the reportFile input")
        void shouldIgnoreOtherInputs_whenBindingUploads() {
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.withUploadedFiles(List.of(upload("somethingElse", "other.html")));

            assertThat(action.getReportFile()).isNull();
            assertThat(action.getReportFileFileName()).isNull();
            assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
            verifyNoInteractions(reportLettersDao);
        }

        @Test
        @DisplayName("should reject GET with 405 before saving anything")
        void shouldReturn405_whenMethodIsGet() {
            request.setMethod("GET");
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));

            assertThat(action.execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            verifyNoInteractions(reportLettersDao);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldShowFailure_whenUploadedContentIsNotHtml() throws Exception {
        Files.writeString(uploadTemp.toPath(), "not XML");
        ManagePatientLettersController action = newController(ManagePatientLettersController.class);
        action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));
        assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("letterUploadFailed")).isEqualTo(Boolean.TRUE);
        List<Problem> problems = (List<Problem>) request.getAttribute("letterUploadProblems");
        assertThat(problems).containsExactly(new Problem(Reason.NOT_HTML, ""));
        verifyNoInteractions(reportLettersDao);
    }

    @Test
    void shouldRejectInvalidName_beforeSavingTemplate() {
        for (String name : new String[]{"", " ", "x".repeat(256)}) {
            request.setParameter("reportName", name);
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.withUploadedFiles(List.of(upload("reportFile", "letter.html")));
            assertThat(action.execute()).isEqualTo(PageSupport.INPUT);
            assertThat(response.getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(reportLettersDao);
    }

    @Nested
    @DisplayName("stored file name")
    class StoredFileName {

        @ParameterizedTest(name = "[{index}] {0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "Flu Reminder.html|Flu_Reminder.html",
                "Flu Reminder.jrxml|Flu_Reminder.html",
                "C:\\fakepath\\letter.htm|letter.html",
                "../../etc/passwd|passwd.html",
                "shell.jsp|letter-template.html",
                ".hidden|letter-template.html",
                "'  '|letter-template.html"
        })
        @DisplayName("should reduce the client name to a safe basename ending .html")
        void shouldSanitizeFileName_forUntrustedInput(String original, String expected) {
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.setReportFileFileName(original);

            assertThat(action.resolveStoredFileName()).isEqualTo(expected);
        }

        @Test
        @DisplayName("should drop quotes and line breaks that could split the download header")
        void shouldStripHeaderBreakingCharacters_fromFileName() {
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.setReportFileFileName("a\"b\r\nSet-Cookie: x.html");

            String stored = action.resolveStoredFileName();

            assertThat(stored).doesNotContain("\"", "\r", "\n", ":", " ").endsWith(".html");
        }

        @Test
        @DisplayName("should fall back when the browser sent no file name")
        void shouldUseFallback_whenFileNameMissing() {
            assertThat(newController(ManagePatientLettersController.class).resolveStoredFileName())
                    .isEqualTo(ManagePatientLettersController.FALLBACK_FILE_NAME);
        }

        @Test
        @DisplayName("should cap the name at the column width and keep the .html extension")
        void shouldTruncateFileName_toColumnWidth() {
            ManagePatientLettersController action = newController(ManagePatientLettersController.class);
            action.setReportFileFileName("a".repeat(300) + ".html");

            String stored = action.resolveStoredFileName();

            assertThat(stored).hasSize(255).endsWith(".html");
        }
    }
}
