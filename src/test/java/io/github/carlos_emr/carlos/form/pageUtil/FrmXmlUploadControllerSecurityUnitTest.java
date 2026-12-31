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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.model.EForm;
import io.github.carlos_emr.carlos.eform.EFormExportZip;
import io.github.carlos_emr.carlos.eform.EFormImageFolder;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.eform.service.EFormArchiveService;
import io.github.carlos_emr.carlos.form.service.FormArchiveImportService;
import io.github.carlos_emr.carlos.form.service.FormXmlImportService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Import of an archive of forms")
@Tag("unit")
@Tag("form")
@Tag("security")
class FrmXmlUploadControllerSecurityUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/WEB-INF/jsp/form/formXmlUpload.jsp";
    private static final String DONE = "/WEB-INF/jsp/form/formXmlUploadSuccess.jsp";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final EFormDao eforms = mock(EFormDao.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private FormXmlImportService records = mock(FormXmlImportService.class);
    private PageServletFixture pages;

    @TempDir
    Path directory;

    @BeforeEach
    void setUp() {
        when(rights.hasPrivilege(any(), eq("_admin.eform"), eq("w"), isNull())).thenReturn(true);
        registerMock(EFormDao.class, eforms);
        when(eforms.findMaxIdForActiveForm(any())).thenReturn(null);
        when(transactions.getTransaction(any())).thenAnswer(_ -> new SimpleTransactionStatus());
        doAnswer(stored -> {
            ReflectionTestUtils.setField(stored.<EForm>getArgument(0), "id", 1);
            return null;
        }).when(eforms).persist(any(EForm.class));
        pages = PageServletFixture.with(rights, FrmXmlUploadController.class,
                () -> new FrmXmlUploadController(new FormArchiveImportService(records, new EFormArchiveService(transactions))));
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    /** A form as a browser sends it, with this file, or without one if there is no name. */
    private MockHttpServletRequest upload(String name, byte[] content) {
        MockHttpServletRequest request = pages.signedIn("POST", "/form/xmlUpload");
        request.setContentType(PostedForm.TYPE);
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (name != null) {
            body.writeBytes(("--" + PostedForm.BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file1\"; filename=\"" + name
                    + "\"\r\nContent-Type: application/zip\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            body.writeBytes(content);
            body.writeBytes("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        body.writeBytes(PostedForm.body());
        request.setContent(body.toByteArray());
        return request;
    }

    private static byte[] zip(String... namesAndTexts) throws IOException {
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(content)) {
            for (int entry = 0; entry < namesAndTexts.length; entry += 2) {
                archive.putNextEntry(new ZipEntry(namesAndTexts[entry]));
                archive.write(namesAndTexts[entry + 1].getBytes(StandardCharsets.UTF_8));
                archive.closeEntry();
            }
        }
        return content.toByteArray();
    }

    private static byte[] eFormArchive(String description) throws IOException {
        return zip(description, """
                form.name=Issue 3071 eForm import
                form.htmlFilename=issue-3071-eform.html
                form.details=Imported form
                """, "Issue3071/issue-3071-eform.html", "<html><body>Issue 3071 eForm</body></html>");
    }

    private void assertRefused(MockHttpServletRequest request, String... reasons) throws Exception {
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo(PAGE);
        assertThat(request.getAttribute("actionErrors")).asInstanceOf(
                org.assertj.core.api.InstanceOfAssertFactories.list(String.class)).containsExactly(reasons);
    }

    @Test
    void shouldAnswerPostOnly_forAnImport() throws Exception {
        for (String method : List.of("GET", "HEAD", "post")) {
            MockHttpServletResponse response = pages.send(pages.signedIn(method, "/form/xmlUpload"));

            assertThat(response.getStatus()).as(method).isEqualTo(405);
            assertThat(response.getHeader("Allow")).as(method).isEqualTo("POST");
        }
        verifyNoInteractions(rights, records, eforms);
    }

    @Test
    void shouldShowThePage_forGetAndHead() throws Exception {
        for (String method : List.of("GET", "HEAD")) {
            assertThat(pages.send(pages.signedIn(method, "/form/formXmlUpload")).getForwardedUrl()).isEqualTo(PAGE);
        }
        assertThat(pages.send(pages.signedIn("POST", "/form/formXmlUpload")).getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @CsvSource({"GET,/form/formXmlUpload", "POST,/form/xmlUpload"})
    void shouldRefuse_withoutTheRightOfAnAdministrator(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_admin.eform"), eq("w"), isNull())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq("_form"), any(), isNull())).thenReturn(true);

        assertThat(pages.send(pages.signedIn(method, address)).getStatus()).isEqualTo(403);
        assertThat(pages.send(pages.request(method, address)).getStatus()).as("nobody is signed in").isEqualTo(403);

        verify(rights, never()).hasPrivilege(any(), eq("_form"), any(), any());
        verifyNoInteractions(records, eforms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin.eform", "_admin"})
    void shouldLetIn_withEitherRight(String right) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(false);
        when(rights.hasPrivilege(any(), eq(right), eq("w"), isNull())).thenReturn(true);

        assertThat(pages.send(pages.signedIn("GET", "/form/formXmlUpload")).getForwardedUrl()).isEqualTo(PAGE);
        assertRefused(upload(".hidden.zip", zip()), PathValidationUtils.INVALID_FILENAME_MESSAGE);

        verifyNoInteractions(records, eforms);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Issue3071/eform.properties", "Issue3071\\EForm.Properties", "eform.properties"})
    void shouldStoreAnEFormInTheLibrary_whereverItsDescriptionLies(String description) throws Exception {
        try (MockedStatic<EFormImageFolder> images = mockStatic(EFormImageFolder.class)) {
            images.when(EFormImageFolder::getImageFolder).thenReturn(directory.toFile());

            assertThat(pages.send(upload("forms.zip", eFormArchive(description))).getForwardedUrl()).isEqualTo(DONE);
        }

        verify(eforms).persist(org.mockito.ArgumentMatchers.<EForm>argThat(eform ->
                "Issue 3071 eForm import".equals(eform.getFormName())
                        && "issue-3071-eform.html".equals(eform.getFileName())
                        && "<html><body>Issue 3071 eForm</body></html>".equals(eform.getFormHtml())
                        && eform.isCurrent()));
        verify(transactions).commit(any());
        verifyNoInteractions(records);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "true | Unable to import form data. Check the archive and retry.",
            "false | The archive contains no form data files."})
    void shouldNameTheReason_whenAnArchiveHasNoRecord(boolean invalidEntry, String reason) throws Exception {
        records = new FormXmlImportService(mock(EncounterFormDao.class), mock(OriginalFormTable.class));

        assertRefused(upload("legacy.zip", invalidEntry ? zip("invalid.xml", "<Results/>") : zip()), reason);

        verify(eforms, never()).persist(any(EForm.class));
    }

    @Test
    void shouldSaySo_whenThereIsNoArchive() throws Exception {
        String reason = "Unable to import form data. Check the archive and retry.";

        assertRefused(upload(null, null), reason);
        assertRefused(upload("forms.zip", "FAKE non-ZIP".getBytes(StandardCharsets.UTF_8)), reason);

        verifyNoInteractions(records, eforms);
    }

    @Test
    void shouldSaySo_whenAnEFormCannotBeStored() throws Exception {
        try (MockedStatic<EFormImageFolder> images = mockStatic(EFormImageFolder.class);
             LogCapture log = LogCapture.forLogger(FormArchiveImportService.class)) {
            images.when(EFormImageFolder::getImageFolder).thenThrow(new IOException("FAKE path of a file"));

            assertRefused(upload("forms.zip", eFormArchive("Issue3071/eform.properties")), "Unable to import eForm archive.");

            assertThat(log.messages()).singleElement().asString().contains("IOException").doesNotContain("FAKE path");
        }
        verify(eforms, never()).persist(any(EForm.class));
    }

    @Test
    void shouldRefuseTheArchive_whenAnEntryLeavesItsFolder() throws Exception {
        byte[] archive = zip("Issue3071/eform.properties", "form.name=Path Traversal\n", "../evil.txt", "payload");
        try (MockedStatic<EFormImageFolder> images = mockStatic(EFormImageFolder.class)) {
            images.when(EFormImageFolder::getImageFolder).thenReturn(directory.toFile());

            assertThat(pages.send(upload("forms.zip", archive)).getStatus()).isEqualTo(403);
        }
        verify(eforms, never()).persist(any(EForm.class));
    }

    @Test
    void shouldNameTheForm_whenAnArchiveHasRecordsOfAnInstalledForm() throws Exception {
        var refused = mock(FormXmlImportService.NotImportable.class);
        when(refused.table()).thenReturn("formFAKE");
        when(records.importArchive(any(ZipFile.class))).thenThrow(refused);

        assertRefused(upload("forms.zip", zip("forms.xml", "<Results/>")), "Nothing was imported. The archive has records of "
                + "formFAKE. CARLOS now keeps this form in another way, so its records cannot be imported here. Remove them "
                + "from the archive, or ask your CARLOS administrator.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"stored", "empty", "unreadable", "refused"})
    void shouldRemoveItsCopyOfTheArchive_afterRecords(String outcome) throws Exception {
        AtomicReference<Path> copy = new AtomicReference<>();
        when(records.importArchive(any(ZipFile.class))).thenAnswer(call -> {
            copy.set(Path.of(call.<ZipFile>getArgument(0).getName()));
            assertThat(copy.get()).exists();
            return switch (outcome) {
                case "unreadable" -> throw new IOException("FAKE failure of a file");
                case "refused" -> throw new IllegalArgumentException("FAKE refusal");
                case "stored" -> 1;
                default -> 0;
            };
        });

        MockHttpServletResponse response = pages.send(upload("forms.zip", zip("forms.xml", "<Results/>")));

        assertThat(response.getStatus()).isEqualTo("unreadable".equals(outcome) ? 500 : 200);
        if (!"unreadable".equals(outcome)) {
            assertThat(response.getForwardedUrl()).isEqualTo("stored".equals(outcome) ? DONE : PAGE);
        }
        assertThat(copy.get()).isNotNull().doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"stored", "refused", "security"})
    void shouldRemoveItsCopyOfTheArchive_afterEForms(String outcome) throws Exception {
        AtomicReference<Path> copy = new AtomicReference<>();
        try (MockedStatic<PathValidationUtils> files = mockStatic(PathValidationUtils.class, call -> {
                 Object result = call.callRealMethod();
                 if ("createSecureTempFile".equals(call.getMethod().getName())) {
                     copy.set(((File) result).toPath());
                 }
                 return result;
             });
             var _ = mockConstruction(EFormExportZip.class, (importer, _) ->
                     when(importer.importForm(any(InputStream.class))).thenAnswer(_ -> {
                         assertThat(copy.get()).exists();
                         return switch (outcome) {
                             case "security" -> throw new SecurityException("FAKE refusal");
                             case "refused" -> List.of("FAKE reason");
                             default -> List.of();
                         };
                     }))) {
            MockHttpServletRequest request = upload("forms.zip", eFormArchive("eform.properties"));

            switch (outcome) {
                case "security" -> assertThat(pages.send(request).getStatus()).isEqualTo(403);
                case "refused" -> assertRefused(request, "FAKE reason");
                default -> assertThat(pages.send(request).getForwardedUrl()).isEqualTo(DONE);
            }

            files.verify(() -> PathValidationUtils.createSecureTempFile("tmp", ".zip"));
            assertThat(copy.get()).isNotNull().doesNotExist();
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldKeepTheImport_whenItsCopyOfTheArchiveCannotBeRemoved() throws Exception {
        AtomicReference<Path> copy = new AtomicReference<>();
        when(records.importArchive(any(ZipFile.class))).thenAnswer(call -> {
            Path path = Path.of(call.<ZipFile>getArgument(0).getName());
            copy.set(path);
            // Linux permits unlinking the open ZIP. An owned nonempty directory makes the
            // production cleanup operation fail with a real filesystem IOException.
            Files.delete(path);
            Files.createDirectory(path);
            Files.writeString(path.resolve("FAKE-obstruction"), "FAKE");
            return 1;
        });
        try (LogCapture log = LogCapture.forLogger(FormArchiveImportService.class)) {
            assertThat(pages.send(upload("forms.zip", zip("forms.xml", "<Results/>"))).getForwardedUrl()).isEqualTo(DONE);

            assertThat(log.events()).filteredOn(event -> event.getLevel() == Level.WARN).singleElement()
                    .satisfies(event -> {
                        assertThat(event.getThrown()).isNull();
                        assertThat(event.getMessage().getFormattedMessage()).contains("cleanup", "JVM exit");
                    });
        } finally {
            if (copy.get() != null) {
                Files.deleteIfExists(copy.get().resolve("FAKE-obstruction"));
                Files.deleteIfExists(copy.get());
            }
        }
    }
}
