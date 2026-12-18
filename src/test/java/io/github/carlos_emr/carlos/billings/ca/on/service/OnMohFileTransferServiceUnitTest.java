/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

/**
 * Unit tests for {@link OnMohFileTransferService}.
 *
 * @since 2026-12-18
 */
@DisplayName("OnMohFileTransferService Unit Tests")
@Tag("unit")
@Tag("billing")
class OnMohFileTransferServiceUnitTest {

    private final OnMohFileTransferService service = new OnMohFileTransferService();

    @AfterEach
    void clearProperties() {
        CarlosProperties props = CarlosProperties.getInstance();
        for (OnEdtFolder folder : OnEdtFolder.values()) {
            props.remove(folder.getPropertyKey());
        }
    }

    @Test
    void shouldStreamRegularFileWithSecurityHeadersAndAudit_whenInboxDownloadAuthorized(@TempDir Path inbox)
            throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());
        Files.writeString(inbox.resolve("P12345.txt"), "MOH PAYLOAD", StandardCharsets.UTF_8);

        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
            service.streamDownload(loggedInInfo, "inbox", "P12345.txt", response);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Disposition")).contains("attachment").contains("P12345.txt");
            assertThat(response.getContentType()).isEqualTo("application/octet-stream");
            assertThat(response.getContentAsString()).isEqualTo("MOH PAYLOAD");
            logMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo, "MOH file download", "INBOX"));
        }
    }

    @Test
    void shouldRejectDisallowedFoldersAndUnsafeFilenames_whenDownloadRequested(@TempDir Path tempDir)
            throws Exception {
        CarlosProperties.getInstance().setProperty("ONEDT_OUTBOX", tempDir.toString());
        CarlosProperties.getInstance().setProperty("ONEDT_SENT", tempDir.toString());
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", tempDir.toString());
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        for (String[] pair : new String[][]{
            {"outbox", "a.txt"},
            {"sent", "a.txt"},
            {"unknown", "a.txt"},
            {"inbox", ".hidden"},
            {"inbox", "script.SH"},
            {"inbox", "../escape.txt"}
        }) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            service.streamDownload(loggedInInfo, pair[0], pair[1], response);
            assertThat(response.getStatus()).as("pair %s/%s", pair[0], pair[1])
                    .isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    void shouldReturn503WhenFolderUnconfiguredAnd404WhenMissingOrSymlink_withoutAuditLog(@TempDir Path inbox)
            throws Exception {
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        try (MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
            MockHttpServletResponse unconfiguredResp = new MockHttpServletResponse();
            service.streamDownload(loggedInInfo, "inbox", "missing.txt", unconfiguredResp);
            assertThat(unconfiguredResp.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);

            CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());
            MockHttpServletResponse missingResp = new MockHttpServletResponse();
            service.streamDownload(loggedInInfo, "inbox", "missing.txt", missingResp);
            assertThat(missingResp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);

            Path target = inbox.resolve("real.txt");
            Files.writeString(target, "data");
            Files.createSymbolicLink(inbox.resolve("link.txt"), target);
            MockHttpServletResponse linkResp = new MockHttpServletResponse();
            service.streamDownload(loggedInInfo, "inbox", "link.txt", linkResp);
            assertThat(linkResp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);

            logMock.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString()),
                    org.mockito.Mockito.never());
        }
    }

    @Test
    void shouldArchiveRawFilenameWithoutUrlDecodingAndRefuseOverwrite_whenArchivingFiles(@TempDir Path root)
            throws Exception {
        Path inbox = Files.createDirectory(root.resolve("inbox"));
        Path archive = Files.createDirectory(root.resolve("archive"));
        CarlosProperties.getInstance().setProperty("ONEDT_INBOX", inbox.toString());
        CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", archive.toString());

        String rawPlusName = "report+copy.txt";
        Files.writeString(inbox.resolve(rawPlusName), "fresh-bytes");
        Files.writeString(inbox.resolve("collision.txt"), "new-bytes");
        Files.writeString(archive.resolve("collision.txt"), "existing-bytes");

        MockHttpSession session = new MockHttpSession();
        service.archiveFiles(OnEdtFolder.INBOX, List.of(rawPlusName, "collision.txt"), Locale.ENGLISH, session);

        assertThat(Files.exists(inbox.resolve(rawPlusName))).isFalse();
        assertThat(Files.readString(archive.resolve(rawPlusName))).isEqualTo("fresh-bytes");
        assertThat(Files.readString(archive.resolve("collision.txt"))).isEqualTo("existing-bytes");
        assertThat(Files.readString(inbox.resolve("collision.txt"))).isEqualTo("new-bytes");

        List<String> info = WebUtils.popMessages(session, WebUtils.INFO_MESSAGE_SESSION_KEY);
        List<String> errors = WebUtils.popMessages(session, WebUtils.ERROR_MESSAGE_SESSION_KEY);
        assertThat(info).anyMatch(m -> m.contains(rawPlusName));
        assertThat(errors).anyMatch(m -> m.contains("collision.txt"));
    }

    @Test
    void shouldEscapeSingleApostrophesWhilePreservingDoubledOnes_forLocalizedMessageFormat() {
        assertThat(OnMohFilenameValidator.escapeSingleApostrophes("Impossible d'archiver {0}"))
                .isEqualTo("Impossible d''archiver {0}");
        assertThat(OnMohFilenameValidator.escapeSingleApostrophes("Already ''quoted'' {0}"))
                .isEqualTo("Already ''quoted'' {0}");
    }
}
