/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.CarlosProperties;
import org.junit.jupiter.api.Test;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Exercises the download of a backup with real filesystem IO. */
@Tag("unit")
@Tag("security")
@Isolated
class DownloadMissingFileUnitTest extends CarlosUnitTestBase {
    @TempDir
    Path directory;

    @Test
    void shouldReturnNotFoundWithoutAttachmentHeaders_whenAnAuthorizedFileIsMissing() throws Exception {
        var response = download("missing.txt");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Content-Length")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldStreamTheExistingFile_whenTheCallerIsAuthorized() throws Exception {
        byte[] bytes = new byte[] {0, 1, (byte) 255, 10};
        Files.write(directory.resolve("report.bin"), bytes);
        var response = download("report.bin");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"report.bin\"");
        assertThat(response.getHeader("Content-Length")).isEqualTo("4");
        assertThat(response.getContentAsByteArray()).containsExactly(bytes);
    }

    @Test
    void shouldRefuseDownload_whenTheDirectoryCannotBeCanonicalized() throws Exception {
        var response = download("missing.txt", directory + "\u0000unavailable");
        // BackupDownload validates the configured root before opening any file.
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldReportUnavailableStorage_whenTheDirectoryDisappears() throws Exception {
        Path missingDirectory = Files.createDirectory(directory.resolve("FAKE-private-mount"));
        Files.delete(missingDirectory);
        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            var response = download("missing.txt", missingDirectory.toString());
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getHeader("Content-Length")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(missingDirectory.toFile().getCanonicalFile()));
        }
    }

    private MockHttpServletResponse download(String filename) throws Exception {
        return download(filename, directory.toString());
    }

    private MockHttpServletResponse download(String filename, String serverDirectory) throws Exception {
        var security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", filename);
        var session = request.getSession();
        session.setAttribute("user", "999998");
        session.setAttribute("backupfilepath", directory.resolve("ignored-session-path").toString());
        var response = new MockHttpServletResponse();
        CarlosProperties props = CarlosProperties.getInstance();
        Object oldBackup = props.setProperty("backup_path", serverDirectory);
        try (var info = mockStatic(LoggedInInfo.class)) {
            info.when(() -> LoggedInInfo.getLoggedInInfoFromSession(session)).thenReturn(mock(LoggedInInfo.class));
            new BackupDownload().service(request, response);
        } finally {
            if (oldBackup == null) props.remove("backup_path");
            else props.put("backup_path", oldBackup);
        }
        return response;
    }
}
