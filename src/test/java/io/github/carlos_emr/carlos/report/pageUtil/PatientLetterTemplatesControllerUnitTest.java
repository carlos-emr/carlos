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

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ExtendedModelMap;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.LogLettersDao;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateService.ListedTemplate;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The library of letter templates: a template is stored only in its canonical form and after a trial print, and a stored
 * file leaves it only as an attachment or as a PDF.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplatesController")
@Tag("unit")
@Tag("report")
@Tag("security")
class PatientLetterTemplatesControllerUnitTest {

    private static final String LIBRARY = "report/ManageLetters";
    private static final String LIBRARY_JSP = "/WEB-INF/jsp/report/ManageLetters.jsp";
    private static final String MINIMAL_HTML = "<!DOCTYPE html><html><body><p>Hello ${today}</p></body></html>";
    private static final byte[] PDF = "%PDF-1.4\npreview".getBytes(StandardCharsets.US_ASCII);
    private static final Set<String> TOKENS = Set.of("clinic_name", "clinic_addressLineFull", "clinic_phone", "today",
            "first_last_name", "addressline", "patient_nameF", "next_appt_date", "doctor");

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportLettersDao rows = mock(ReportLettersDao.class);
    private final PatientLetterTokenLoader placeholders = mock(PatientLetterTokenLoader.class);
    private final PatientLetterPdfService pdfs = mock(PatientLetterPdfService.class);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final ExtendedModelMap model = new ExtendedModelMap();
    private final PatientLetterTemplatesController controller = new PatientLetterTemplatesController(
            new PatientLetterTemplateService(rows, mock(LogLettersDao.class), placeholders), pdfs);
    private MockHttpServletResponse response = new MockHttpServletResponse();
    private MockHttpServletRequest request;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() throws Exception {
        pages = PageServletFixture.with(rights, PatientLetterTemplatesController.class, () -> controller);
        when(rights.hasPrivilege(any(), eq("_admin.reporting"), eq("w"), any())).thenReturn(true);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(placeholders.knownTokens()).thenReturn(TOKENS);
        when(pdfs.preview(any())).thenReturn(PDF);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"list", "upload", "download", "downloadStarter", "preview", "delete"})
    void shouldNeedTheRightToManageTemplates_forEachAddress(String handler) {
        DeclaredRights.assertNeeds(controller, handler, "w", "_admin.reporting", "_admin");
    }

    @ParameterizedTest
    @CsvSource({"GET,ViewManageLetters", "POST,ManageLetters", "GET,DownloadLetter", "GET,DownloadStarterLetter",
            "GET,PreviewLetter", "POST,DeleteLetter"})
    void shouldRefuse_whoeverOnlyHasTheRightToReports(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.reporting"), eq("w"), any())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_report"), any(), any())).thenReturn(true);

        assertThat(send(method, address, "reportID", "7").getStatus()).isEqualTo(403);
        verifyNoInteractions(rows, pdfs);
    }

    @ParameterizedTest
    @CsvSource({"GET,ManageLetters,POST", "HEAD,ManageLetters,POST", "GET,DeleteLetter,POST", "HEAD,DeleteLetter,POST",
            "POST,PreviewLetter,'GET, HEAD'", "DELETE,PreviewLetter,'GET, HEAD'"})
    void shouldReturn405_beforeAnythingIsRead(String method, String address, String allowed) throws Exception {
        assertThat(send(method, address, "reportID", "7").getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo(allowed);
        verifyNoInteractions(rows, pdfs);
    }

    @Test
    void shouldListTemplatesAndPlaceholders_inOrder() throws Exception {
        List<ReportLetters> stored = List.of(row(7, MINIMAL_HTML), row(8, "<jasperReport/>"));
        when(rows.findCurrent()).thenReturn(stored);

        assertThat(send("GET", "ViewManageLetters").getForwardedUrl()).isEqualTo(LIBRARY_JSP);

        assertThat(request.getAttribute("letterTokens")).isEqualTo(TOKENS.stream().sorted().toList());
        assertThat(request.getAttribute("letterTemplates")).asInstanceOf(InstanceOfAssertFactories.list(ListedTemplate.class))
                .extracting(ListedTemplate::id, ListedTemplate::usable)
                .containsExactly(tuple(7, true), tuple(8, false));
    }

    @Test
    void shouldStoreCanonicalHtml_whenTemplateIsAccepted() throws Exception {
        byte[] sent = fixture("accepted/export-noise.html");
        String canonical = new PatientLetterTemplateParser(TOKENS).parse(sent).canonicalHtml();

        assertThat(upload(" FAKE reminder ", file("Clinic Letter.html", sent))).isEqualTo("report/GenerateLetters");

        ArgumentCaptor<ReportLetters> saved = ArgumentCaptor.forClass(ReportLetters.class);
        verify(rows).persist(saved.capture());
        assertThat(saved.getValue().getFileName()).isEqualTo("Clinic_Letter.html");
        assertThat(saved.getValue().getReportName()).isEqualTo("FAKE reminder");
        assertThat(saved.getValue().getProviderNo()).isEqualTo("999998");
        assertThat(saved.getValue().getArchive()).isEqualTo("0");
        assertThat(new String(saved.getValue().getReportFile(), StandardCharsets.UTF_8)).isEqualTo(canonical);
        verify(pdfs).preview(any());
        assertThat(model).containsKey("letterTemplates").doesNotContainKey("letterUploadFailed");
    }

    @ParameterizedTest
    @CsvSource({"refused/script.html,UNSUPPORTED_ELEMENT,script", "legacy/java-expression.jrxml,LEGACY_FORMAT,''",
            "legacy/pre-jr7-dtd.jrxml,LEGACY_FORMAT,''"})
    void shouldRefuseUpload_whenTheTemplateHoldsMoreThanALetterMay(String fixture, Reason reason, String detail)
            throws Exception {
        System.clearProperty("carlos.test.letter.marker");
        try {
            assertRefused(upload("FAKE", file("letter.html", fixture(fixture))), 400, new Problem(reason, detail));

            verifyNoInteractions(pdfs);
            assertThat(System.getProperty("carlos.test.letter.marker")).isNull();
        } finally {
            System.clearProperty("carlos.test.letter.marker");
        }
    }

    @Test
    void shouldRefuseUpload_whenTheFileIsNoTemplate() throws Exception {
        assertRefused(upload("FAKE", file("letter.html", "not XML".getBytes(StandardCharsets.UTF_8))), 400,
                new Problem(Reason.NOT_HTML, ""));
        assertRefused(upload("FAKE", file("letter.html", new byte[0])), 400, new Problem(Reason.NOT_HTML, ""));
    }

    @Test
    void shouldRefuseUpload_whenFileExceedsOneMebibyte() throws Exception {
        String tooLarge = MINIMAL_HTML.replace("Hello", "a".repeat(PatientLetterTemplateParser.MAX_TEMPLATE_BYTES));

        assertRefused(upload("FAKE", file("large.html", tooLarge.getBytes(StandardCharsets.UTF_8))), 400,
                new Problem(Reason.TOO_LARGE, ""));
    }

    @Test
    void shouldRefuseUpload_whenTrialPrintFails() throws Exception {
        when(pdfs.preview(any()))
                .thenThrow(new PatientLetterRenderException(PatientLetterRenderException.Reason.NOT_PRINTABLE));

        assertRefused(upload("FAKE", minimal()), 400, new Problem(Reason.CANNOT_PRINT, ""));
    }

    @Test
    void shouldAnswerServiceUnavailable_whenTrialPrintIsBusy() throws Exception {
        when(pdfs.preview(any())).thenThrow(new PatientLetterRenderException(PatientLetterRenderException.Reason.BUSY));

        assertRefused(upload("FAKE", minimal()), 503);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " "})
    void shouldRefuseUpload_withoutAName(String name) throws Exception {
        assertRefused(upload(name, minimal()), 400);
        verifyNoInteractions(pdfs);
    }

    @Test
    void shouldRefuseUpload_withoutAFileOrWithATooLongName() throws Exception {
        assertRefused(upload("FAKE", null), 400);
        assertRefused(upload("x".repeat(256), minimal()), 400);
        verifyNoInteractions(pdfs);
    }

    @Test
    void shouldRefuseUpload_whenItsFileCannotBeRead() throws Exception {
        MockMultipartFile broken = new MockMultipartFile("reportFile", "letter.html", "text/html", new byte[]{1}) {
            @Override
            public InputStream getInputStream() throws IOException {
                throw new IOException("FAKE disk failure");
            }
        };

        assertRefused(upload("FAKE", broken), 500);
        verifyNoInteractions(pdfs);
    }

    @Test
    void shouldSayThatNothingWasStored_whenTheDatabaseFails() throws Exception {
        doThrow(new IllegalStateException("FAKE database failure")).when(rows).persist(any());

        assertThat(upload("FAKE", minimal())).isEqualTo(LIBRARY);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(model).containsEntry("letterUploadFailed", true);
    }

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', value = {
            "Flu Reminder.html|Flu_Reminder.html",
            "Flu Reminder.jrxml|Flu_Reminder.html",
            "C:\\fakepath\\letter.htm|letter.html",
            "../../etc/passwd|passwd.html",
            "shell.jsp|letter-template.html",
            ".hidden|letter-template.html",
            "'  '|letter-template.html",
            "|letter-template.html"
    })
    void shouldReduceTheSentName_toASafeOneWithTheExtension(String sent, String expected) {
        assertThat(PatientLetterTemplatesController.storedFileName(sent)).isEqualTo(expected);
    }

    @Test
    void shouldStripHeaderBreakingCharacters_fromFileName() {
        assertThat(PatientLetterTemplatesController.storedFileName("a\"b\r\nSet-Cookie: x.html"))
                .doesNotContain("\"", "\r", "\n", ":", " ").endsWith(".html");
    }

    @Test
    void shouldTruncateFileName_toColumnWidth() {
        assertThat(PatientLetterTemplatesController.storedFileName("a".repeat(300) + ".html"))
                .hasSize(255).endsWith("a.html");
    }

    @ParameterizedTest
    @ValueSource(strings = {"DownloadLetter", "PreviewLetter"})
    void shouldAnswerWithoutAFile_whenTheNumberNamesNoTemplate(String address) throws Exception {
        for (String malformed : new String[]{"", "0", "-5", "abc", "1 OR 1=1", "99999999999"}) {
            assertThat(send("GET", address, "reportID", malformed).getStatus()).as(malformed).isEqualTo(400);
        }
        assertThat(send("GET", address).getStatus()).isEqualTo(400);
        verifyNoInteractions(rows);

        assertThat(send("GET", address, "reportID", "7").getStatus()).isEqualTo(404);
        ReportLetters archived = row(7, MINIMAL_HTML);
        archived.setArchive("1");
        ReportLetters withoutFile = row(9, MINIMAL_HTML);
        withoutFile.setReportFile(null);
        assertThat(send("GET", address, "reportID", "7").getStatus()).isEqualTo(404);
        assertThat(send("GET", address, "reportID", "9").getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(pdfs);
    }

    /** Only the number stands in the name of the download, never a text that somebody typed. */
    @ParameterizedTest
    @CsvSource({"<jasperReport name='FAKE'/>,letter-template-7.jrxml",
            "<!DOCTYPE html><html><body><p>${retired_token}</p></body></html>,letter-template-7.html"})
    void shouldSendTheStoredFile_asAnAttachmentNamedByItsFormat(String stored, String name) throws Exception {
        row(7, stored).setFileName("attacker\"header\r\ninjected.html");

        assertThat(send("GET", "DownloadLetter", "reportID", "7").getStatus()).isEqualTo(200);

        assertAttachment(name);
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(stored);
    }

    @Test
    void shouldSendStarterTemplate_fromItsOwnAddress() throws Exception {
        assertThat(send("GET", "DownloadLetter", "starter", "true", "reportID", "7").getStatus()).isEqualTo(400);

        assertThat(send("GET", "DownloadStarterLetter").getStatus()).isEqualTo(200);

        assertAttachment("letter-template-starter.html");
        assertThat(new PatientLetterTemplateParser(TOKENS).accepts(response.getContentAsByteArray())).isTrue();
        verifyNoInteractions(rows);
    }

    @Test
    void shouldSendPdf_forUsableTemplate() throws Exception {
        row(7, MINIMAL_HTML);

        assertThat(send("GET", "PreviewLetter", "reportID", "7").getStatus()).isEqualTo(200);

        assertThat(response.getContentType()).isEqualTo("application/pdf;charset=UTF-8");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("inline; filename=\"letter-preview.pdf\"");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsByteArray()).isEqualTo(PDF);
    }

    @Test
    void shouldSendConflict_whenStoredTemplateIsNotAccepted() throws Exception {
        row(7, new String(fixture("legacy/java-expression.jrxml"), StandardCharsets.UTF_8));

        assertThat(send("GET", "PreviewLetter", "reportID", "7").getStatus()).isEqualTo(409);
        verifyNoInteractions(pdfs);
    }

    @ParameterizedTest
    @CsvSource({"BUSY,503", "NOT_PRINTABLE,500"})
    void shouldNameTheReason_whenThePreviewFails(PatientLetterRenderException.Reason reason, int status) throws Exception {
        row(7, MINIMAL_HTML);
        when(pdfs.preview(any())).thenThrow(new PatientLetterRenderException(reason));

        assertThat(send("GET", "PreviewLetter", "reportID", "7").getStatus()).isEqualTo(status);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldArchiveTemplate_whenPosted() throws Exception {
        ReportLetters stored = row(7, MINIMAL_HTML);

        assertThat(send("POST", "DeleteLetter", "reportID", "7").getForwardedUrl()).isEqualTo(LIBRARY_JSP);

        assertThat(stored.getArchive()).isEqualTo("1");
        verify(rows).merge(stored);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(request.getAttribute("letterDeleteFailed")).isNull();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "abc", "0", "-3", "7 OR 1=1", "99999999999"})
    void shouldShowFailure_whenTemplateNumberIsMalformed(String number) throws Exception {
        assertDeleteFailed(number, 400);
        verify(rows, never()).find(anyInt());
    }

    @Test
    void shouldShowFailure_whenTemplateIsUnknown() throws Exception {
        assertDeleteFailed("7", 404);
        verify(rows, never()).merge(any());
    }

    @Test
    void shouldShowFailure_whenArchiveIsNotSaved() throws Exception {
        ReportLetters stored = row(7, MINIMAL_HTML);
        doThrow(new IllegalStateException("FAKE database failure")).when(rows).merge(stored);

        assertDeleteFailed("7", 500);
    }

    private void assertDeleteFailed(String number, int status) throws Exception {
        String[] fields = number == null ? new String[0] : new String[]{"reportID", number};
        assertThat(send("POST", "DeleteLetter", fields).getForwardedUrl()).isEqualTo(LIBRARY_JSP);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(request.getAttribute("letterDeleteFailed")).isEqualTo(true);
        assertThat(request.getAttribute("letterTokens")).isNotNull();
    }

    private void assertRefused(String page, int status, Problem... problems) {
        assertThat(page).isEqualTo(LIBRARY);
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(model).containsEntry("letterUploadFailed", true).containsEntry("letterUploadProblems", List.of(problems))
                .containsKeys("letterTokens", "letterTemplates");
        verify(rows, never()).persist(any());
    }

    private void assertAttachment(String name) {
        assertThat(response.getContentType()).isEqualTo("application/octet-stream;charset=UTF-8");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"" + name + "\"");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox; default-src 'none'");
    }

    private String upload(String name, MockMultipartFile file) throws IOException {
        response = new MockHttpServletResponse();
        return controller.upload(name, file, user, new org.springframework.mock.web.MockHttpServletRequest(),
                model, response);
    }

    private static MockMultipartFile minimal() {
        return file("letter.html", MINIMAL_HTML.getBytes(StandardCharsets.UTF_8));
    }

    private static MockMultipartFile file(String name, byte[] content) {
        return new MockMultipartFile("reportFile", name, "text/html", content);
    }

    private ReportLetters row(int id, String file) {
        ReportLetters row = new ReportLetters();
        row.setId(id);
        row.setArchive("0");
        row.setReportFile(file.getBytes(StandardCharsets.UTF_8));
        when(rows.find(id)).thenReturn(row);
        return row;
    }

    private static byte[] fixture(String path) throws IOException {
        try (var stream = PatientLetterTemplatesControllerUnitTest.class
                .getResourceAsStream("/patient-letter-templates/" + path)) {
            assertThat(stream).as("fixture %s", path).isNotNull();
            return stream.readAllBytes();
        }
    }

    private MockHttpServletResponse send(String method, String address, String... fields) throws Exception {
        request = pages.signedIn(method, "/report/" + address);
        for (int i = 0; i < fields.length; i += 2) {
            request.addParameter(fields[i], fields[i + 1]);
        }
        response = pages.send(request);
        return response;
    }
}
