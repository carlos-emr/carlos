/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.util;

import java.io.IOException;
import java.nio.file.Path;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("BackupDownload authorization")
@Tag("unit")
@Tag("security")
@Isolated
class BackupDownloadUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;

    @Test void shouldKeepRejectedDownloadLogsOnOneLine_whenPeerAddressContainsControlCharacters() throws Exception {
        var request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", "../rejected.txt");
        request.setRemoteAddr("192.0.2.1\r\nforged-entry\u0085\u2028\u2029");
        var response = new MockHttpServletResponse();
        try (var capture = LogCapture.forLogger(BackupDownload.class)) {
            new BackupDownload().service(request, response);
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(capture.messages()).anySatisfy(message -> {
                assertThat(message).contains("BackupDownload rejected invalid filename", "192.0.2.1");
                assertThat(message).doesNotContain("\r", "\n", "\u0085", "\u2028", "\u2029");
            });
        }
    }
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<io.github.carlos_emr.CarlosProperties> config;
    private io.github.carlos_emr.CarlosProperties settings;
    @TempDir private Path tempDir;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        settings = mock(io.github.carlos_emr.CarlosProperties.class);
        config = mockStatic(io.github.carlos_emr.CarlosProperties.class);
        config.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(settings);
        when(settings.getProperty("backup_path")).thenReturn(tempDir.toString());
    }

    @AfterEach
    void tearDown() {
        if (config != null) config.close();
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
    }

    @Test
    @DisplayName("should reject GET when filename is missing")
    void shouldRejectGet_whenFilenameIsMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject GET when sanitized filename is blank")
    void shouldRejectGet_whenSanitizedFilenameIsBlank() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", "///");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject GET when filename is hidden")
    void shouldRejectGet_whenFilenameIsHidden() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", ".env");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @ParameterizedTest
    @DisplayName("should reject GET when filename contains path components")
    @ValueSource(strings = {"../backup.sql", "..\\backup.sql", "/tmp/backup.sql", "bad\u0000name.sql"})
    void shouldRejectGet_whenFilenameContainsPathComponents(String filename) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", filename);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject GET when session is missing")
    void shouldRejectGet_whenSessionIsMissing() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", "backup.sql");
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject GET when logged in info is missing")
    void shouldRejectGet_whenLoggedInInfoIsMissing() throws Exception {
        MockHttpServletRequest request = authorizedRequest();
        HttpSession session = request.getSession();
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(session))
                .thenReturn(null);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager, never()).hasPrivilege(any(), any(), any(), any());
    }

    @Test
    @DisplayName("should reject GET when backup download privilege is missing")
    void shouldRejectGet_whenBackupDownloadPrivilegeIsMissing() throws Exception {
        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.backup"), eq("r"), isNull()))
                .thenReturn(false);

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull());
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin.backup"), eq("r"), isNull());
    }

    @Test
    @DisplayName("should reject GET when privilege check throws security exception")
    void shouldRejectGet_whenPrivilegeCheckThrowsSecurityException() throws Exception {
        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenThrow(new SecurityException("security manager unavailable"));

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(servlet.downloadCalled).isFalse();
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull());
    }

    @Test
    @DisplayName("should download when admin read privilege is granted")
    void shouldDownload_whenAdminReadPrivilegeIsGranted() throws Exception {
        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(servlet.downloadCalled).isTrue();
        assertThat(servlet.bDownloadValue).isTrue();
        assertThat(servlet.downloadDir).isEqualTo(tempDir.toString());
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                loggedInInfo, "BackupDownload", "Authorized download requested"));
        assertThat(servlet.downloadFilename).isEqualTo("backup.sql");
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull());
        verify(securityInfoManager, never()).hasPrivilege(eq(loggedInInfo), eq("_admin.backup"), eq("r"), isNull());
    }

    @Test
    @DisplayName("should use normalized filename when filename contains spaces")
    void shouldUseNormalizedFilename_whenFilenameContainsSpaces() throws Exception {
        MockHttpServletRequest request = requestWithFilenameAndSession("backup final.sql");
        request.getSession().setAttribute("backupfilepath", tempDir.resolve("other").toString());
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(servlet.downloadCalled).isTrue();
        assertThat(servlet.downloadFilename).isEqualTo("backup_final.sql");
    }

    @Test
    @DisplayName("should refuse an absent backup path even with a session directory")
    void shouldRefuseDownload_whenBackupPathIsMissing() throws Exception {
        when(settings.getProperty("backup_path")).thenReturn("  ");
        MockHttpServletRequest request = requestWithFilenameAndSession();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(true);

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(servlet.downloadCalled).isFalse();
        logActionMock.verifyNoInteractions();
    }

    @Test
    @DisplayName("should download when backup read privilege is granted")
    void shouldDownload_whenBackupReadPrivilegeIsGranted() throws Exception {
        MockHttpServletRequest request = authorizedRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RecordingBackupDownload servlet = new RecordingBackupDownload();
        LoggedInInfo loggedInInfo = mockLoggedInInfo(request);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.backup"), eq("r"), isNull()))
                .thenReturn(true);

        servlet.service(request, response);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(servlet.downloadCalled).isTrue();
        assertThat(servlet.bDownloadValue).isTrue();
        assertThat(servlet.downloadDir).isEqualTo(tempDir.toString());
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLogSynchronous(
                loggedInInfo, "BackupDownload", "Authorized download requested"));
        assertThat(servlet.downloadFilename).isEqualTo("backup.sql");
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("r"), isNull());
        verify(securityInfoManager).hasPrivilege(eq(loggedInInfo), eq("_admin.backup"), eq("r"), isNull());
    }

    private MockHttpServletRequest authorizedRequest() {
        MockHttpServletRequest request = requestWithFilenameAndSession();
        request.getSession().setAttribute("backupfilepath", tempDir.resolve("other").toString());
        return request;
    }

    private MockHttpServletRequest requestWithFilenameAndSession() {
        return requestWithFilenameAndSession("backup.sql");
    }

    private MockHttpServletRequest requestWithFilenameAndSession(String filename) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/servlet/BackupDownload");
        request.addParameter("filename", filename);
        request.getSession();
        return request;
    }

    private LoggedInInfo mockLoggedInInfo(MockHttpServletRequest request) {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        HttpSession session = request.getSession();
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(session))
                .thenReturn(loggedInInfo);
        return loggedInInfo;
    }

    /**
     * Test spy that records download parameters without touching the filesystem.
     */
    private static final class RecordingBackupDownload extends BackupDownload {
        private boolean downloadCalled;
        private boolean bDownloadValue;
        private String downloadDir;
        private String downloadFilename;

        @Override
        public void download(boolean bDownload, HttpServletResponse res, String dir, String filename)
                throws IOException {
            downloadCalled = true;
            bDownloadValue = bDownload;
            downloadDir = dir;
            downloadFilename = filename;
        }
    }
}
