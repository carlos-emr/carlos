/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.eform.upload;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.casemgmt.dao.CaseManagementNoteLinkDAO;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.ConsultationRequestDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.EFormGroupDao;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.TicklerDao;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributes;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("eForm upload filename validation")
@Tag("unit")
@Tag("security")
class EFormUploadFilenameValidationUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private SecurityInfoManager securityInfoManager;
    private MockHttpServletRequest request;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        request.setMethod("POST");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        MockHttpServletResponse response = new MockHttpServletResponse();
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(CaseManagementManager.class, mock(CaseManagementManager.class));
        registerMock(CaseManagementNoteLinkDAO.class, mock(CaseManagementNoteLinkDAO.class));
        registerMock(EFormDataDao.class, mock(EFormDataDao.class));
        registerMock(EFormValueDao.class, mock(EFormValueDao.class));
        registerMock(EFormGroupDao.class, mock(EFormGroupDao.class));
        registerMock(ProviderDao.class, mock(ProviderDao.class));
        registerMock(TicklerDao.class, mock(TicklerDao.class));
        registerMock(PreventionManager.class, mock(PreventionManager.class));
        registerMock(ProgramManager2.class, mock(ProgramManager2.class));
        registerMock(ConsultationRequestDao.class, mock(ConsultationRequestDao.class));
        registerMock(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class));
        EFormDao eForms = mock(EFormDao.class);
        // The upload refuses a name that is taken before it looks at the file; Mockito answers 0 for an Integer.
        when(eForms.findMaxIdForActiveForm(any())).thenReturn(null);
        registerMock(EFormDao.class, eForms);
        when(securityInfoManager.hasPrivilege(any(), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("image upload should reject hidden filename before writing")
    void shouldRejectImageUpload_whenFilenameIsHidden() throws Exception {
        Path upload = Files.createTempFile(tempDir, "image-upload", ".png");
        ImageUploadController action = newController(ImageUploadController.class);
        action.setImage(upload.toFile());
        action.setImageFileName(".hidden.png");

        String result = action.execute();

        assertThat(result).isEqualTo("error");
        assertThat(action.getActionErrors())
                .anySatisfy(error -> assertThat(error).contains("Invalid filename"));
    }

    @Test
    @DisplayName("HTML upload should reject hidden filename before saving eForm")
    void shouldRejectHtmlUpload_whenFilenameIsHidden() throws Exception {
        Path upload = Files.createTempFile(tempDir, "html-upload", ".html");
        Files.writeString(upload, "<html></html>");
        HtmlUploadController action = newController(HtmlUploadController.class);
        action.setFormName("FAKE form");
        action.setFormHtml(upload.toFile());
        action.setFormHtmlFileName(".hidden.html");

        String result = action.execute();

        assertThat(result).isEqualTo("fail");
        assertThat(request.getAttribute("errorMessage").toString())
                .contains("Invalid filename");
    }

    @Test
    @DisplayName("HTML upload should reject blocked final extension before saving eForm")
    void shouldRejectHtmlUpload_whenFilenameHasBlockedFinalExtension() throws Exception {
        Path upload = Files.createTempFile(tempDir, "html-upload", ".html");
        Files.writeString(upload, "<html></html>");
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(upload.toFile());
        when(uploadedFile.getContentType()).thenReturn("text/html");
        when(uploadedFile.getOriginalName()).thenReturn("report.pdf.jsp");

        HtmlUploadController action = newController(HtmlUploadController.class);
        action.setFormName("FAKE form");
        action.withUploadedFiles(List.of(uploadedFile));

        String result = action.execute();

        assertThat(result).isEqualTo("fail");
        assertThat(action.getFormHtmlFileName()).isNull();
        assertThat(request.getAttribute("errorMessage").toString())
                .contains("Invalid filename");
    }

    @Test
    @DisplayName("HTML upload should fall back to temp filename when original name is missing")
    void shouldFallbackToTempFilename_whenHtmlOriginalNameIsMissing() throws Exception {
        Path upload = Files.createTempFile(tempDir, "htmlupload", ".html");
        Files.writeString(upload, "<html></html>");
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(upload.toFile());
        when(uploadedFile.getContentType()).thenReturn("text/html");
        when(uploadedFile.getOriginalName()).thenReturn(null);

        HtmlUploadController action = newController(HtmlUploadController.class);
        action.setFormName("FAKE form");
        action.withUploadedFiles(List.of(uploadedFile));

        try (MockedStatic<EFormUtil> eFormUtilMock = mockStatic(EFormUtil.class)) {
            String result = action.execute();

            assertThat(result).isEqualTo("success");
            eFormUtilMock.verify(() -> EFormUtil.saveEForm(
                    eq("FAKE form"),
                    isNull(),
                    eq(upload.getFileName().toString()),
                    anyString(),
                    eq(false),
                    eq(false),
                    isNull()));
        }
    }

    @Test
    @DisplayName("image upload should capture a valid uploaded file")
    void shouldCaptureImageUpload_whenUploadedFileIsValid() throws Exception {
        Path upload = Files.createTempFile(tempDir, "image-upload", ".png");
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(upload.toFile());
        when(uploadedFile.getContentType()).thenReturn("image/png");
        when(uploadedFile.getOriginalName()).thenReturn("diagram.png");

        ImageUploadController action = newController(ImageUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.getImage()).isNotNull();
        assertThat(action.getImage().getCanonicalPath()).isEqualTo(upload.toFile().getCanonicalPath());
    }

    @Test
    void shouldReplaceAnExistingImage_underTheZipPublicationLease() throws Exception {
        Path images = Files.createDirectory(tempDir.resolve("images"));
        Path existing = Files.writeString(images.resolve("diagram.png"), "OLD");
        Path upload = Files.writeString(tempDir.resolve("upload.png"), "REPLACEMENT");
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(upload.toFile());
        when(uploadedFile.getContentType()).thenReturn("image/png");
        when(uploadedFile.getOriginalName()).thenReturn("diagram.png");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getEformImageDirectory()).thenReturn(images.toString());
        try (var configurations = mockStatic(CarlosProperties.class)) {
            configurations.when(CarlosProperties::getInstance).thenReturn(properties);
            ImageUploadController action = newController(ImageUploadController.class);
            action.withUploadedFiles(List.of(uploadedFile));

            assertThat(action.execute()).isEqualTo("success");
            assertThat(request.getAttribute("status")).isEqualTo("uploaded");
        }
        assertThat(Files.readString(existing)).isEqualTo("REPLACEMENT");
        assertThat(images.resolve("extractFolder").resolve(".publication.lock")).isRegularFile();
    }

    @Test
    @DisplayName("image upload should reject a hidden name of an uploaded file with user-facing error")
    void shouldReturnError_whenUploadedImageFilenameIsHidden() throws Exception {
        Path upload = Files.createTempFile(tempDir, "image-upload", ".png");
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(upload.toFile());
        when(uploadedFile.getContentType()).thenReturn("image/png");
        when(uploadedFile.getOriginalName()).thenReturn(".hidden.png");

        ImageUploadController action = newController(ImageUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        String result = action.execute();

        assertThat(result).isEqualTo("error");
        assertThat(action.getActionErrors())
                .anySatisfy(error -> assertThat(error).contains("Invalid filename"));
    }

    @Test
    @DisplayName("image upload should reject source outside allowed temp directories")
    void shouldRejectImageUpload_whenSourceIsOutsideTempDirectories() throws Exception {
        // Own both sides of the boundary; a developer's home may be read-only.
        Path allowedDir = Files.createDirectory(tempDir.resolve("allowed"));
        Path outsideDir = Files.createDirectory(tempDir.resolve("allowed-sibling"));
        Path outside = Files.createFile(outsideDir.resolve("image.png"));
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(outside.toFile());
        when(uploadedFile.getContentType()).thenReturn("image/png");
        when(uploadedFile.getOriginalName()).thenReturn("diagram.png");

        Object previousRoots = org.springframework.test.util.ReflectionTestUtils.getField(
                io.github.carlos_emr.carlos.utility.PathValidationUtils.class, "allowedTempDirectories");
        try {
            org.springframework.test.util.ReflectionTestUtils.setField(
                    io.github.carlos_emr.carlos.utility.PathValidationUtils.class, "allowedTempDirectories",
                    java.util.Set.of(allowedDir.toRealPath().toString()));
            ImageUploadController action = newController(ImageUploadController.class);
            List<UploadedFile> uploadedFiles = List.of(uploadedFile);

            assertThatThrownBy(() -> action.withUploadedFiles(uploadedFiles))
                    .isInstanceOf(SecurityException.class)
                    .hasMessageContaining("Invalid upload source");
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(
                    io.github.carlos_emr.carlos.utility.PathValidationUtils.class, "allowedTempDirectories", previousRoots);
            Files.deleteIfExists(outside);
            Files.deleteIfExists(outsideDir);
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldExplainOwnershipRefusal_whenReplacingAnImageOwnedByAnotherAccount() throws Exception {
        Path images = Files.createDirectory(tempDir.resolve("images"));
        Path existing = Files.writeString(images.resolve("diagram.png"), "FAKE previous image");
        Path upload = Files.writeString(tempDir.resolve("upload.png"), "FAKE replacement image");
        var original = mock(PosixFileAttributes.class);
        when(original.owner()).thenReturn(() -> "FAKE other account");

        try (var folders = mockStatic(ImageUploadController.class);
             var files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            folders.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            files.when(() -> Files.readAttributes(existing, PosixFileAttributes.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS)).thenReturn(original);
            var action = newController(ImageUploadController.class);
            action.setImage(upload.toFile());
            action.setImageFileName("diagram.png");

            assertThat(action.execute()).isEqualTo("error");
            assertThat(action.getActionErrors()).singleElement().asString().contains("CARLOS service account");
            assertThat(request.getAttribute("status")).isNull();
        }
        assertThat(Files.readString(existing)).isEqualTo("FAKE previous image");
        try (var entries = Files.list(images)) {
            assertThat(entries.toList()).containsExactlyInAnyOrder(existing, images.resolve("extractFolder"));
        }
    }

    @Test
    @DisplayName("image upload should refuse a source alias changed after destination validation")
    void shouldRefuseChangedSource_whenAliasEscapesAfterDestinationValidation() throws Exception {
        Path allowed = Files.createDirectory(tempDir.resolve("uploads"));
        Path foreign = Files.createDirectory(tempDir.resolve("foreign"));
        Path images = Files.createDirectory(tempDir.resolve("images"));
        Path accepted = Files.writeString(allowed.resolve("accepted.png"), "FAKE accepted image");
        Path outside = Files.writeString(foreign.resolve("outside.png"), "FAKE outside upload root");
        Path alias = Files.createSymbolicLink(allowed.resolve("upload.tmp"), accepted);
        Object previousRoots = org.springframework.test.util.ReflectionTestUtils.getField(
                PathValidationUtils.class, "allowedTempDirectories");
        try (var folders = mockStatic(ImageUploadController.class);
             var validation = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS)) {
            org.springframework.test.util.ReflectionTestUtils.setField(
                    PathValidationUtils.class, "allowedTempDirectories", java.util.Set.of(allowed.toRealPath().toString()));
            folders.when(ImageUploadController::getImageFolder).thenReturn(images.toFile());
            validation.when(() -> PathValidationUtils.validateUpload(alias.toFile(), "diagram.png", images.toFile()))
                    .thenAnswer(call -> {
                        // Both validations are real. Move only the alias after the first has
                        // accepted its original target, before the action opens its input.
                        Object destination = call.callRealMethod();
                        Files.delete(alias);
                        Files.createSymbolicLink(alias, outside);
                        return destination;
                    });
            ImageUploadController action = newController(ImageUploadController.class);
            action.setImage(alias.toFile());
            action.setImageFileName("diagram.png");

            assertThat(action.execute()).isEqualTo("error");
            assertThat(action.getActionErrors()).anySatisfy(error -> assertThat(error).contains("Upload failed"));
            assertThat(images.resolve("diagram.png")).doesNotExist();
            assertThat(Files.readString(accepted)).isEqualTo("FAKE accepted image");
            assertThat(Files.readString(outside)).isEqualTo("FAKE outside upload root");
        } finally {
            org.springframework.test.util.ReflectionTestUtils.setField(
                    PathValidationUtils.class, "allowedTempDirectories", previousRoots);
        }
    }
}
