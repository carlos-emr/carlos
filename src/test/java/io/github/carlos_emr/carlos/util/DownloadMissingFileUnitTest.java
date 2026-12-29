/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingFilenameImportDao;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnFileAccessService;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Exercises both public download servlets with real filesystem IO. */
@Tag("unit")
@Tag("security")
@Isolated
class DownloadMissingFileUnitTest extends CarlosUnitTestBase {
    @TempDir
    Path directory;

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReturnNotFoundWithoutAttachmentHeaders_whenAnAuthorizedFileIsMissing(boolean backup) throws Exception {
        var response = download(backup, "missing.txt");
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Content-Length")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldStreamTheExistingFile_whenTheCallerIsAuthorized(boolean backup) throws Exception {
        byte[] bytes = new byte[] {0, 1, (byte) 255, 10};
        Files.write(directory.resolve("report.bin"), bytes);
        var response = download(backup, "report.bin");
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"report.bin\"");
        assertThat(response.getHeader("Content-Length")).isEqualTo("4");
        assertThat(response.getContentAsByteArray()).containsExactly(bytes);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldRefuseDownload_whenTheDirectoryCannotBeCanonicalized(boolean backup) throws Exception {
        var response = download(backup, "missing.txt", directory + "\u0000unavailable");
        // BackupDownload validates the configured root before opening any file.
        assertThat(response.getStatus()).isEqualTo(backup ? 403 : 404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldReturnNotFound_whenTheBillingDirectoryCannotBeCanonicalized() throws Exception {
        var config = mock(CarlosProperties.class);
        when(config.getProperty("HOME_DIR")).thenReturn(directory + "\u0000unavailable");
        try (var properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(config);
            var response = download(false, "missing.txt");
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getHeader("Content-Disposition")).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldReportUnavailableStorage_whenTheDirectoryDisappears(boolean backup) throws Exception {
        Path missingDirectory = Files.createDirectory(directory.resolve("FAKE-private-mount"));
        Files.delete(missingDirectory);
        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            var response = download(backup, "missing.txt", missingDirectory.toString());
            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getHeader("Content-Length")).isNull();
            assertThat(response.getContentAsByteArray()).isEmpty();
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(missingDirectory.toFile().getCanonicalFile()));
        }
    }

    @Test
    void shouldRetainTheInvalidDirectoryRefusal_whenTheSessionNamesARegularFile() throws Exception {
        Path configuredFile = Files.createFile(directory.resolve("FAKE-configured-file"));
        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            var response = download(false, "missing.txt", configuredFile.toString());
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            warnings.verifyNoInteractions();
        }
    }

    private MockHttpServletResponse download(boolean backup, String filename) throws Exception {
        return download(backup, filename, directory.toString());
    }

    private MockHttpServletResponse download(boolean backup, String filename, String serverDirectory) throws Exception {
        var security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        var fileAccess = mock(BillingOnFileAccessService.class);
        registerMock(BillingOnFileAccessService.class, fileAccess);
        when(fileAccess.downloadAccess(any(), any(), anyBoolean()))
                .thenReturn(BillingOnFileAccessService.DownloadAccess.GRANTED);
        registerMock(BillingFilenameImportDao.class, mock(BillingFilenameImportDao.class));
        var request = new MockHttpServletRequest("GET", backup ? "/servlet/BackupDownload" : "/servlet/OscarDownload");
        request.addParameter("filename", filename);
        request.addParameter("homepath", "ohipdownload");
        var session = request.getSession();
        session.setAttribute("user", "999998");
        session.setAttribute("backupfilepath", directory.resolve("ignored-session-path").toString());
        session.setAttribute("ohipdownload", serverDirectory);
        var response = new MockHttpServletResponse();
        CarlosProperties props = CarlosProperties.getInstance();
        String oldHome = props != null ? props.getProperty("HOME_DIR") : null;
        String oldRegion = props != null ? props.getProperty("billregion") : null;
        String oldBackup = props != null ? props.getProperty("backup_path") : null;
        boolean realProps = props != null && !org.mockito.Mockito.mockingDetails(props).isMock();
        if (realProps) {
            props.setProperty("HOME_DIR", directory.toString());
            props.setProperty("billregion", "ON");
            if (backup) props.setProperty("backup_path", serverDirectory);
        }
        try (var info = mockStatic(LoggedInInfo.class)) {
            info.when(() -> LoggedInInfo.getLoggedInInfoFromSession(session)).thenReturn(mock(LoggedInInfo.class));
            GenericDownload servlet = backup ? new BackupDownload() : new OscarDownload();
            servlet.service(request, response);
        } finally {
            if (realProps) {
                if (backup) {
                    if (oldBackup == null) props.remove("backup_path");
                    else props.setProperty("backup_path", oldBackup);
                }
                if (oldHome == null) {
                    props.remove("HOME_DIR");
                } else {
                    props.setProperty("HOME_DIR", oldHome);
                }
                if (oldRegion == null) {
                    props.remove("billregion");
                } else {
                    props.setProperty("billregion", oldRegion);
                }
            }
        }
        return response;
    }
}
