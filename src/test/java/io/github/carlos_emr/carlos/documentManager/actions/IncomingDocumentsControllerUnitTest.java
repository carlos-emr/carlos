/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpSession;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.jsoup.Jsoup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentPreferencesService;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentPreferencesService.Preferences;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentsViewModelAssembler.Selection;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** The page for incoming documents, with real changes of a real PDF. */
@Tag("unit")
@Tag("documentManager")
class IncomingDocumentsControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/WEB-INF/jsp/documentManager/incomingDocs.jsp";

    @TempDir
    Path queues;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final IncomingDocumentsViewModelAssembler documents = mock(IncomingDocumentsViewModelAssembler.class);
    private final IncomingDocumentPreferencesService preferences = mock(IncomingDocumentPreferencesService.class);
    private String directoryBefore;
    private Path source;
    private String seen;

    @BeforeEach
    void queueADocumentOfThreePages() throws Exception {
        directoryBefore = CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", queues.toString());
        source = Files.createDirectories(queues.resolve("1/Fax")).resolve("FAKE scan.pdf");
        try (PDDocument pdf = new PDDocument()) {
            for (int page = 0; page < 3; page++) {
                pdf.addPage(new PDPage());
            }
            pdf.save(source.toFile());
        }
        seen = StoredDocumentRevision.sha256(source);
        when(rights.hasPrivilege(any(), eq("_edoc"), anyString(), isNull())).thenReturn(true);
        when(preferences.of("999998")).thenReturn(new Preferences("1", "Pdf", "Normal"));
    }

    @AfterEach
    void restoreDirectory() {
        if (directoryBefore == null) {
            CarlosProperties.getInstance().remove("INCOMINGDOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("INCOMINGDOCUMENT_DIR", directoryBefore);
        }
    }

    private IncomingDocumentsController controller() {
        return new IncomingDocumentsController(documents, preferences, rights);
    }

    private MockHttpServletResponse send(String method, String address, HttpSession session, String... parameters)
            throws Exception {
        try (PageServletFixture pages =
                PageServletFixture.with(rights, IncomingDocumentsController.class, this::controller)) {
            MockHttpServletRequest request = pages.signedIn(method, "/documentManager/" + address);
            if (session != null) {
                session.getAttributeNames().asIterator()
                        .forEachRemaining(name -> request.getSession().setAttribute(name, session.getAttribute(name)));
            }
            for (int i = 0; i < parameters.length; i += 2) {
                request.setParameter(parameters[i], parameters[i + 1]);
            }
            return pages.send(request);
        }
    }

    /** One of the changes, as the page sends it. Later parameters replace the usual ones. */
    private MockHttpServletResponse change(String address, String... parameters) throws Exception {
        return send("POST", address, null, Stream.concat(Stream.of("queueId", "1", "pdfDir", "Fax", "pdfNo", "1",
                "pdfName", "FAKE scan.pdf", "pdfPageNumber", "1", "pdfExtractPageNumber", "2", "degrees", "90",
                "sourceRevision", seen, "imageType", "Pdf", "entryMode", "Normal"), Stream.of(parameters))
                .toArray(String[]::new));
    }

    private Selection shown() throws IOException {
        ArgumentCaptor<Selection> wanted = ArgumentCaptor.forClass(Selection.class);
        verify(documents).assemble(eq("999998"), wanted.capture(), anyString());
        return wanted.getValue();
    }

    private String messageShown() throws IOException {
        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        verify(documents).assemble(eq("999998"), any(), message.capture());
        return message.getValue();
    }

    private void assertNothingChanged() throws IOException {
        assertThat(StoredDocumentRevision.sha256(source)).isEqualTo(seen);
        try (Stream<Path> files = Files.list(source.getParent())) {
            assertThat(files.map(file -> file.getFileName().toString())).containsExactly("FAKE scan.pdf");
        }
    }

    private static List<Integer> turnsOf(Path file) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(file.toFile())) {
            return Stream.iterate(0, i -> i < pdf.getNumberOfPages(), i -> i + 1)
                    .map(i -> pdf.getPage(i).getRotation()).toList();
        }
    }

    // --- who may do it -----------------------------------------------------------------------------------------------

    @ParameterizedTest
    @CsvSource({"show,r", "choose,r", "rotatePage,w", "rotateAllPages,w", "deletePage,w", "deletePdf,w", "extractPages,w"})
    void shouldNeedARightToDocuments_forEveryOperation(String handler, String level) {
        DeclaredRights.assertNeeds(controller(), handler, level, "_edoc");
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncomingDocsRotatePage", "IncomingDocsRotateAllPages", "IncomingDocsDeletePage",
            "IncomingDocsDeletePdf", "IncomingDocsExtractPages"})
    void shouldChangeNothing_whenTheUserMayNotReadDocuments(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_edoc"), eq("r"), isNull())).thenReturn(false);

        assertThat(change(address).getStatus()).isEqualTo(403);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncomingDocsRotatePage", "IncomingDocsRotateAllPages", "IncomingDocsDeletePage",
            "IncomingDocsDeletePdf", "IncomingDocsExtractPages"})
    void shouldChangeNothing_inAQueueThatTheUserMayNotUse(String address) throws Exception {
        Path other = Files.createDirectories(queues.resolve("2/Fax")).resolve("FAKE scan.pdf");
        Files.copy(source, other);

        assertThat(change(address, "queueId", "2").getStatus()).isEqualTo(403);
        assertThat(StoredDocumentRevision.sha256(other)).isEqualTo(seen);
        verifyNoInteractions(documents);
    }

    @Test
    void shouldShowNoQueue_thatTheUserMayNotUse() throws Exception {
        assertThat(send("GET", "ViewIncomingDocs", null, "queueId", "2").getStatus()).isEqualTo(403);
        assertThat(send("POST", "ViewIncomingDocs", null, "defaultQueue", "2").getStatus()).isEqualTo(403);
        verifyNoInteractions(documents);
        verify(preferences, never()).chooseQueue(any(), any());
    }

    // --- what is shown -----------------------------------------------------------------------------------------------

    @Test
    void shouldOpenTheFirstFax_inTheStoredQueue() throws Exception {
        when(rights.hasPrivilege(any(), eq("_queue.7"), eq("r"), isNull())).thenReturn(true);
        when(preferences.of("999998")).thenReturn(new Preferences("7", "Image", "Fast"));

        assertThat(send("GET", "ViewIncomingDocs", null).getForwardedUrl()).isEqualTo(PAGE);
        assertThat(shown()).isEqualTo(new Selection("7", "Fax", 1, 1, "Image", "Fast", List.of()));
        verify(preferences).of("999998");
        verifyNoMoreInteractions(preferences);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldKeepWhatTheWindowShows_whenAnotherDocumentIsOpened(String method) throws Exception {
        when(preferences.of("999998")).thenReturn(new Preferences("7", "Image", "Fast"));

        send(method, "ViewIncomingDocs", null, "queueId", "1", "pdfDir", "Mail", "pdfNo", "3", "pdfPageNumber", "2",
                "imageType", "Pdf", "entryMode", "Normal");

        assertThat(shown()).isEqualTo(new Selection("1", "Mail", 3, 2, "Pdf", "Normal", List.of()));
        verify(preferences).of("999998");
        verifyNoMoreInteractions(preferences);
    }

    /** A link can hold anything. What it says about the view must not end up in the preferences of the user. */
    @Test
    void shouldStoreNoPreference_whenThePageIsOpenedByALink() throws Exception {
        send("GET", "ViewIncomingDocs", null, "defaultQueue", "1", "defaultImageType", "Image", "defaultEntryMode", "Fast");

        verify(preferences).of("999998");
        verifyNoMoreInteractions(preferences);
    }

    @Test
    void shouldStoreOnlyTheChoice_thatTheUserMakes() throws Exception {
        send("POST", "ViewIncomingDocs", null, "queueId", "1", "imageType", "Pdf", "entryMode", "Normal",
                "defaultImageType", "Image");

        assertThat(shown().viewAs()).isEqualTo("Image");
        verify(preferences).chooseView("999998", "Image");
        verify(preferences).of("999998");
        verifyNoMoreInteractions(preferences);
    }

    @Test
    void shouldStoreTheQueueAndTheEntryMode_whenTheyAreChosen() throws Exception {
        send("POST", "ViewIncomingDocs", null, "defaultQueue", "1", "defaultEntryMode", "Fast");

        verify(preferences).chooseQueue("999998", "1");
        verify(preferences).chooseEntryMode("999998", "Fast");
        assertThat(shown().entryMode()).isEqualTo("Fast");
    }

    @ParameterizedTest
    @CsvSource({"defaultImageType,Film", "defaultImageType,''", "defaultEntryMode,Slow"})
    void shouldRefuseAChoice_thatThePageDoesNotOffer(String field, String value) throws Exception {
        assertThat(send("POST", "ViewIncomingDocs", null, field, value).getStatus()).isEqualTo(400);
        verifyNoInteractions(preferences, documents);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuseTheFormerParameter_ofAChange(String method) throws Exception {
        assertThat(send(method, "ViewIncomingDocs", null, "pdfAction", "DeletePDF", "pdfName", "FAKE scan.pdf").getStatus())
                .isEqualTo(400);
        assertNothingChanged();
    }

    @ParameterizedTest
    @CsvSource({"4, '2,3,4'", "2, '1,3,2'", "0, '1,2,3'", "x, '1,2,3'"})
    void shouldOfferTheLastThreePatients_ofThisSession(String justFiled, String expected) throws Exception {
        HttpSession session = new MockHttpSession();
        session.setAttribute("LastPatientsBean", List.of(1, 2, 3));

        send("GET", "ViewIncomingDocs", session, "lastdemographic_no", justFiled);

        assertThat(shown().patients()).isEqualTo(Stream.of(expected.split(",")).map(Integer::valueOf).toList());
    }

    @Test
    void shouldLetTheBrowserTryAgain_whenAllPlacesToReadAPdfAreTaken() throws Exception {
        when(documents.assemble(any(), any(), any())).thenThrow(new BoundedPdfTask.BusyException());

        MockHttpServletResponse answer = send("GET", "ViewIncomingDocs", null, "pdfDir", "File", "pdfNo", "2");

        assertThat(answer.getStatus()).isEqualTo(503);
        assertThat(Jsoup.parse(answer.getContentAsString()).getElementById("incomingDocumentPageCountWait").attr("data-retry-url"))
                .startsWith("/carlos/documentManager/ViewIncomingDocs?queueId=1&pdfDir=File&pdfNo=2");
    }

    @Test
    void shouldSayThatADocumentCannotBeRead_withoutItsPlaceOnTheServer() throws Exception {
        when(documents.assemble(any(), any(), any())).thenThrow(new IOException("damaged: " + source));

        MockHttpServletResponse answer = send("GET", "ViewIncomingDocs", null);

        assertThat(answer.getStatus()).isGreaterThanOrEqualTo(400);
        assertThat(Jsoup.parse(answer.getContentAsString()).select("[role=alert]").text()).isNotBlank();
        assertThat(answer.getContentAsString()).doesNotContain(queues.toString());
    }

    // --- changes -----------------------------------------------------------------------------------------------------

    @Test
    void shouldTurnOnePage_andShowThePageAgain() throws Exception {
        assertThat(change("IncomingDocsRotatePage", "pdfPageNumber", "2").getForwardedUrl()).isEqualTo(PAGE);

        assertThat(turnsOf(source)).containsExactly(0, 90, 0);
        assertThat(messageShown()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"90,90", "180,180", "-90,270"})
    void shouldTurnAllPages_byTheAngleOfTheButton(String degrees, int turned) throws Exception {
        change("IncomingDocsRotateAllPages", "degrees", degrees);

        assertThat(turnsOf(source)).containsExactly(turned, turned, turned);
    }

    @ParameterizedTest
    @CsvSource({"IncomingDocsRotatePage,45", "IncomingDocsRotatePage,''", "IncomingDocsRotateAllPages,0",
            "IncomingDocsRotateAllPages,quarter"})
    void shouldRefuseAnAngle_thatNoButtonHas(String address, String degrees) throws Exception {
        assertThat(change(address, "degrees", degrees).getStatus()).isEqualTo(400);
        assertNothingChanged();
    }

    @Test
    void shouldRemoveOnePage_whenItIsDeleted() throws Exception {
        change("IncomingDocsDeletePage");

        assertThat(turnsOf(source)).hasSize(2);
    }

    @Test
    void shouldKeepADeletedDocument_outsideTheQueue() throws Exception {
        change("IncomingDocsDeletePdf");

        assertThat(source).doesNotExist();
        try (Stream<Path> files = Files.walk(queues)) {
            assertThat(files.filter(Files::isRegularFile).map(file -> file.getFileName().toString()))
                    .singleElement().asString().contains("FAKE scan");
        }
    }

    @Test
    void shouldLeaveTheExtractedPages_asADocumentOfTheirOwn() throws Exception {
        change("IncomingDocsExtractPages");

        assertThat(turnsOf(source)).hasSize(2);
        assertThat(turnsOf(source.resolveSibling("FAKE scanE3.pdf"))).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncomingDocsRotatePage", "IncomingDocsRotateAllPages", "IncomingDocsDeletePage",
            "IncomingDocsDeletePdf", "IncomingDocsExtractPages"})
    void shouldChangeNothing_byALink(String address) throws Exception {
        MockHttpServletResponse answer = send("GET", address, null, "queueId", "1", "pdfDir", "Fax",
                "pdfName", "FAKE scan.pdf", "pdfPageNumber", "1", "degrees", "90", "sourceRevision", seen);

        assertThat(answer.getStatus()).isEqualTo(405);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncomingDocsRotatePage", "IncomingDocsRotateAllPages", "IncomingDocsDeletePage",
            "IncomingDocsDeletePdf", "IncomingDocsExtractPages"})
    void shouldChangeNothing_thatTheUserHasNotSeen(String address) throws Exception {
        for (String revision : List.of("a".repeat(64), "")) {
            assertThat(change(address, "sourceRevision", revision).getStatus()).isEqualTo(409);
        }
        assertNothingChanged();
        verifyNoInteractions(documents);
    }

    @ParameterizedTest
    @CsvSource({"pdfDir,Fax_deleted", "pdfDir,../2/Fax", "pdfName,''", "pdfName,../Fax/FAKE scan.pdf"})
    void shouldRefuseAPlace_outsideTheQueue(String field, String value) throws Exception {
        assertThat(change("IncomingDocsDeletePdf", field, value).getStatus()).isBetween(400, 499);
        assertNothingChanged();
    }

    @ParameterizedTest
    @ValueSource(strings = {"IncomingDocsRotatePage", "IncomingDocsRotateAllPages", "IncomingDocsDeletePage",
            "IncomingDocsDeletePdf", "IncomingDocsExtractPages"})
    void shouldSendTheSameChangeAgain_whenItHadToWaitTooLong(String address) throws Exception {
        try (MockedStatic<IncomingDocumentMutationLock> places = mockStatic(IncomingDocumentMutationLock.class)) {
            places.when(() -> IncomingDocumentMutationLock.acquire(any(File.class), any(File.class)))
                    .thenThrow(new BoundedPdfTask.BusyException());

            MockHttpServletResponse answer = change(address);

            assertThat(answer.getStatus()).isEqualTo(503);
            var form = Jsoup.parse(answer.getContentAsString()).getElementById("incoming-page-edit-wait");
            assertThat(form.attr("action")).isEqualTo("/carlos/documentManager/" + address);
            assertThat(form.select("[name=sourceRevision]").val()).isEqualTo(seen);
        }
        assertNothingChanged();
    }

    /** The message names the document as the list does, and not its place on the server. */
    @Test
    void shouldNameTheDocument_whenAChangeFails() throws Exception {
        change("IncomingDocsExtractPages", "pdfExtractPageNumber", "1-3");

        assertThat(messageShown()).startsWith("FAKE scan.pdf : ").doesNotContain(queues.toString());
        assertNothingChanged();
    }

    @Test
    void shouldSayWhatToDo_whenThePagesWereExtractedBefore() throws Exception {
        Files.copy(source, source.resolveSibling("FAKE scanE3.pdf"));

        change("IncomingDocsExtractPages");

        assertThat(messageShown()).contains("is already in this queue");
        assertThat(StoredDocumentRevision.sha256(source)).isEqualTo(seen);
        assertThat(StoredDocumentRevision.sha256(source.resolveSibling("FAKE scanE3.pdf"))).isEqualTo(seen);
    }
}
