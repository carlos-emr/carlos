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
package io.github.carlos_emr.carlos.form.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.zip.ZipFile;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.upload.ImageUploadController;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.service.FormXmlImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("Form XML upload action security")
@Tag("unit")
@Tag("form")
@Tag("security")
class FrmXmlUploadControllerSecurityUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private ServletContext servletContext;
    private SecurityInfoManager securityInfoManager;
    private EFormDao eformDao;
    private PlatformTransactionManager eformTransactions;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());

        servletActionContextMock = org.mockito.Mockito.mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);
        servletContext = mock(ServletContext.class);
        when(servletContext.getAttribute("jakarta.servlet.context.tempdir")).thenReturn(tempDir.toFile());
        servletActionContextMock.when(CurrentRequest::getServletContext).thenReturn(servletContext);

        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        eformDao = mock(EFormDao.class);
        registerMock(EFormDao.class, eformDao);
        when(eformDao.findMaxIdForActiveForm(any())).thenReturn(null);
        eformTransactions = mock(PlatformTransactionManager.class);
        registerMock(PlatformTransactionManager.class, eformTransactions);
        when(eformTransactions.getTransaction(any())).thenAnswer(invocation -> new SimpleTransactionStatus());
        doAnswer(invocation -> {
            ReflectionTestUtils.setField((EForm) invocation.getArgument(0), "id", 1);
            return null;
        }).when(eformDao).persist(any(EForm.class));
    }

    @AfterEach
    void tearDown() {
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "post"})
    @DisplayName("should reject non-POST requests before privilege or upload processing")
    void shouldRejectRequest_whenMethodIsNotPost(String httpMethod) throws Exception {
        request.setMethod(httpMethod);

        String result = newController(FrmXmlUploadController.class).execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verify(securityInfoManager, never()).hasPrivilege(
                any(LoggedInInfo.class), any(String.class), any(String.class), nullable(String.class));
    }

    @Test
    @DisplayName("should reject direct form XML import for users with only _form read")
    void shouldRejectImport_whenUserIsFormReadOnly() {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull()))
                .thenReturn(true);

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);

        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_admin.eform or _admin");

        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull());
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), isNull());
        verify(securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_form"), eq("r"), isNull());
    }

    @Test
    @DisplayName("should allow admin eForm writers to reach upload validation")
    void shouldAllowValidation_whenUserIsAdminEformWriter() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path upload = Files.createFile(tempDir.resolve("admin-eform-forms.zip"));
        UploadedFile uploadedFile = uploadedFile(upload, ".hidden.zip", "application/zip");

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
        assertThat(action.getActionErrors()).contains(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        assertThat(request.getAttribute("actionErrors")).isEqualTo(action.getActionErrors());
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull());
        verify(securityInfoManager, never()).hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), isNull());
    }

    @Test
    @DisplayName("should allow admin writers to reach upload validation")
    void shouldAllowValidation_whenUserIsAdminWriter() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), isNull()))
                .thenReturn(true);
        Path upload = Files.createFile(tempDir.resolve("admin-forms.zip"));
        UploadedFile uploadedFile = uploadedFile(upload, ".hidden.zip", "application/zip");

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.withUploadedFiles(List.of(uploadedFile));

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
        assertThat(action.getActionErrors()).contains(PathValidationUtils.INVALID_FILENAME_MESSAGE);
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull());
        verify(securityInfoManager).hasPrivilege(any(LoggedInInfo.class), eq("_admin"), eq("w"), isNull());
    }

    @Test
    @DisplayName("should save an imported eForm archive to the current eForm library")
    void shouldSaveEFormArchive_toCurrentEFormLibrary() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path archive = createEFormArchive();

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(archive.toFile());

        try (MockedStatic<ImageUploadController> imageUploadActionMock = org.mockito.Mockito.mockStatic(ImageUploadController.class)) {
            imageUploadActionMock.when(ImageUploadController::getImageFolder).thenReturn(tempDir.toFile());

            assertThat(action.execute()).as("archive errors: %s", action.getActionErrors())
                    .isEqualTo(PageSupport.SUCCESS);
        }

        verify(eformDao).persist(org.mockito.ArgumentMatchers.<EForm>argThat(eform ->
                "Issue 3071 eForm import".equals(eform.getFormName())
                        && "issue-3071-eform.html".equals(eform.getFileName())
                        && "<html><body>Issue 3071 eForm</body></html>".equals(eform.getFormHtml())
                        && eform.isCurrent()));
        verify(eformTransactions).commit(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void shouldRejectFailedOrEmptyLegacyArchive_withoutSuccess(boolean invalidEntry) throws Exception {
        registerMock(FormXmlImportService.class, new FormXmlImportService(mock(EncounterFormDao.class), mock(OriginalFormTable.class)));
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path archive = tempDir.resolve("legacy.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            if (invalidEntry) {
                output.putNextEntry(new ZipEntry("invalid.xml"));
                output.write("<Results/>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                output.closeEntry();
            }
        }
        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(archive.toFile());

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);
        assertThat(action.getActionErrors()).hasSize(1);
        assertThat(action.getActionErrors()).contains(invalidEntry
                ? "Unable to import form data. Check the archive and retry."
                : "The archive contains no form data files.");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(action.getActionErrors());
        verify(eformDao, never()).persist(any(EForm.class));
    }

    @Test
    @DisplayName("should detect an eForm archive whose marker entry uses a different case or backslash separators")
    void shouldSaveEFormArchive_whenMarkerEntryIsCaseVariant() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path archive = createEFormArchive("Issue3071\\EForm.Properties");

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(archive.toFile());

        try (MockedStatic<ImageUploadController> imageUploadActionMock = org.mockito.Mockito.mockStatic(ImageUploadController.class)) {
            imageUploadActionMock.when(ImageUploadController::getImageFolder).thenReturn(tempDir.toFile());

            assertThat(action.execute()).as("archive errors: %s", action.getActionErrors())
                    .isEqualTo(PageSupport.SUCCESS);
        }

        verify(eformDao).persist(any(EForm.class));
    }

    @Test
    @DisplayName("should return a friendly action error and not propagate exceptions from a failed eForm import")
    void shouldReturnFriendlyError_whenEFormImportThrows() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path archive = createEFormArchive("Issue3071/eform.properties");

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(archive.toFile());

        String result;
        try (MockedStatic<ImageUploadController> imageUploadActionMock = org.mockito.Mockito.mockStatic(ImageUploadController.class)) {
            imageUploadActionMock.when(ImageUploadController::getImageFolder).thenThrow(new IOException("boom"));

            result = action.execute();
        }

        assertThat(result).isEqualTo(PageSupport.ERROR);
        assertThat(action.getActionErrors()).contains("Unable to import eForm archive.");
        assertThat(request.getAttribute("actionErrors")).isEqualTo(action.getActionErrors());
        verify(eformDao, never()).persist(any(EForm.class));
    }

    @Test
    @DisplayName("should propagate a SecurityException from a path-traversing eForm archive entry")
    void shouldPropagateSecurityException_whenEFormArchiveContainsPathTraversalEntry() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path archive = tempDir.resolve("path-traversal-eform.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry("Issue3071/eform.properties"));
            output.write("form.name=Path Traversal\n".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new ZipEntry("../evil.txt"));
            output.write("payload".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }

        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(archive.toFile());

        try (MockedStatic<ImageUploadController> imageUploadActionMock = org.mockito.Mockito.mockStatic(ImageUploadController.class)) {
            imageUploadActionMock.when(ImageUploadController::getImageFolder).thenReturn(tempDir.toFile());

            assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        }

        verify(eformDao, never()).persist(any(EForm.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 0, -1, -2})
    void shouldDeleteTheStagedCopy_afterLegacySuccessRefusalOrException(int outcome) throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path upload = tempDir.resolve("cleanup-forms.zip");
        try (ZipOutputStream archive = new ZipOutputStream(Files.newOutputStream(upload))) {
            archive.putNextEntry(new ZipEntry("forms.xml"));
            archive.write("<Results/>".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
        }
        AtomicReference<Path> staged = new AtomicReference<>();
        FormXmlImportService importer = mock(FormXmlImportService.class);
        when(importer.importArchive(any(ZipFile.class))).thenAnswer(call -> {
            Path path = Path.of(((ZipFile) call.getArgument(0)).getName());
            staged.set(path);
            assertThat(path).exists().isNotEqualTo(upload);
            if (outcome == -1) throw new IOException("synthetic import IO failure");
            if (outcome == -2) throw new IllegalArgumentException("synthetic import refusal");
            return outcome;
        });
        registerMock(FormXmlImportService.class, importer);
        FrmXmlUploadController action = newController(FrmXmlUploadController.class);
        action.setFile1(upload.toFile());
        try {
            if (outcome == -1) {
                assertThatThrownBy(action::execute).isInstanceOf(IOException.class).hasMessage("synthetic import IO failure");
            } else {
                assertThat(action.execute()).isEqualTo(outcome == 1 ? PageSupport.SUCCESS : PageSupport.ERROR);
            }
            assertThat(staged.get()).isNotNull().doesNotExist();
            assertThat(upload).exists();
        } finally {
            // Also clean the intentionally failing baseline reproduction.
            if (staged.get() != null) Files.deleteIfExists(staged.get());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"staging", "malformed", "success", "failure", "security"})
    void shouldRemoveTheStagedArchive_onEveryNonLegacyExit(String outcome) throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path upload = outcome.equals("malformed") ? Files.writeString(tempDir.resolve("malformed.zip"), "FAKE non-ZIP")
                : createEFormArchive();
        if (outcome.equals("staging")) when(servletContext.getAttribute("jakarta.servlet.context.tempdir")).thenReturn(null);
        AtomicReference<Path> staged = new AtomicReference<>();
        try (var temporaryFiles = org.mockito.Mockito.mockStatic(PathValidationUtils.class, call -> {
                 Object result = call.callRealMethod();
                 if ("createSecureTempFile".equals(call.getMethod().getName())) {
                     staged.set(((java.io.File) result).toPath());
                 }
                 return result;
             });
             var imports = org.mockito.Mockito.mockConstruction(io.github.carlos_emr.carlos.eform.EFormExportZip.class,
                     (importer, context) -> when(importer.importForm(any(java.io.InputStream.class))).thenAnswer(call -> {
                         assertThat(staged.get()).exists();
                         if (outcome.equals("security")) throw new SecurityException("FAKE import security refusal");
                         return outcome.equals("failure") ? List.of("FAKE import refusal") : List.of();
                     }))) {
            var action = newController(FrmXmlUploadController.class);
            action.setFile1(upload.toFile());
            if (outcome.equals("staging")) {
                assertThatThrownBy(action::execute).isInstanceOf(IllegalStateException.class)
                        .hasMessage("Temporary directory attribute is not set.");
            } else if (outcome.equals("malformed")) {
                assertThatThrownBy(action::execute).isInstanceOf(java.util.zip.ZipException.class);
            } else if (outcome.equals("security")) {
                assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                        .hasMessage("FAKE import security refusal");
            } else {
                assertThat(action.execute()).isEqualTo(outcome.equals("success") ? PageSupport.SUCCESS : PageSupport.ERROR);
            }
            temporaryFiles.verify(() -> PathValidationUtils.createSecureTempFile("tmp", ".zip"));
            assertThat(staged.get()).isNotNull().doesNotExist();
            assertThat(upload).exists();
        } finally {
            if (staged.get() != null) Files.deleteIfExists(staged.get());
        }
    }

    private Path createEFormArchive() throws Exception {
        return createEFormArchive("Issue3071/eform.properties");
    }

    @Test
    @org.junit.jupiter.api.condition.EnabledOnOs(org.junit.jupiter.api.condition.OS.LINUX)
    void shouldKeepSuccessfulImport_whenStagedArchiveCleanupFails() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull()))
                .thenReturn(true);
        Path upload = tempDir.resolve("cleanup-obstruction.zip");
        try (ZipOutputStream archive = new ZipOutputStream(Files.newOutputStream(upload))) {
            archive.putNextEntry(new ZipEntry("forms.xml"));
            archive.write("<Results/>".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
        }
        AtomicReference<Path> staged = new AtomicReference<>();
        FormXmlImportService importer = mock(FormXmlImportService.class);
        when(importer.importArchive(any(ZipFile.class))).thenAnswer(call -> {
            Path path = Path.of(((ZipFile) call.getArgument(0)).getName());
            staged.set(path);
            assertThat(path).isNotEqualTo(upload);
            // Linux permits unlinking the open ZIP. An owned nonempty directory makes the
            // production cleanup operation fail with a real filesystem IOException.
            Files.delete(path);
            Files.createDirectory(path);
            Files.writeString(path.resolve("FAKE-obstruction"), "FAKE");
            return 1;
        });
        registerMock(FormXmlImportService.class, importer);
        var action = newController(FrmXmlUploadController.class);
        action.setFile1(upload.toFile());
        try (var capture = LogCapture.forLogger(FrmXmlUploadController.class)) {
            assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(capture.events()).filteredOn(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                    .singleElement().satisfies(event -> {
                        assertThat(event.getThrown()).isNull();
                        assertThat(event.getMessage().getFormattedMessage()).contains("cleanup", "JVM exit");
                    });
            assertThat(upload).exists();
        } finally {
            if (staged.get() != null) {
                Files.deleteIfExists(staged.get().resolve("FAKE-obstruction"));
                Files.deleteIfExists(staged.get());
            }
        }
    }

    @Test
    void shouldNameTheForm_whenAnArchiveHasRecordsOfAnInstalledForm() throws Exception {
        request.setMethod("POST");
        when(securityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_admin.eform"), eq("w"), isNull())).thenReturn(true);
        Path upload = tempDir.resolve("installed-form.zip");
        try (ZipOutputStream archive = new ZipOutputStream(Files.newOutputStream(upload))) {
            archive.putNextEntry(new ZipEntry("forms.xml"));
            archive.write("<Results/>".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
        }
        var importer = mock(FormXmlImportService.class);
        var refused = mock(FormXmlImportService.NotImportable.class);
        when(refused.table()).thenReturn("formFAKE");
        when(importer.importArchive(any(ZipFile.class))).thenThrow(refused);
        registerMock(FormXmlImportService.class, importer);
        var action = newController(FrmXmlUploadController.class);
        action.setFile1(upload.toFile());

        assertThat(action.execute()).isEqualTo(PageSupport.ERROR);

        assertThat(action.getActionErrors()).singleElement().asString().startsWith("Nothing was imported. The archive has records of formFAKE.").contains("administrator");
    }

    private Path createEFormArchive(String propertiesEntryName) throws Exception {
        Path archive = tempDir.resolve("issue-3071-eform.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(archive))) {
            output.putNextEntry(new ZipEntry(propertiesEntryName));
            output.write("""
                    form.name=Issue 3071 eForm import
                    form.htmlFilename=issue-3071-eform.html
                    form.details=Imported form
                    """.getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
            output.putNextEntry(new ZipEntry("Issue3071/issue-3071-eform.html"));
            output.write("<html><body>Issue 3071 eForm</body></html>".getBytes(StandardCharsets.UTF_8));
            output.closeEntry();
        }
        return archive;
    }

    private static UploadedFile uploadedFile(Path content, String originalName, String contentType) {
        UploadedFile uploadedFile = mock(UploadedFile.class);
        when(uploadedFile.getContent()).thenReturn(content.toFile());
        when(uploadedFile.getOriginalName()).thenReturn(originalName);
        when(uploadedFile.getContentType()).thenReturn(contentType);
        return uploadedFile;
    }
}
