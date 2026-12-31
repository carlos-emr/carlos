/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.eform.EFormImageFolder;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.eform.service.EFormArchiveService;
import io.github.carlos_emr.carlos.eform.service.EFormLibraryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
class EFormArchiveControllerUnitTest extends CarlosUnitTestBase {

    private static final String IMPORT = "eform/partials/import";

    @TempDir
    private Path temporary;
    private final EFormLibraryService library = mock(EFormLibraryService.class);
    private final EFormArchiveService archives = mock(EFormArchiveService.class);
    private final ConcurrentModel model = new ConcurrentModel();
    private PageMessages messages = PageRequests.messages(Locale.ENGLISH);

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @AfterEach
    void close() {
        pages.close();
    }

    private void grant(String object, String level) {
        when(rights.hasPrivilege(any(), eq(object), eq(level), isNull())).thenReturn(true);
    }

    /** @param values names and values in turn; a name with the value null is left out */
    private MockHttpServletResponse send(String method, String address, String... values) throws Exception {
        request = pages.signedIn(method, address);
        for (int i = 0; i < values.length; i += 2) {
            if (values[i + 1] != null) {
                request.addParameter(values[i], values[i + 1]);
            }
        }
        return pages.send(request);
    }

    @BeforeEach
    void open() {
        pages = PageServletFixture.with(rights, EFormArchiveController.class,
                () -> new EFormArchiveController(library, new EFormArchiveService(mock(PlatformTransactionManager.class))));
        when(library.find(anyInt())).thenReturn(Optional.empty());
    }

    // Export

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Well Baby 0/6 months|Well Baby 0_6 months.zip|WellBaby0_6months",
        "Export Plain|Export Plain.zip|ExportPlain",
        "\u00c7a \"va\" \u0141\u00f3d\u017a|\u00c7a \"va\" \u0141\u00f3d\u017a.zip|\u00c7a_va_\u0141\u00f3d\u017a",
        "../outside|__outside.zip|__outside",
        "CON|_CON.zip|_CON", "nul.txt|_nul.txt.zip|_nul.txt",
        "COM\u00b9|_COM\u00b9.zip|_COM\u00b9", "LPT9|_LPT9.zip|_LPT9",
        "Report.|Report_.zip|Report_", "Clinic\u0085Form|Clinic_Form.zip|Clinic_Form"})
    void shouldNameTheArchiveAfterTheForm_withoutCharactersAFileCannotHave(String title, String fileName, String folder)
            throws Exception {
        grant("_eform", "r");
        when(library.find(123)).thenReturn(Optional.of(new io.github.carlos_emr.carlos.commn.model.EForm()));
        HashMap<String, Object> form = new HashMap<>();
        form.put("formName", title);
        form.put("formFileName", "form.html");
        form.put("formHtml", "<p>Zo\u00eb \u0141</p>");
        MockHttpServletResponse response;
        try (var forms = mockStatic(EFormUtil.class)) {
            forms.when(() -> EFormUtil.loadEForm("123")).thenReturn(form);
            response = send("GET", "/eform/exportEForm", "fid", "123");
        }

        assertThat(response.getContentType()).startsWith("application/zip");
        String header = response.getHeader("Content-Disposition");
        assertThat(header).isNotNull().matches("[\\x20-\\x7E\\xA0-\\xFF]+").contains("filename*=UTF-8''", "; filename=\"");
        assertThat(ContentDisposition.parse(header).getFilename()).isEqualTo(fileName);
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(zip.getNextEntry().getName()).isEqualTo(folder + "/eform.properties");
            assertThat(zip.readAllBytes()).isNotEmpty();
            assertThat(zip.getNextEntry().getName()).isEqualTo(folder + "/form.html");
            assertThat(new String(zip.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo("<p>Zo\u00eb \u0141</p>");
            assertThat(zip.getNextEntry()).isNull();
        }
    }

    @Test
    void shouldSendNothing_whenTheLibraryDoesNotHaveTheForm() throws Exception {
        grant("_eform", "r");
        MockHttpServletResponse response = send("GET", "/eform/exportEForm", "fid", "123");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"4x", "9999999999999"})
    void shouldRefuseToExport_withoutANumberOfAForm(String fid) throws Exception {
        grant("_eform", "r");
        assertThat(send("GET", "/eform/exportEForm", "fid", fid).getStatus()).isEqualTo(400);
        verifyNoInteractions(library);
    }

    @Test
    void shouldRefuseToExport_withoutTheRightToReadEForms() throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send("GET", "/eform/exportEForm", "fid", "123");
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyNoInteractions(library);
    }

    // Import: who and how

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldImport_onlyWithPost(String method) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send(method, "/eform/importEForm");
        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldRefuseToImport_withoutTheRightToChangeTheLibrary() throws Exception {
        grant("_eform", "w");
        grant("_admin.eform", "r");
        assertThat(send("POST", "/eform/importEForm").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldShowTheImportPageAgain_whenNoFileWasChosen(String right) throws Exception {
        grant(right, "w");
        assertThat(send("POST", "/eform/importEForm", "zippedForm", "/etc/hostname").getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/" + IMPORT + ".jsp");
        assertThat((List<?>) request.getAttribute("actionErrors")).hasSize(1);
        assertThat(request.getAttribute("importErrors")).isNull();
        assertThat(request.getAttribute("status")).isNull();
    }

    // Import: what the page says

    private String importWith(EFormArchiveService service, MultipartFile archive) {
        return new EFormArchiveController(library, service).importForms(archive, messages, model);
    }

    private static MultipartFile file(byte[] content) {
        return new MockMultipartFile("zippedForm", "FAKE-private-archive-name.zip", "application/zip", content);
    }

    private static byte[] zip(String... namesAndContents) throws IOException {
        ByteArrayOutputStream archive = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(archive)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                zip.putNextEntry(new ZipEntry(namesAndContents[i]));
                zip.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return archive.toByteArray();
    }

    private List<?> leftOut() {
        return (List<?>) model.getAttribute("importErrors");
    }

    @Test
    void shouldReportSuccess_whenEveryFormWasStored() throws Exception {
        when(archives.importForms(any())).thenReturn(List.of());
        assertThat(importWith(archives, file(zip()))).isEqualTo(IMPORT);
        assertThat(model.getAttribute("status")).isEqualTo("success");
        assertThat(leftOut()).isNull();
    }

    @Test
    void shouldNameWhatWasLeftOut_insteadOfReportingSuccess() throws Exception {
        when(archives.importForms(any())).thenReturn(List.of("Synthetic invalid form"));
        assertThat(importWith(archives, file(zip()))).isEqualTo(IMPORT);
        assertThat(leftOut()).isEqualTo(List.of("Synthetic invalid form"));
        assertThat(model.getAttribute("status")).isNull();
    }

    /** The page encodes the names; it gets them as they are. */
    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt-BR", "pl"})
    void shouldNameFormAndFile_whenTheArchiveLacksItsHtml(String language) throws Exception {
        messages = PageRequests.messages(Locale.forLanguageTag(language));
        Path images = Files.createDirectory(temporary.resolve("images"));
        try (var capture = LogCapture.forLogger(EFormArchiveController.class);
             var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());

            assertThat(importWith(new EFormArchiveService(mock(PlatformTransactionManager.class)), file(zip(
                    "eform.properties", "form.name=FAKE Growth <b>Record</b>\nform.htmlFilename=renamed-later.html\n",
                    "actual-name.html", "<html></html>")))).isEqualTo(IMPORT);

            assertThat(leftOut()).singleElement().asString()
                    .contains("ZIP", "renamed-later.html", "FAKE Growth <b>Record</b>", "form.htmlFilename")
                    .doesNotContain("{0}", "{1}", "\uFFFD");
            assertThat(model.getAttribute("status")).isNull();
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
            assertThat(capture.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage()).doesNotContain("FAKE", "renamed-later");
            });
        }
        assertThat(images.resolve("actual-name.html")).doesNotExist();
    }

    @Test
    void shouldStoreNothing_whenTheArchiveIsLargerThanAllowed() throws Exception {
        byte[] archive = zip("eform.properties", "\0".repeat(8192 * 2049));
        assertThat(archive.length).isLessThan(100_000);
        Path images = Files.createDirectory(temporary.resolve("images"));
        try (var folders = mockStatic(EFormImageFolder.class); var forms = mockStatic(EFormUtil.class)) {
            folders.when(EFormImageFolder::getImageFolder).thenReturn(images.toFile());
            assertThat(importWith(new EFormArchiveService(mock(PlatformTransactionManager.class)), file(archive))).isEqualTo(IMPORT);
            assertThat(leftOut()).hasSize(1);
            assertThat(model.getAttribute("status")).isNull();
            forms.verify(() -> EFormUtil.saveEForm(any(EForm.class)), never());
        }
        try (var staged = Files.list(images.resolve("extractFolder"))) {
            assertThat(staged).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt-BR", "pl"})
    void shouldSaySoWithoutDetails_whenTheArchiveCannotBeRead(String language) throws Exception {
        messages = PageRequests.messages(Locale.forLanguageTag(language));
        when(archives.importForms(any(InputStream.class)))
                .thenThrow(new IOException("FAKE-private-archive-name\nFAKE-forged-log-line"));
        try (var capture = LogCapture.forLogger(EFormArchiveController.class)) {
            assertThat(importWith(archives, file(zip()))).isEqualTo(IMPORT);
            assertThat(capture.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage()).contains("java.io.IOException")
                        .doesNotContain("FAKE-private-archive-name", "FAKE-forged-log-line");
            });
        }
        assertThat(leftOut()).singleElement().asString().contains("ZIP").doesNotContain("FAKE", "{0}", "\uFFFD");
        assertThat(model.getAttribute("status")).isNull();
    }

    @Test
    void shouldShowTheReasonOnTheSamePage_whenTheFileIsRefusedBeforeItGetsHere() {
        UploadRefusedException refusal = new UploadRefusedException(
                List.of(new UploadRefusal("upload.refused.emptyFile", List.of("forms.zip"))));
        assertThat(new EFormArchiveController(library, archives).refused(refusal, messages)).isEqualTo(IMPORT);
        assertThat(messages.errors()).containsExactly("The file \"forms.zip\" is empty.");
    }
}
