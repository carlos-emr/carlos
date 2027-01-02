/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributes;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.ui.ConcurrentModel;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusal;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao.ImageReferenceStatus;
import io.github.carlos_emr.carlos.eform.service.EFormImageLibraryService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("eform")
@Tag("security")
class EFormImageLibraryControllerUnitTest extends CarlosUnitTestBase {

    private static final String UPLOAD = "eform/partials/upload_image";
    private static final String DELETE = "/eform/deleteImage";
    private static final String LIBRARY = "/carlos/eform/efmimagemanager";
    private static final String PDF_PAGE = "pdf-20261213-" + "a".repeat(32) + ".png";
    private static final LocalDate PAGE_DATE = LocalDate.of(2026, 12, 13);

    @TempDir
    private Path images;
    private final EFormDao forms = mock(EFormDao.class);
    private final PageMessages messages = PageRequests.messages(Locale.ENGLISH);
    private final ConcurrentModel model = new ConcurrentModel();
    private MockedStatic<CarlosProperties> configuration;

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @AfterEach
    void close() {
        configuration.close();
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
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getEformImageDirectory()).thenReturn(images.toString());
        configuration = mockStatic(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        pages = PageServletFixture.with(rights, EFormImageLibraryController.class, this::controller);
    }

    private EFormImageLibraryController controller() {
        return new EFormImageLibraryController(new EFormImageLibraryService(forms));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/imageUpload", DELETE})
    void shouldAnswerPostOnly_forEveryChange(String address) throws Exception {
        for (String method : List.of("GET", "HEAD", "post", "Post", "pOsT")) {
            MockHttpServletResponse response = send(method, address, "filename", "fixture.png");
            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
        }
        verifyNoInteractions(rights, forms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/eform/imageUpload", DELETE})
    void shouldRefuse_withoutTheRightToChangeTheLibrary(String address) throws Exception {
        Path image = Files.writeString(images.resolve("fixture.png"), "kept");
        grant("_eform", "w");
        grant("_admin.eform", "r");
        assertThat(send("POST", address, "filename", "fixture.png").getStatus()).isEqualTo(403);
        assertThat(image).hasContent("kept");
    }

    // Uploading

    private String upload(String fileName, String content) {
        return controller().upload(
                new MockMultipartFile("image", fileName, "image/png", content.getBytes(StandardCharsets.UTF_8)), messages, model);
    }

    private void assertRefused(String reason) {
        assertThat(messages.errors()).singleElement().asString().contains(reason);
        assertThat(model.getAttribute("status")).isNull();
    }

    @Test
    void shouldStoreANewFile_andHoldTheLockOfTheImport() {
        assertThat(upload("diagram.png", "FAKE image")).isEqualTo(UPLOAD);

        assertThat(messages.errors()).isEmpty();
        assertThat(model.getAttribute("status")).isEqualTo("uploaded");
        assertThat(model.getAttribute("sanitizedFileName")).isNull();
        assertThat(images.resolve("diagram.png")).hasContent("FAKE image");
        assertThat(images.resolve("extractFolder").resolve(".publication.lock")).isRegularFile();
    }

    @Test
    void shouldReplaceTheFile_withTheSameName() throws Exception {
        Path existing = Files.writeString(images.resolve("diagram.png"), "OLD");
        assertThat(upload("diagram.png", "REPLACEMENT")).isEqualTo(UPLOAD);
        assertThat(model.getAttribute("status")).isEqualTo("uploaded");
        assertThat(existing).hasContent("REPLACEMENT");
    }

    /** A form finds its files by their names. */
    @Test
    void shouldSayTheNewName_whenTheFileCouldNotKeepItsOwn() {
        assertThat(upload("FAKE diagram.png", "FAKE image")).isEqualTo(UPLOAD);
        assertThat(model.getAttribute("status")).isEqualTo("uploaded");
        String stored = (String) model.getAttribute("sanitizedFileName");
        assertThat(stored).isNotNull().isNotEqualTo("FAKE diagram.png");
        assertThat(images.resolve(stored)).hasContent("FAKE image");
    }

    @Test
    void shouldRefuseTheName_ofAHiddenFile() {
        assertThat(upload(".hidden.png", "FAKE image")).isEqualTo(UPLOAD);
        assertRefused("Invalid filename");
        assertThat(images).isEmptyDirectory();
    }

    @Test
    void shouldAskForAFile_whenNoneWasChosen() {
        assertThat(controller().upload(null, messages, model)).isEqualTo(UPLOAD);
        assertRefused("Upload failed: no file was selected.");
    }

    @Test
    void shouldKeepThePage_thatCarlosMadeFromAPdf() throws Exception {
        Path page = Files.writeString(images.resolve(PDF_PAGE), "reviewed");
        assertThat(upload(PDF_PAGE, "replacement")).isEqualTo(UPLOAD);
        assertRefused("generated PDF page");
        assertThat(page).hasContent("reviewed");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldKeepAFile_thatBelongsToAnotherAccount() throws Exception {
        Path existing = Files.writeString(images.resolve("diagram.png"), "FAKE previous image");
        PosixFileAttributes original = mock(PosixFileAttributes.class);
        when(original.owner()).thenReturn(() -> "FAKE other account");
        try (var files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            files.when(() -> Files.readAttributes(existing, PosixFileAttributes.class, LinkOption.NOFOLLOW_LINKS))
                    .thenReturn(original);
            assertThat(upload("diagram.png", "FAKE replacement image")).isEqualTo(UPLOAD);
        }
        assertRefused("CARLOS service account");
        assertThat(existing).hasContent("FAKE previous image");
        try (var entries = Files.list(images)) {
            assertThat(entries).containsExactlyInAnyOrder(existing, images.resolve("extractFolder"));
        }
    }

    @Test
    void shouldLogNoText_whenTheFileCannotBeStored() {
        MockMultipartFile file = new MockMultipartFile("image", "diagram.png", "image/png", new byte[0]) {
            @Override
            public java.io.InputStream getInputStream() throws IOException {
                throw new IOException("FAKE private path");
            }
        };
        try (LogCapture log = LogCapture.forLogger(EFormImageLibraryController.class)) {
            assertThat(controller().upload(file, messages, model)).isEqualTo(UPLOAD);
            assertThat(log.messages()).singleElement().asString().contains("java.io.IOException").doesNotContain("FAKE");
        }
        assertRefused("an error occurred while saving the image");
        assertThat(images.resolve("diagram.png")).doesNotExist();
    }

    @Test
    void shouldShowTheReasonOnTheSamePage_whenTheFileIsRefusedBeforeItGetsHere() {
        UploadRefusedException refusal = new UploadRefusedException(
                List.of(new UploadRefusal("upload.refused.emptyFile", List.of("image.png"))));
        assertThat(controller().refused(refusal, messages)).isEqualTo(UPLOAD);
        assertThat(messages.errors()).containsExactly("The file \"image.png\" is empty.");
    }

    // Deleting

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldDeleteOnlyThisFile_withEitherRight(String right) throws Exception {
        grant(right, "w");
        Path requested = Files.writeString(images.resolve("fixture.png"), "requested");
        Path other = Files.writeString(images.resolve("keep.png"), "keep");

        assertThat(send("POST", DELETE, "filename", "fixture.png").getRedirectedUrl()).isEqualTo(LIBRARY);

        assertThat(requested).doesNotExist();
        assertThat(other).hasContent("keep");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"1", "0", "true", "1&other=value"})
    void shouldGoBackToAdministration_onlyWhenTheScheduleOpenedIt(String flag) throws Exception {
        grant("_admin.eform", "w");
        Files.writeString(images.resolve("fixture.png"), "requested");
        assertThat(send("POST", DELETE, "filename", "fixture.png", "scheduleNav", flag).getRedirectedUrl())
                .isEqualTo("1".equals(flag) ? "/carlos/administration?show=ImageUpload&scheduleNav=1" : LIBRARY);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  "})
    void shouldRefuse_withoutAName(String name) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send("POST", DELETE, "filename", name);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("filename is required");
    }

    @ParameterizedTest
    @ValueSource(strings = {"../fixture.png", "sub/fixture.png", ".."})
    void shouldRefuse_aNameThatLeadsOutOfTheFolder(String name) throws Exception {
        grant("_admin.eform", "w");
        MockHttpServletResponse response = send("POST", DELETE, "filename", name);
        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getErrorMessage()).isEqualTo("invalid image name");
    }

    private MockHttpServletResponse deletePage() throws Exception {
        return send("POST", DELETE, "filename", PDF_PAGE);
    }

    private void references(ImageReferenceStatus saved, boolean template) {
        when(forms.checkImageReferences(PDF_PAGE, PAGE_DATE, EFormDao.DEFAULT_MAX_SYNC_IMAGE_SCAN_ROWS)).thenReturn(saved);
        when(forms.referencesTemplateImage(PDF_PAGE)).thenReturn(template);
    }

    /** The search can take long, so it must not keep uploads and imports waiting. */
    @ParameterizedTest
    @ValueSource(strings = {"REFERENCED", "SCAN_LIMIT_EXCEEDED"})
    void shouldKeepAPdfPageWithoutTheLock_whileASavedFormMayShowIt(ImageReferenceStatus saved) throws Exception {
        grant("_admin.eform", "w");
        Path page = Files.writeString(images.resolve(PDF_PAGE), "reviewed");
        references(saved, false);

        MockHttpServletResponse response = deletePage();

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).contains(saved == ImageReferenceStatus.REFERENCED
                ? "still uses this PDF page" : "Too many filed eForms");
        assertThat(images.resolve("extractFolder")).doesNotExist();
        assertThat(page).hasContent("reviewed");
    }

    @Test
    void shouldKeepAPdfPage_whenAFormOfTheLibraryStartedToUseItMeanwhile() throws Exception {
        grant("_admin.eform", "w");
        Path page = Files.writeString(images.resolve(PDF_PAGE), "reviewed");
        references(ImageReferenceStatus.UNUSED, true);

        assertThat(deletePage().getStatus()).isEqualTo(409);
        assertThat(page).hasContent("reviewed");
    }

    @Test
    void shouldDeleteAPdfPage_thatNoFormShows() throws Exception {
        grant("_admin.eform", "w");
        Path page = Files.writeString(images.resolve(PDF_PAGE), "reviewed");
        references(ImageReferenceStatus.UNUSED, false);

        assertThat(deletePage().getRedirectedUrl()).isEqualTo(LIBRARY);
        assertThat(page).doesNotExist();
    }
}
