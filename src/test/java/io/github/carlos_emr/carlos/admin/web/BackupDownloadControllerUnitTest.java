/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader.BackupFile;
import io.github.carlos_emr.carlos.admin.service.BackupFileLoader.Backups;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("Backups of the server")
@Tag("unit")
@Tag("fast")
@Tag("admin")
class BackupDownloadControllerUnitTest extends CarlosUnitTestBase {

    private static final String PAGE = "/admin/ViewAdminBackupDownload";
    private static final String DOWNLOAD = "/servlet/BackupDownload";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final BackupFileLoader backups = spy(new BackupFileLoader());
    private PageServletFixture servlet;
    private String configuredBefore;

    @TempDir
    private Path directory;

    @BeforeEach
    void startServlet() {
        configuredBefore = CarlosProperties.getInstance().getProperty("backup_path");
        configure(directory.toString());
        servlet = PageServletFixture.with(rights, BackupDownloadController.class,
                () -> new BackupDownloadController(backups));
    }

    @AfterEach
    void stopServlet() {
        configure(configuredBefore);
        servlet.close();
    }

    private static void configure(String path) {
        if (path == null) {
            CarlosProperties.getInstance().remove("backup_path");
        } else {
            CarlosProperties.getInstance().setProperty("backup_path", path);
        }
    }

    private void grant(String object) {
        when(rights.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.backup"})
    void shouldListTheBackups_withEitherRight(String object) throws Exception {
        grant(object);
        Backups stored = new Backups(List.of(new BackupFile("FAKE.sql", 10)), null, "/FAKE");
        doReturn(stored).when(backups).list();
        MockHttpServletRequest request = servlet.signedIn("GET", PAGE);

        assertThat(servlet.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/adminbackupdownload.jsp");

        assertThat(request.getAttribute("backups")).isSameAs(stored);
    }

    @Test
    void shouldListNothing_withoutTheRight() throws Exception {
        assertThat(servlet.send(servlet.signedIn("GET", PAGE)).getStatus()).isEqualTo(403);

        verifyNoInteractions(backups);
    }

    @Test
    void shouldRefuseAPost_toThePage() throws Exception {
        grant("_admin");

        MockHttpServletResponse response = servlet.send(servlet.signedIn("POST", PAGE));

        assertThat(response.getStatus()).isEqualTo(405);
    }

    private MockHttpServletResponse download(String filename) throws Exception {
        MockHttpServletRequest request = servlet.signedIn("GET", DOWNLOAD);
        if (filename != null) {
            request.setParameter("filename", filename);
        }
        return servlet.send(request);
    }

    private void verifyAuditedDownload(String filename) {
        logActionMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), eq("BackupDownload"),
                eq("Authorized download requested: " + filename)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.backup"})
    void shouldSendTheBackup_withEitherRight(String object) throws Exception {
        grant(object);
        byte[] content = {0, 1, (byte) 255, 10};
        Files.write(directory.resolve("FAKE-backup.sql"), content);

        MockHttpServletResponse response = download("FAKE-backup.sql");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsByteArray()).containsExactly(content);
        assertThat(response.getContentType()).startsWith("application/octet-stream");
        assertThat(response.getContentLengthLong()).isEqualTo(content.length);
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"FAKE-backup.sql\"");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        verifyAuditedDownload("FAKE-backup.sql");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE backup (1).sql.gz", "FAKE-sauvegarde-d\u00e9cembre.sql"})
    void shouldSendTheBackup_underTheNameThatThePageLists(String filename) throws Exception {
        grant("_admin");
        Files.write(directory.resolve(filename), new byte[] {1, 2});

        assertThat(backups.list().files()).extracting(BackupFile::name).containsExactly(filename);
        assertThat(download(filename).getContentAsByteArray()).containsExactly(1, 2);
    }

    @Test
    void shouldSendNothing_withoutTheRight() throws Exception {
        Files.write(directory.resolve("FAKE-backup.sql"), new byte[] {1});

        MockHttpServletResponse response = download("FAKE-backup.sql");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        verifyNoInteractions(backups);
        logActionMock.verifyNoInteractions();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {" ", "///", ".env", "../FAKE-backup.sql", "..\\FAKE-backup.sql", "/tmp/FAKE-backup.sql",
            "FAKE\0backup.sql", "FAKE-backup.jsp"})
    void shouldAnswerBadRequest_toANameNoBackupCanHave(String filename) throws Exception {
        grant("_admin");

        MockHttpServletResponse response = download(filename);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldKeepRejectedDownloadLogsOnOneLine_whenPeerAddressContainsControlCharacters() throws Exception {
        grant("_admin");
        MockHttpServletRequest request = servlet.signedIn("GET", DOWNLOAD);
        request.setParameter("filename", "../FAKE-rejected.txt");
        request.setRemoteAddr("192.0.2.1\r\nforged-entry\u0085\u2028\u2029");

        try (LogCapture log = LogCapture.forLogger(BackupDownloadController.class)) {
            assertThat(servlet.send(request).getStatus()).isEqualTo(400);

            assertThat(log.messages()).singleElement().asString()
                    .startsWith("Refused the name of a backup, asked for from 192.0.2.1")
                    .doesNotContain("\r", "\n", "\u0085", "\u2028", "\u2029", "FAKE-rejected");
        }
    }

    @Test
    void shouldAnswerNotFound_whenTheBackupIsGone() throws Exception {
        grant("_admin");

        MockHttpServletResponse response = download("FAKE-missing.sql");

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
        verifyAuditedDownload("FAKE-missing.sql");
    }

    @Test
    void shouldAnswerNotFound_whenTheDirectoryIsGone() throws Exception {
        grant("_admin");
        configure(directory.resolve("FAKE-missing").toString());

        assertThat(download("FAKE-backup.sql").getStatus()).isEqualTo(404);
    }

    @Test
    void shouldAnswerServiceUnavailable_withoutADirectory() throws Exception {
        grant("_admin");
        configure("  ");

        assertThat(download("FAKE-backup.sql").getStatus()).isEqualTo(503);

        logActionMock.verifyNoInteractions();
    }
}
