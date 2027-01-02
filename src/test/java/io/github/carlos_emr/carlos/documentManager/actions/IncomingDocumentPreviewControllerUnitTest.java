/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.documentManager.DocumentPagePictureService;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/** What the page for incoming documents shows in its frame. */
@DisplayName("The preview of an incoming document")
@Tag("unit")
@Tag("documentManager")
class IncomingDocumentPreviewControllerUnitTest {

    private static final String WHOLE = "ManageDocumentDisplayIncoming";
    private static final String PAGE_AS_PDF = "ManageDocumentViewIncomingPagePdf";
    private static final String PAGE_AS_IMAGE = "ManageDocumentViewIncomingPageImage";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final DocumentPagePictureService pictures = mock(DocumentPagePictureService.class);
    private final IncomingDocumentPreviewController controller = new IncomingDocumentPreviewController(pictures, rights);

    @TempDir
    private Path incoming;
    private Path queue;
    private String directoryBefore;
    private String contextPath = PageServletFixture.CONTEXT_PATH;

    @BeforeEach
    void openQueue() throws Exception {
        directoryBefore = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", incoming.toString());
        queue = Files.createDirectories(incoming.resolve("1/Fax"));
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(true);
    }

    @AfterEach
    void restoreDirectory() {
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("INCOMINGDOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directoryBefore);
        }
    }

    // --- who may see it, and what a request must say ----------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {"display", "viewPageAsPdf", "viewPageAsImage"})
    void shouldNeedTheRightToReadDocuments_forEveryPreview(String handler) {
        DeclaredRights.assertNeeds(controller, handler, SecurityInfoManager.READ, "_edoc");
    }

    @ParameterizedTest
    @ValueSource(strings = {WHOLE, PAGE_AS_PDF, PAGE_AS_IMAGE})
    void shouldNotLookForTheFile_whenTheUserMayNotUseTheQueue(String address) throws Exception {
        Files.createDirectories(incoming.resolve("2/Fax"));
        Files.writeString(incoming.resolve("2/Fax/private.pdf"), "%PDF-1.4 FAKE private");

        MockHttpServletResponse answer = get(address, "2", "Fax", "private.pdf", "1");

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getContentAsString()).doesNotContain("FAKE private");
        verify(rights).hasPrivilege(any(), eq("_queue.2"), eq("r"), isNull());
        verifyNoInteractions(pictures);
    }

    @ParameterizedTest
    @CsvSource({"1,Fax,..,403", "1,Fax,../scan.pdf,403", "1,Fax,.hidden.pdf,403", "1,Fax,'a\\scan.pdf',403",
            "1,Fax,,400", "1,,scan.pdf,400", ",Fax,scan.pdf,400", "1,../Fax,scan.pdf,400", "1,Other,scan.pdf,400",
            "../1,Fax,scan.pdf,403"})
    void shouldRefuseARequest_thatNamesNoFileOfAQueue(String queueId, String folder, String name, int status)
            throws Exception {
        Files.writeString(queue.resolve("scan.pdf"), "%PDF-1.4 FAKE private");

        for (String address : new String[] {WHOLE, PAGE_AS_PDF, PAGE_AS_IMAGE}) {
            MockHttpServletResponse answer = get(address, queueId, folder, name, "1");
            assertThat(answer.getStatus()).as(address).isEqualTo(status);
            assertThat(answer.getContentAsString()).as(address).doesNotContain("FAKE private");
        }
        verifyNoInteractions(pictures);
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE_AS_PDF, PAGE_AS_IMAGE})
    void shouldRefuseARequest_whenThePageIsNoNumber(String address) throws Exception {
        assertThat(get(address, "1", "Fax", "scan.pdf", "one").getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {WHOLE, PAGE_AS_PDF, PAGE_AS_IMAGE})
    void shouldNotFollowALink_whenItLeadsOutOfTheQueues(String address, @TempDir Path elsewhere) throws Exception {
        String name = address.equals(PAGE_AS_IMAGE) ? "scan.png" : "scan.pdf";
        Files.writeString(elsewhere.resolve("other-patient"), "FAKE private");
        Files.createSymbolicLink(queue.resolve(name), elsewhere.resolve("other-patient"));

        MockHttpServletResponse answer = get(address, "1", "Fax", name, "1");

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getContentAsString()).doesNotContain("FAKE private");
    }

    // --- what is sent -----------------------------------------------------------------------------------------------

    @Test
    void shouldSendTheWholePdf_whenItIsPrinted() throws Exception {
        String name = "scan\"; evil=1.pdf";
        Files.write(queue.resolve(name), "%PDF-1.4\n".getBytes(StandardCharsets.US_ASCII));

        MockHttpServletResponse answer = get(WHOLE, "1", "Fax", name, null);

        assertThat(answer.getContentType()).startsWith("application/pdf");
        assertThat(answer.getContentAsString()).isEqualTo("%PDF-1.4\n");
        assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
        ContentDisposition disposition = ContentDisposition.parse(answer.getHeader("Content-Disposition"));
        assertThat(disposition.isInline()).isTrue();
        assertThat(disposition.getFilename()).doesNotContain("\"").doesNotContain(";");
    }

    @ParameterizedTest
    @CsvSource({"scan.png,image/png", "scan.JPG,image/jpeg", "scan.jpeg,image/jpeg", "scan.gif,image/gif"})
    void shouldSendAPictureAsItIs_forEachType(String name, String type) throws Exception {
        Files.write(queue.resolve(name), new byte[] {7, 8, 9});

        MockHttpServletResponse answer = get(PAGE_AS_IMAGE, "1", "Fax", name, "1");

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith(type);
        assertThat(answer.getContentAsByteArray()).containsExactly(7, 8, 9);
        verifyNoInteractions(pictures);
    }

    @Test
    void shouldSendThePictureOfAPage_whenTheDocumentIsAPdf() throws Exception {
        Path pdf = storePdf();
        when(pictures.ofIncomingDocument(pdf.toFile(), 2)).thenReturn(Optional.of(new byte[] {4, 5, 6}));
        when(pictures.ofIncomingDocument(pdf.toFile(), 3)).thenReturn(Optional.empty());

        MockHttpServletResponse answer = get(PAGE_AS_IMAGE, "1", "Fax", "scan.pdf", "2");

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("image/png");
        assertThat(answer.getContentAsByteArray()).containsExactly(4, 5, 6);
        assertThat(get(PAGE_AS_IMAGE, "1", "Fax", "scan.pdf", "3").getStatus()).isEqualTo(404);
    }

    /** The fonts of the page come from the page tree, which the answer does not have. */
    @Test
    void shouldSendOnePageThatCanBeRead_whenItIsAskedForAsPdf() throws Exception {
        storePdf();

        MockHttpServletResponse answer = get(PAGE_AS_PDF, "1", "Fax", "scan.pdf", "2");

        assertThat(answer.getStatus()).isEqualTo(200);
        assertThat(answer.getContentType()).startsWith("application/pdf");
        assertThat(answer.getHeader("Content-Disposition")).startsWith("inline;").contains("scan.pdf");
        try (PDDocument page = Loader.loadPDF(answer.getContentAsByteArray())) {
            assertThat(page.getNumberOfPages()).isEqualTo(1);
            assertThat(page.getPage(0).getMediaBox().getWidth()).isEqualTo(240f);
            assertThat(new PDFTextStripper().getText(page)).contains("Second page");
        }
    }

    // --- what cannot be sent ----------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({WHOLE + ",filed.pdf", PAGE_AS_PDF + ",filed.pdf", PAGE_AS_IMAGE + ",filed.pdf", PAGE_AS_IMAGE + ",filed.png"})
    void shouldSayThatTheFileIsGone_whenSomebodyElseHasFiledIt(String address, String name) throws Exception {
        MockHttpServletResponse answer = get(address, "1", "Fax", name, "1");

        assertThat(answer.getStatus()).isEqualTo(404);
        assertThat(answer.getHeader("Content-Disposition")).isNull();
        assertThat(answer.getHeader("Retry-After")).isNull();
        verifyNoInteractions(pictures);
    }

    @ParameterizedTest
    @CsvSource({WHOLE + ",note.txt", WHOLE + ",scan.png", PAGE_AS_PDF + ",scan.png", PAGE_AS_IMAGE + ",note.svg"})
    void shouldRefuseAFile_ofAnotherType(String address, String name) throws Exception {
        Files.writeString(queue.resolve(name), "FAKE private");

        MockHttpServletResponse answer = get(address, "1", "Fax", name, "1");

        assertThat(answer.getStatus()).isEqualTo(415);
        assertThat(answer.getContentAsString()).doesNotContain("FAKE private");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "3"})
    void shouldSayThatThereIsNoSuchPage_whenAPdfIsShorter(String page) throws Exception {
        storePdf();

        MockHttpServletResponse answer = get(PAGE_AS_PDF, "1", "Fax", "scan.pdf", page);

        assertThat(answer.getStatus()).isEqualTo(404);
        assertThat(answer.getContentAsString()).contains("scan.pdf", "Invalid page number");
    }

    @Test
    void shouldExplainAFailure_whenThePdfCannotBeRead() throws Exception {
        String name = "<b>scan.pdf";
        Files.writeString(queue.resolve(name), "not a PDF");

        MockHttpServletResponse answer = get(PAGE_AS_PDF, "1", "Fax", name, "1");

        assertThat(answer.getStatus()).isEqualTo(500);
        assertThat(answer.getContentType()).startsWith("text/html");
        assertThat(answer.getHeader("Retry-After")).isNull();
        assertThat(answer.getContentAsString()).contains("The PDF could be corrupted.", "&lt;b&gt;scan")
                .doesNotContain("<b>", "incomingDocumentCapacityWait");
    }

    @Test
    void shouldFail_whenThePictureOfAPageCannotBeDrawn() throws Exception {
        Path pdf = storePdf();
        when(pictures.ofIncomingDocument(pdf.toFile(), 1)).thenThrow(new IOException("The page is too large to be drawn"));

        MockHttpServletResponse answer = get(PAGE_AS_IMAGE, "1", "Fax", "scan.pdf", "1");

        assertThat(answer.getStatus()).isEqualTo(500);
        assertThat(answer.getHeader("Retry-After")).isNull();
        assertThat(answer.getContentType()).doesNotStartWith("image/png");
    }

    /** The page may still be taken out when the user has got the answer. */
    @Test
    void shouldNotChangeTheAnswer_whenThePageComesTooLate() throws Exception {
        storePdf();
        AtomicReference<Callable<?>> late = new AtomicReference<>();
        MockHttpServletResponse answer;
        try (MockedStatic<BoundedPdfTask> places = mockStatic(BoundedPdfTask.class)) {
            places.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any())).thenAnswer(call -> {
                late.set(call.getArgument(2));
                throw new IOException("simulated execution timeout");
            });
            answer = get(PAGE_AS_PDF, "1", "Fax", "scan.pdf", "1");
        }
        assertThat(answer.getStatus()).isEqualTo(500);
        byte[] before = answer.getContentAsByteArray();

        late.get().call();

        assertThat(answer.getContentAsByteArray()).isEqualTo(before);
        assertThat(answer.getContentType()).startsWith("text/html");
    }

    // --- when all places are taken ----------------------------------------------------------------------------------

    @ParameterizedTest
    @ValueSource(strings = {PAGE_AS_PDF, PAGE_AS_IMAGE})
    void shouldLoadTheFrameAgain_whenAllPlacesToReadAPdfAreTaken(String address) throws Exception {
        contextPath = "/carlos\"><script>alert(1)</script><img onerror=\"alert(2)";
        Path pdf = storePdf();
        when(pictures.ofIncomingDocument(pdf.toFile(), 1)).thenThrow(new BoundedPdfTask.BusyException());
        try (MockedStatic<BoundedPdfTask> places = mockStatic(BoundedPdfTask.class)) {
            places.when(() -> BoundedPdfTask.runWithin(anyInt(), anyString(), any()))
                    .thenThrow(new BoundedPdfTask.BusyException());

            MockHttpServletResponse answer = get(address, "1", "Fax", "scan.pdf", "1");

            assertThat(answer.getStatus()).isEqualTo(503);
            assertThat(answer.getHeader("Retry-After")).isEqualTo("1");
            assertThat(answer.getHeader("Cache-Control")).isEqualTo("no-store");
            org.jsoup.nodes.Document html = Jsoup.parse(answer.getContentAsString());
            assertThat(html.select("#incomingDocumentCapacityWait[role=status]")).hasSize(1);
            assertThat(html.select("script")).hasSize(1);
            assertThat(html.select("script").attr("src")).isEqualTo(contextPath + "/js/incomingDocumentCapacityWait.js");
            assertThat(html.select("script").first().data()).isEmpty();
            assertThat(html.select("img, [onerror]")).isEmpty();
        }
    }

    // --- helpers ----------------------------------------------------------------------------------------------------

    private MockHttpServletResponse get(String address, String queueId, String folder, String name, String page)
            throws Exception {
        try (PageServletFixture pages =
                PageServletFixture.with(rights, IncomingDocumentPreviewController.class, () -> controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/documentManager/" + address);
            request.setContextPath(contextPath);
            request.setRequestURI(contextPath + "/documentManager/" + address);
            set(request, "queueId", queueId);
            set(request, "pdfDir", folder);
            set(request, "pdfName", name);
            set(request, "curPage", page);
            return pages.send(request);
        }
    }

    private static void set(MockHttpServletRequest request, String name, String value) {
        if (value != null) {
            request.setParameter(name, value);
        }
    }

    /** Two pages. The second one says so, with a font that only the page tree names. */
    private Path storePdf() throws IOException {
        Path file = queue.resolve("scan.pdf");
        try (PDDocument pdf = new PDDocument()) {
            pdf.addPage(new PDPage(new PDRectangle(120, 160)));
            PDPage second = new PDPage(new PDRectangle(240, 320));
            pdf.addPage(second);
            try (PDPageContentStream content = new PDPageContentStream(pdf, second)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                content.newLineAtOffset(20, 200);
                content.showText("Second page");
                content.endText();
            }
            pdf.getPages().getCOSObject().setItem(COSName.RESOURCES, second.getResources());
            second.getCOSObject().removeItem(COSName.RESOURCES);
            pdf.save(file.toFile());
        }
        return file;
    }
}
