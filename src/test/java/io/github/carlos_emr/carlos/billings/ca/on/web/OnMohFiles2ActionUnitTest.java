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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.dto.OnMohFileEntryDto;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

/**
 * Clean-room unit tests for {@link OnMohFiles2Action}, {@link OnMohFileTransferService},
 * and {@link OnMohFilesViewModelAssembler}.
 *
 * @since 2026-12-18
 */
@DisplayName("OnMohFiles2Action Unit Tests")
@Tag("unit")
class OnMohFiles2ActionUnitTest extends CarlosUnitTestBase {

    @TempDir
    Path tempDir;

    private Path inboxDir;
    private Path archiveDir;
    private Path outboxDir;
    private Path sentDir;
    private String origInbox;
    private String origArchive;
    private String origOutbox;
    private String origSent;
    private String origProjectHome;

    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;
    private OnMohFileTransferService transferService;
    private OnMohFiles2Action action;

    @BeforeEach
    void setUp() throws Exception {
        inboxDir = Files.createDirectory(tempDir.resolve("inbox"));
        archiveDir = Files.createDirectory(tempDir.resolve("archive"));
        outboxDir = Files.createDirectory(tempDir.resolve("outbox"));
        sentDir = Files.createDirectory(tempDir.resolve("sent"));

        CarlosProperties props = CarlosProperties.getInstance();
        origInbox = props.getProperty("ONEDT_INBOX");
        origArchive = props.getProperty("ONEDT_ARCHIVE");
        origOutbox = props.getProperty("ONEDT_OUTBOX");
        origSent = props.getProperty("ONEDT_SENT");
        origProjectHome = props.getProperty("project_home");

        props.setProperty("ONEDT_INBOX", inboxDir.toString());
        props.setProperty("ONEDT_ARCHIVE", archiveDir.toString());
        props.setProperty("ONEDT_OUTBOX", outboxDir.toString());
        props.setProperty("ONEDT_SENT", sentDir.toString());
        props.setProperty("project_home", "carlos");

        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);

        transferService = new OnMohFileTransferService();
        action = new OnMohFiles2Action(
                securityInfoManager,
                transferService,
                new OnMohFilesViewModelAssembler(transferService));
    }

    @AfterEach
    void tearDown() {
        restoreProperty("ONEDT_INBOX", origInbox);
        restoreProperty("ONEDT_ARCHIVE", origArchive);
        restoreProperty("ONEDT_OUTBOX", origOutbox);
        restoreProperty("ONEDT_SENT", origSent);
        restoreProperty("project_home", origProjectHome);
    }

    @Test
    void shouldRejectWithoutAdminBillingWritePrivilege() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    void shouldListVisibleFilesSortedNewestFirstAndExcludeHiddenScriptsAndDirectories() throws Exception {
        Path older = Files.writeString(inboxDir.resolve("E001.txt"), "old", StandardCharsets.UTF_8);
        Path newer = Files.writeString(inboxDir.resolve("L002.xml"), "new", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve(".hidden"), "skip", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("helper.sh"), "skip", StandardCharsets.UTF_8);
        Files.createDirectory(inboxDir.resolve("subdir"));

        Files.setLastModifiedTime(older, FileTime.from(Instant.parse("2026-01-01T10:00:00Z")));
        Files.setLastModifiedTime(newer, FileTime.from(Instant.parse("2026-06-15T10:00:00Z")));

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "999998");
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(session.getAttribute("backupfilepath")).isNull();
        assertThat(request.getAttribute("__roleName")).isEqualTo("admin,999998");
        OnMohFilesViewModel model = (OnMohFilesViewModel) request.getAttribute("mohModel");
        assertThat(model.getSelectedFolder()).isEqualTo("INBOX");
        assertThat(model.isInbox()).isTrue();
        assertThat(model.isProvidesAccessToFiles()).isTrue();
        assertThat(model.getProjectHome()).isEqualTo("carlos");
        assertThat(model.getFiles())
                .extracting(OnMohFileEntryDto::getDisplayName)
                .containsExactly("L002.xml", "E001.txt");
    }

    @Test
    void shouldRejectNonPostMutationWith405AndAllowPostHeader() throws Exception {
        Files.writeString(inboxDir.resolve("E100.txt"), "body", StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "inbox");
        request.setParameter("mohFile", "E100.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        assertThat(response.getErrorMessage()).isEqualTo("POST required for MOH file mutation");
        assertThat(Files.exists(inboxDir.resolve("E100.txt"))).isTrue();
        assertThat(Files.exists(archiveDir.resolve("E100.txt"))).isFalse();
    }

    @Test
    void shouldStreamDownloadWithSecurityHeadersAndAuditLogForInboxAndArchive() throws Exception {
        byte[] content = "synthetic-moh-report".getBytes(StandardCharsets.UTF_8);
        Files.write(archiveDir.resolve("P123.txt"), content);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "archive");
        request.setParameter("download", "P123.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            String result = action.execute();

            assertThat(result).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Disposition")).contains("attachment").contains("P123.txt");
            assertThat(response.getContentType()).isEqualTo("application/octet-stream");
            assertThat(response.getContentAsByteArray()).isEqualTo(content);
            logActionMock.verify(() -> LogAction.addLogSynchronous(loggedInInfo, "MOH file download", "ARCHIVE"));
        }
    }

    @Test
    void shouldRejectDisallowedDownloadFoldersFilesSymlinksAndUnconfiguredRoot() throws Exception {
        Files.writeString(outboxDir.resolve("H001.txt"), "out", StandardCharsets.UTF_8);
        Files.writeString(sentDir.resolve("H002.txt"), "sent", StandardCharsets.UTF_8);
        Path outside = Files.writeString(tempDir.resolve("outside.txt"), "secret", StandardCharsets.UTF_8);
        Path inside = Files.writeString(inboxDir.resolve("inside.txt"), "regular", StandardCharsets.UTF_8);
        Files.createSymbolicLink(inboxDir.resolve("escape-link.txt"), outside);
        Files.createSymbolicLink(inboxDir.resolve("internal-link.txt"), inside);

        assertDownloadStatus("outbox", "H001.txt", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("sent", "H002.txt", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("inbox", ".secret", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("inbox", "run.sh", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("inbox", "../outside.txt", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("inbox", "escape-link.txt", HttpServletResponse.SC_BAD_REQUEST);
        assertDownloadStatus("inbox", "missing.txt", HttpServletResponse.SC_NOT_FOUND);
        assertDownloadStatus("inbox", "internal-link.txt", HttpServletResponse.SC_NOT_FOUND);

        CarlosProperties.getInstance().remove("ONEDT_INBOX");
        assertDownloadStatus("inbox", "any.txt", HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }

    @Test
    void shouldArchiveSelectedFilesAndRecordSessionMessagesOnPost() throws Exception {
        Files.writeString(inboxDir.resolve("R001.txt"), "payload", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("control.txt"), "untouched", StandardCharsets.UTF_8);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "inbox");
        request.setParameter("mohFile", new String[] {"R001.txt", "missing.txt"});
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(Files.exists(inboxDir.resolve("R001.txt"))).isFalse();
        assertThat(Files.readString(archiveDir.resolve("R001.txt"), StandardCharsets.UTF_8)).isEqualTo("payload");
        assertThat(Files.readString(inboxDir.resolve("control.txt"), StandardCharsets.UTF_8)).isEqualTo("untouched");

        ArrayList<String> infos = WebUtils.popInfoMessages(request.getSession());
        ArrayList<String> errors = WebUtils.popErrorMessages(request.getSession());
        assertThat(infos).containsExactly("Archived file R001.txt successfully.");
        assertThat(errors).containsExactly("Unable to find file missing.txt.");
    }

    @Test
    void shouldRejectBlankOrUnknownFolderWithoutFallingBackToInboxDuringPostMutation() throws Exception {
        Files.writeString(inboxDir.resolve("keep.txt"), "keep", StandardCharsets.UTF_8);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "bogus");
        request.setParameter("mohFile", "keep.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(Files.exists(inboxDir.resolve("keep.txt"))).isTrue();
        assertThat(Files.exists(archiveDir.resolve("keep.txt"))).isFalse();
        assertThat(WebUtils.popErrorMessages(request.getSession())).containsExactly("Invalid folder selection.");
    }

    @Test
    void shouldUnzipValidXmlArchiveAndBlockTraversalOnPost() throws Exception {
        Path zipPath = inboxDir.resolve("L1OU_BATCH.zip");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("L1OU_REPORT"));
            zos.write("<REPORT/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        Files.write(zipPath, baos.toByteArray());

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "inbox");
        request.setParameter("unzipfile", "L1OU_BATCH.zip");
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(Files.exists(inboxDir.resolve("L1OU_REPORT.xml"))).isTrue();
        assertThat(WebUtils.popInfoMessages(request.getSession()))
                .containsExactly("Extracted file L1OU_BATCH.zip successfully.");

        MockHttpServletRequest badReq = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        badReq.setParameter("folder", "inbox");
        badReq.setParameter("unzipfile", "../escape.zip");
        MockHttpServletResponse badResp = new MockHttpServletResponse();
        executeAction(badReq, badResp);
        OnMohFilesViewModel badModel = (OnMohFilesViewModel) badReq.getAttribute("mohModel");
        assertThat(badModel.getUnzipMessage()).isEqualTo("(Blocked: invalid file path)");
    }

    @Test
    void shouldEscapeSingleApostrophesWhilePreservingDoubledApostrophesInMessageFormat() {
        assertThat(OnMohFileTransferService.formatPattern("Impossible d'archiver {0}.", Locale.FRENCH, "R01.txt"))
                .isEqualTo("Impossible d'archiver R01.txt.");
        assertThat(OnMohFileTransferService.formatPattern("Can''t archive {0}.", Locale.ENGLISH, "R01.txt"))
                .isEqualTo("Can't archive R01.txt.");
    }

    @Test
    void shouldPropagateNonSecurityExceptionInEdtContainmentCheck() {
        assertThatThrownBy(() -> transferService.isInConfiguredEdtFolder(null))
                .isInstanceOf(NullPointerException.class);
        assertThat(transferService.isInConfiguredEdtFolder(new File(tempDir.resolve("outside.txt").toString())))
                .isFalse();
    }

    private void assertDownloadStatus(String folder, String filename, int expectedStatus) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", folder);
        request.setParameter("download", filename);
        MockHttpServletResponse response = new MockHttpServletResponse();
        String result = executeAction(request, response);
        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(expectedStatus);
    }

    private String executeAction(MockHttpServletRequest request, MockHttpServletResponse response) throws Exception {
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            return action.execute();
        }
    }

    private static void restoreProperty(String key, String previous) {
        if (previous == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, previous);
        }
    }
}
