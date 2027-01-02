/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.ResourceBundle;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentLink;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.eform.util.EFormRendererRequestAuthorization;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.webserv.rest.conversion.OtnEconsultConverter;
import io.github.carlos_emr.carlos.webserv.rest.to.model.OtnEconsult;

/** How a stored document reaches the browser: whole, as the picture of a page, and what is said if it cannot be sent. */
@DisplayName("The display of a stored document")
@Tag("unit")
@Tag("documentManager")
class DocumentDisplayControllerUnitTest extends StoredDocumentReadTestBase {

    private MockHttpServletRequest sent;

    // --- which document -----------------------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage"})
    void shouldSayThatThereIsNoSuchDocument_whenItWasDeleted(String address) throws Exception {
        fileUnder(42, 10);
        letTheUserReadDocumentsOf(10);

        MockHttpServletResponse answer = get(address, "method", "display", "doc_no", "42", "page", "1");

        assertThat(answer.getStatus()).isEqualTo(404);
        assertThat(answer.getHeader("Cache-Control")).contains("no-store");
        verify(documents).getDocument("42");
        verify(rights).isAllowedAccessToPatientRecord(any(), anyInt());
        verifyNoInteractions(pictures);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage"})
    void shouldRefuseARequest_withoutTheNumberOfADocument(String address) throws Exception {
        assertThat(get(address, "method", "display", "page", "1").getStatus()).isEqualTo(400);
        assertThat(get(address, "method", "display", "page", "1", "doc_no", "").getStatus()).isEqualTo(400);
        assertThat(get(address, "method", "display", "page", "1", "doc_no", "42a").getStatus()).isEqualTo(400);
        verifyNoInteractions(documents, pictures);
    }

    /** Only this one operation keeps the address that other programs have. */
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "viewDocPage", "refileDocumentAjax", "Display"})
    void shouldFindNothing_forAnotherOperationAtTheAddressForOtherPrograms(String method) throws Exception {
        MockHttpServletResponse answer = method == null ? get("ManageDocument", "doc_no", "42")
                : get("ManageDocument", "doc_no", "42", "method", method);

        assertThat(answer.getStatus()).isEqualTo(404);
        verifyNoInteractions(documents);
    }

    @Test
    void shouldShowTheDocument_atTheAddressForOtherPrograms() throws Exception {
        assertThat(get("ManageDocument", "doc_no", "42", "method", "display").getForwardedUrl())
                .isEqualTo("/documentManager/ManageDocumentDisplay");
    }

    // --- the log -----------------------------------------------------------------------------------------------------

    /** The inbox asks the log who has read a document, so one view is one entry with the patient whose document it is. */
    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage"})
    void shouldEnterOneViewUnderThePatient_whenADocumentIsShown(String address) throws Exception {
        Document document = storePdf();
        when(pictures.ofStoredDocument(document, 1, 96)).thenReturn(Optional.of(new byte[] {9}));

        MockHttpServletResponse answer =
                get(address, "method", "display", "doc_no", "42", "page", "1", "curPage", "1", "demoNo", "11");

        assertThat(answer.getStatus()).isEqualTo(200);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42", "127.0.0.1", "10"));
        logActionMock.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentDisplay", "ManageDocumentViewPage", "ManageDocumentShowPage"})
    void shouldEnterOneViewWithoutPatient_whenTheDocumentBelongsToAProvider(String address) throws Exception {
        Document document = storePdf();
        when(owners.findByDocumentNoAndModule(42, "demographic")).thenReturn(List.of());
        when(owners.getCtrlDocument(42)).thenReturn(link("provider", 999998, 42));
        when(pictures.ofStoredDocument(document, 1, 96)).thenReturn(Optional.of(new byte[] {9}));

        assertThat(get(address, "doc_no", "42", "page", "1").getStatus()).isEqualTo(200);

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42", "127.0.0.1"));
        logActionMock.verifyNoMoreInteractions();
    }

    // --- pages -------------------------------------------------------------------------------------------------------

    @Test
    void shouldSendAPageAsPictureToSave_whenTheInboxShowsIt() throws Exception {
        Document document = storePdf();
        when(pictures.ofStoredDocument(document, 2, 96)).thenReturn(Optional.of(new byte[] {2}));

        MockHttpServletResponse answer = get("ManageDocumentViewPage", "doc_no", "42", "curPage", "2");

        assertThat(answer.getContentType()).startsWith("image/png");
        assertThat(answer.getContentAsByteArray()).containsExactly(2);
        assertThat(answer.getHeader("Content-Disposition")).startsWith("attachment;").contains("stored.pdf_2.png");
    }

    @ParameterizedTest
    @CsvSource({"96,96", "144,144", "192,192", "97,96", "100000,96", "wide,96", "'',96", ",96"})
    void shouldDrawAPageInAnAllowedSize_whateverTheRequestSays(String dpi, int drawn) throws Exception {
        Document document = storePdf();
        when(pictures.ofStoredDocument(document, 3, drawn)).thenReturn(Optional.of(new byte[] {3}));

        MockHttpServletResponse answer = dpi == null ? get("ManageDocumentShowPage", "doc_no", "42", "page", "3")
                : get("ManageDocumentShowPage", "doc_no", "42", "page", "3", "dpi", dpi);

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("image/png");
        assertThat(answer.getContentAsByteArray()).containsExactly(3);
    }

    @ParameterizedTest
    @CsvSource({"ManageDocumentViewPage,curPage", "ManageDocumentShowPage,page"})
    void shouldSayWhatIsWrong_whenThereIsNoSuchPage(String address, String parameter) throws Exception {
        Document document = storePdf();
        when(pictures.ofStoredDocument(document, 7, 96)).thenReturn(Optional.empty());

        MockHttpServletResponse missing = get(address, "doc_no", "42", parameter, "7");
        assertThat(missing.getStatus()).isEqualTo(404);
        assertThat(missing.getHeader("Content-Disposition")).isNull();
        assertThat(get(address, "doc_no", "42", parameter, "seven").getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ManageDocumentViewPage", "ManageDocumentShowPage"})
    void shouldAskTheBrowserToWait_whenAllPlacesToDrawAreTaken(String address) throws Exception {
        Document document = storePdf();
        when(pictures.ofStoredDocument(document, 1, 96)).thenThrow(new BoundedPdfTask.BusyException());

        MockHttpServletResponse answer = get(address, "doc_no", "42", "page", "1");

        assertThat(answer.getStatus()).isEqualTo(503);
        assertThat(answer.getHeader("Retry-After")).isEqualTo("1");
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
    }

    @Test
    void shouldSendTheWholeFile_whenAPictureIsAskedForItsPage() throws Exception {
        store("stored.png", "image/png", null, new byte[] {9});

        MockHttpServletResponse answer = get("ManageDocumentViewPage", "doc_no", "42", "curPage", "1");

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("image/png");
        assertThat(answer.getContentAsByteArray()).containsExactly(9);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.READ, LogConst.CON_DOCUMENT, "42", "127.0.0.1", "10"));
        logActionMock.verifyNoMoreInteractions();
        verifyNoInteractions(pictures);
    }

    /** A failure that nobody sees looks like an empty page of the document. */
    @ParameterizedTest
    @CsvSource({"ManageDocumentViewPage,missing.png,image/png", "ManageDocumentDisplay,missing.pdf,application/pdf"})
    void shouldFail_whenTheFileOfADocumentIsMissing(String address, String name, String type) throws Exception {
        store(name, type, "", null);

        MockHttpServletResponse answer = get(address, "method", "display", "doc_no", "42", "curPage", "1");

        assertThat(answer.getStatus()).isEqualTo(500);
        assertThat(answer.getHeader("Content-Disposition")).isNull();
        assertThat(answer.getContentType()).doesNotStartWith(type);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldRefuseDisplay_whenStoredFilenameIsNullOrBlank(String filename) throws Exception {
        store(filename, "application/pdf", null, null);

        assertBlankFilenameRefused(get("ManageDocumentDisplay", "doc_no", "42"));
    }

    @ParameterizedTest
    @CsvSource({",application/pdf", "'',application/pdf", "'   ',application/pdf",
            ",image/png", "'',image/png", "'   ',image/png"})
    void shouldRefuseViewPage_whenStoredFilenameIsNullOrBlank(String filename, String contentType) throws Exception {
        store(filename, contentType, null, null);

        assertBlankFilenameRefused(get("ManageDocumentViewPage", "doc_no", "42", "curPage", "1"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void shouldRefuseShowPage_whenStoredFilenameIsNullOrBlank(String filename) throws Exception {
        store(filename, "application/pdf", null, null);

        assertBlankFilenameRefused(get("ManageDocumentShowPage", "doc_no", "42", "page", "1"));
    }

    @ParameterizedTest
    @CsvSource({"ManageDocumentDisplay,", "ManageDocumentDisplay,''", "ManageDocumentDisplay,'   '",
            "ManageDocumentViewPage,", "ManageDocumentViewPage,''", "ManageDocumentViewPage,'   '"})
    void shouldShowStoredTextInFrame_whenDocumentHasTextWithoutFilename(String address, String filename)
            throws Exception {
        store(filename, "text/html", "<html><body><script>alert(1)</script><p>Body</p></body></html>", null);

        try (PageServletFixture pages = pages(address)) {
            sent = request(pages, address, "doc_no", "42", "curPage", "1");
            assertInFrame(pages.send(sent));
        }
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldRefuseBeforeCheckingFilename_whenUserMayNotOpenPatientRecord() throws Exception {
        fileUnder(42, 10);

        MockHttpServletResponse answer = get("ManageDocumentDisplay", "doc_no", "42");

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getHeader("Cache-Control")).contains("no-store");
        verify(documents, never()).getDocument("42");
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldFail_whenStoredFilenamePointsToDirectory() throws Exception {
        store(".", "application/pdf", null, null);

        MockHttpServletResponse answer = get("ManageDocumentDisplay", "doc_no", "42");

        assertThat(answer.getStatus()).isEqualTo(500);
        assertThat(answer.getHeader("Content-Disposition")).isNull();
        assertThat(answer.getContentType()).doesNotStartWith("application/pdf");
    }

    private void assertBlankFilenameRefused(MockHttpServletResponse answer) throws Exception {
        assertThat(answer.getStatus()).isEqualTo(400);
        assertThat(answer.getHeader("Cache-Control")).contains("no-store");
        assertThat(answer.getHeader("Content-Disposition")).isNull();
        assertThat(answer.getContentAsString()).doesNotContain("FAKE-DESCRIPTION");
        verifyNoInteractions(pictures);
    }

    // --- files -------------------------------------------------------------------------------------------------------

    @Test
    void shouldSendAPdfForTheWindow_whenItIsDisplayed() throws Exception {
        storePdf();

        MockHttpServletResponse answer = display();

        assertThat(answer.getContentType()).startsWith("application/pdf");
        assertThat(answer.getContentAsString()).isEqualTo("%PDF-1.4 synthetic");
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.getHeader("Content-Security-Policy")).isNotEqualTo("sandbox");
        assertThat(answer.getHeader("Content-Disposition")).startsWith("inline;");
    }

    /** Stored under a unique name that still carries the name under which the document came in. */
    @Test
    void shouldGiveTheFileItsOwnName_whenTheStoredOneIsLonger() throws Exception {
        store("20261231235959999~\u7d39\u4ecb\u72b6.pdf", "application/pdf", null, "original".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse answer = display();

        assertThat(answer.getHeader("Content-Disposition")).contains("filename*=UTF-8''%E7%B4%B9%E4%BB%8B%E7%8A%B6.pdf");
        assertThat(answer.getContentAsString()).isEqualTo("original");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"   ", ""})
    void shouldSendAFileAsBytes_withoutType(String type) throws Exception {
        store("blob.bin", type, "", new byte[] {1, 2, 3});

        MockHttpServletResponse answer = display();

        assertThat(answer.getContentType()).startsWith("application/octet-stream");
        assertThat(answer.getContentAsByteArray()).containsExactly(1, 2, 3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"image/svg+xml", "image/svg+xml; charset=UTF-8", "application/xhtml+xml",
            "application/mathml+xml", "application/rdf+xml", "application/atom+xml", "text/xml", "application/xml",
            "text/xsl", "multipart/related", "message/rfc822", "application/html", "text/javascript",
            "application/javascript", "application/ecmascript", "application/x-javascript", "application/x-ecmascript",
            "text/x-javascript", "text/x-ecmascript", "text/ecmascript", "text/jscript", "text/livescript",
            "text/javascript1.0", "TEXT/JavaScript1.5; charset=UTF-8"})
    void shouldLetTheBrowserOnlySaveAFile_whenItCouldRunIt(String type) throws Exception {
        store("payload.svg", type, "", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse answer = display();

        assertThat(answer.getHeader("Content-Security-Policy")).isEqualTo("sandbox");
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.getHeader("Content-Disposition")).startsWith("attachment;");
    }

    @ParameterizedTest
    @ValueSource(strings = {"text/html; charset=UTF-8", "  text/html; charset=UTF-8  "})
    void shouldShowAnHtmlFileInAFrameWithoutScript_whenItIsDisplayed(String type) throws Exception {
        store("note.html", type, "", "<html><body><script>alert(1)</script></body></html>".getBytes(StandardCharsets.UTF_8));

        MockHttpServletResponse answer = display();

        assertInFrame(answer);
        assertThat(answer.getHeader("Content-Disposition")).startsWith("inline;");
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html><head><meta charset=\"iso-8859-1\"></head><body>Ren\u00e9e 37\u00b0C 5\u00b5g</body></html>",
            "<html><body>Ren\u00e9e 37\u00b0C 5\u00b5g</body></html>"})
    void shouldShowTheLettersOfAnOldHtmlFile_withoutStoredCharset(String text) throws Exception {
        store("legacy.html", "text/html", "", text.getBytes(StandardCharsets.ISO_8859_1));

        assertThat(display().getContentAsString()).contains("Ren\u00e9e 37\u00b0C 5\u00b5g").doesNotContain("\uFFFD");
    }

    // --- text in the database ---------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"link,text/html", "legacy.html,text/html", "legacy.html,"})
    void shouldShowStoredHtmlInAFrameWithoutScript_whenItIsDisplayed(String name, String type) throws Exception {
        store(name, type, "<!DOCTYPE html><html><body><script>alert(1)</script><p>Body</p></body></html>", null);

        assertInFrame(display());
    }

    /** An imported eConsult has a note about its import in the place of the text. */
    @Test
    void shouldSendTheFile_whenTheTextOnlySaysWhereItCameFrom() throws Exception {
        OtnEconsult econsult = new OtnEconsult();
        econsult.setContents(new byte[] {1});
        String note = new OtnEconsultConverter().getAsDomainObject(null, econsult).getDocxml();
        assertThat(note).isNotBlank();
        storePdf().setDocxml(note);

        MockHttpServletResponse answer = display();

        assertThat(answer.getContentType()).startsWith("application/pdf");
        assertThat(answer.getContentAsString()).isEqualTo("%PDF-1.4 synthetic");
        assertThat(answer.getHeader("Content-Disposition")).startsWith("inline");
    }

    @Test
    void shouldShowTheText_whenItOnlyBeginsLikeSuchANote() throws Exception {
        storePdf().setDocxml("<otn-import sha256=\"" + "0".repeat(64) + "\"/><p>FAKE note</p>");

        MockHttpServletResponse answer = display();

        assertThat(answer.getContentType()).startsWith("text/html");
        assertThat(answer.getContentAsString()).contains("FAKE note");
    }

    // --- links ------------------------------------------------------------------------------------------------------

    /** A link is stored as a page with a name that ends in {@code link}, behind the time at which it was saved. */
    @ParameterizedTest
    @CsvSource({"true,20261207161206link", "false,20261207161206link", "false,link"})
    void shouldOpenALinkWithoutScript_whenAddLinkHasStoredIt(boolean former, String name) throws Exception {
        String target = "http://example.org/report?id=1&ready=1";
        store(name, "text/html", former ? formerLink(target) : DocumentLink.toRedirectHtml(target), null);

        assertOpens(target);
    }

    @Test
    void shouldOpenTheAddressThatWasTyped_whenAFormerLinkHasTwoSchemes() throws Exception {
        store("20261207161206link", "text/html", formerLink("http://https://example.org/Shared Documents/a.pdf"), null);

        assertOpens("https://example.org/Shared%20Documents/a.pdf");
    }

    private void assertOpens(String target) throws Exception {
        MockHttpServletResponse answer = display();

        assertThat(answer.getHeader("Content-Security-Policy")).isEqualTo(DocumentLink.LINK_REDIRECT_CSP);
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.getContentAsString()).isEqualTo(DocumentLink.toRedirectHtml(target));
        assertThat(sent.getAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE)).isEqualTo(true);
    }

    @ParameterizedTest
    @CsvSource({",en", "fr-CA,fr", "'de-DE,fr;q=0.8',fr", "de-DE,en"})
    void shouldShowTheAddressOfALink_whenItCannotBeOpened(String wanted, String shown) throws Exception {
        store("20261207161206link", "text/html", formerLink("http://exa mple.org/x"), null);

        MockHttpServletResponse answer = display(wanted);

        String notice = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(shown))
                .getString("dms.link.legacyUnopenable");
        assertThat(answer.getContentAsString())
                .contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .contains(SafeEncode.forHtmlAttribute("<p>" + SafeEncode.forHtmlContent(notice) + "</p>"))
                .contains(SafeEncode.forHtmlAttribute("<code>http://exa mple.org/x</code>"))
                .doesNotContain("window.location");
        assertThat(sent.getAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"20261207161206html", "html", "20261207161206link.html", "x20261207161206link", "2026120716link"})
    void shouldNotFollowAPage_whenAddLinkHasNotStoredIt(String name) throws Exception {
        store(name, "text/html", DocumentLink.toRedirectHtml("https://example.org/report"), null);

        assertInFrame(display());
    }

    private static String formerLink(String target) {
        return "<script type=\"text/javascript\" language=\"Javascript\">\nwindow.location='" + target + "'\n</script>";
    }

    // --- helpers ----------------------------------------------------------------------------------------------------

    private void assertInFrame(MockHttpServletResponse answer) throws Exception {
        assertThat(answer.getContentType()).startsWith("text/html");
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(answer.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(answer.getHeader("Content-Security-Policy")).isNull();
        assertThat(answer.getContentAsString()).contains("sandbox=\"allow-same-origin\"", "srcdoc=\"")
                .doesNotContain("<script>alert(1)</script>", "allow-scripts", "allow-forms", "allow-popups",
                        "allow-top-navigation", "allow-modals");
        // The logout of another window must close this one as well, so the page gets the usual scripts.
        assertThat(sent.getAttribute(EFormRendererRequestAuthorization.SKIP_HTML_INJECTION_ATTRIBUTE)).isNull();
    }

    private MockHttpServletResponse display() throws Exception {
        return display(null);
    }

    private MockHttpServletResponse display(String language) throws Exception {
        try (PageServletFixture pages = pages("ManageDocumentDisplay")) {
            sent = request(pages, "ManageDocumentDisplay", "doc_no", "42");
            if (language != null) {
                sent.addHeader("Accept-Language", language);
            }
            return pages.send(sent);
        }
    }

    private Document storePdf() throws Exception {
        return store("stored.pdf", "application/pdf", null, "%PDF-1.4 synthetic".getBytes(StandardCharsets.US_ASCII));
    }

    /** Document 42 of patient 10, which the user may read. */
    private Document store(String name, String type, String text, byte[] file) throws Exception {
        fileUnder(42, 10);
        letTheUserReadDocumentsOf(10);
        Document document = new Document(42);
        document.setDocfilename(name);
        document.setContenttype(type);
        document.setDocxml(text);
        document.setDocdesc("FAKE-DESCRIPTION consult letter");
        when(documents.getDocument("42")).thenReturn(document);
        if (file != null) {
            Files.write(directory.resolve(name), file);
        }
        return document;
    }
}
