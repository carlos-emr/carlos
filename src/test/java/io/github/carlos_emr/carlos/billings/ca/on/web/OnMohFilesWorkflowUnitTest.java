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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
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
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

/**
 * Ontario MOH return-files management: the list, the download, the archive and the unpacking of ZIP files.
 *
 * @since 2026-12-19
 */
@DisplayName("Ontario MOH Return-Files Management Unit Tests")
@Tag("unit")
class OnMohFilesWorkflowUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp";

    @TempDir
    Path tempDir;

    private String prevInbox;
    private String prevArchive;
    private String prevOutbox;
    private String prevSent;

    private Path inboxDir;
    private Path archiveDir;
    private Path outboxDir;
    private Path sentDir;

    private SecurityInfoManager security;
    private LoggedInInfo loggedInInfo;
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpSession session = new MockHttpSession();
    private OnMohFilesController controller;

    @BeforeEach
    void setUp() throws Exception {
        CarlosProperties props = CarlosProperties.getInstance();
        prevInbox = props.getProperty("ONEDT_INBOX");
        prevArchive = props.getProperty("ONEDT_ARCHIVE");
        prevOutbox = props.getProperty("ONEDT_OUTBOX");
        prevSent = props.getProperty("ONEDT_SENT");

        inboxDir = Files.createDirectories(tempDir.resolve("inbox"));
        archiveDir = Files.createDirectories(tempDir.resolve("archive"));
        outboxDir = Files.createDirectories(tempDir.resolve("outbox"));
        sentDir = Files.createDirectories(tempDir.resolve("sent"));

        props.setProperty("ONEDT_INBOX", inboxDir.toString());
        props.setProperty("ONEDT_ARCHIVE", archiveDir.toString());
        props.setProperty("ONEDT_OUTBOX", outboxDir.toString());
        props.setProperty("ONEDT_SENT", sentDir.toString());

        security = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);

        controller = new OnMohFilesController(
                new OnMohFileTransferService(new OnMohFilenameValidator()), new OnMohFilesViewModelAssembler());
        request.setSession(session);
    }

    @AfterEach
    void tearDown() {
        restore("ONEDT_INBOX", prevInbox);
        restore("ONEDT_ARCHIVE", prevArchive);
        restore("ONEDT_OUTBOX", prevOutbox);
        restore("ONEDT_SENT", prevSent);
    }

    @Test
    void shouldThrowSecurityException_whenBillingWritePrivilegeDenied() {
        when(security.hasPrivilege(any(), any(), any(), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_admin.billing"), eq("w"), isNull())).thenReturn(false);

        for (String handler : List.of("show", "download", "archive", "unzip")) {
            MockHttpServletRequest request = new MockHttpServletRequest();
            assertThatThrownBy(() -> DeclaredRights.check(controller, handler, security, request))
                    .as(handler)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
    }

    @Test
    void shouldAnswerOnlyPosts_forArchiveAndUnzip() {
        for (String handler : List.of("archive", "unzip")) {
            assertThat(DeclaredMethods.of(OnMohFilesController.class, handler)).as(handler).containsExactly("POST");
        }
    }

    @Test
    void shouldListRegularFilesNewestFirstExcludingDotsAndSymlinksAndPopFlashMessages_whenGetExecuted()
            throws Exception {
        Path older = inboxDir.resolve("older.txt");
        Path newer = inboxDir.resolve("newer.txt");
        Path dotFile = inboxDir.resolve(".hidden.txt");
        Path external = tempDir.resolve("outside.txt");
        Files.writeString(older, "old", StandardCharsets.UTF_8);
        Files.writeString(newer, "new", StandardCharsets.UTF_8);
        Files.writeString(dotFile, "hidden", StandardCharsets.UTF_8);
        Files.writeString(external, "ext", StandardCharsets.UTF_8);
        Files.createSymbolicLink(inboxDir.resolve("symlink.txt"), external);
        Files.setLastModifiedTime(older, FileTime.from(Instant.parse("2026-10-01T10:00:00Z")));
        Files.setLastModifiedTime(newer, FileTime.from(Instant.parse("2026-12-01T10:00:00Z")));

        WebUtils.addInfoMessage(session, "Pre-existing notice");

        OnMohFilesViewModel vm = open(null);

        assertThat(session.getAttribute("backupfilepath")).isNull();
        assertThat(WebUtils.popInfoMessages(session)).isNull();
        assertThat(vm.isInboxSelected()).isTrue();
        assertThat(vm.isDirectAccessPermitted()).isTrue();
        assertThat(vm.getFiles())
                .extracting(OnMohFilesViewModel.MohFileEntryDto::getDisplayName)
                .containsExactly("newer.txt", "older.txt");
        assertThat(vm.getInfoMessages()).containsExactly("Pre-existing notice");
    }

    /** "No files" must mean that CARLOS looked: a biller who trusts it stops waiting for ministry files. */
    @Test
    void shouldReportAnError_whenAFolderCannotBeListed() throws Exception {
        Files.delete(inboxDir);
        Files.delete(outboxDir);
        Files.writeString(outboxDir, "not a directory");
        CarlosProperties.getInstance().remove("ONEDT_SENT");
        CarlosProperties.getInstance().setProperty("ONEDT_ARCHIVE", "\0");

        for (String folder : List.of("inbox", "outbox", "sent", "archive")) {
            try (LogCapture log = LogCapture.forLogger(OnMohFilesViewModelAssembler.class)) {
                OnMohFilesViewModel page = open(folder);

                assertThat(page.isListed()).as(folder).isFalse();
                assertThat(page.getErrorMessages()).as(folder).containsExactly(
                        "CARLOS could not read this folder, so its files are not shown. Ask your CARLOS administrator to "
                                + "check the folder on the server.");
                assertThat(log.messages()).as(folder).isNotEmpty()
                        .noneMatch(message -> message.contains(tempDir.toString()));
            }
        }
    }

    @Test
    void shouldNotSayThatThereAreNoFiles_whenFolderCouldNotBeRead(@TempDir Path pages) throws Exception {
        OnMohFilesViewModel empty = open("inbox");
        Files.delete(inboxDir);
        OnMohFilesViewModel unread = open("inbox");

        try (JspRenderServer server = JspRenderServer.builder(pages).jsp(PAGE).start()) {
            assertThat(pageText(server, empty)).contains("No files found in this folder.");
            assertThat(pageText(server, unread))
                    .contains("CARLOS could not read this folder")
                    .doesNotContain("No files found");
        }
    }

    private static String pageText(JspRenderServer server, OnMohFilesViewModel page) throws Exception {
        return server.render(PAGE, request -> request.setAttribute(OnMohFilesController.VIEW_MODEL_ATTR, page))
                .assertOk().document().text();
    }

    /** Archiving the first file creates the archive folder, and the other two are created on first use as well. */
    @Test
    void shouldListNoFiles_whenAFolderCreatedOnFirstUseIsStillMissing() throws Exception {
        Files.delete(archiveDir);
        Files.delete(outboxDir);
        Files.delete(sentDir);

        for (String folder : List.of("inbox", "archive", "outbox", "sent")) {
            OnMohFilesViewModel page = open(folder);
            assertThat(page.isListed()).as(folder).isTrue();
            assertThat(page.getFiles()).as(folder).isEmpty();
            assertThat(page.getErrorMessages()).as(folder).isEmpty();
        }
    }

    @Test
    void shouldShowTheInboxWithTheReason_whenTheFolderIsUnknown() {
        OnMohFilesViewModel page = open("bogus");

        assertThat(page.isInboxSelected()).isTrue();
        assertThat(page.getErrorMessages()).containsExactly("Invalid folder selection.");
    }

    private OnMohFilesViewModel open(String folder) {
        Model model = new ExtendedModelMap();
        assertThat(controller.show(folder, Locale.ENGLISH, request, model)).isEqualTo("billing/CA/ON/viewMOHFiles");
        return (OnMohFilesViewModel) model.getAttribute(OnMohFilesController.VIEW_MODEL_ATTR);
    }

    private static String listOf(String folder) {
        return "redirect:/billing/CA/ON/moveMOHFiles?folder=" + folder;
    }

    @Test
    void shouldStreamDownloadWithSecurityHeadersAndAuditAfterOpen_whenFolderPermitsDirectAccess()
            throws Exception {
        byte[] content = "FAKE MOH RETURN PAYLOAD\n".getBytes(StandardCharsets.UTF_8);
        Files.write(inboxDir.resolve("report.txt"), content);

        MockHttpServletResponse response = new MockHttpServletResponse();

        List<String> events = new ArrayList<>();
        try (MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
            logMock.when(() -> LogAction.addLogSynchronous(eq(loggedInInfo), anyString(), anyString()))
                    .thenAnswer(inv -> {
                        events.add("audit:" + inv.getArgument(2));
                        return null;
                    });

            controller.download("inbox", "report.txt", loggedInInfo, response);
        }

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Disposition")).contains("attachment").contains("report.txt");
        assertThat(response.getContentAsByteArray()).isEqualTo(content);
        assertThat(events).containsExactly("audit:folder=inbox");
    }

    @Test
    void shouldReturnExpectedHttpErrorStatuses_forDownloadEdgeCases() throws Exception {
        Files.writeString(outboxDir.resolve("out.txt"), "secret", StandardCharsets.UTF_8);
        Path outside = tempDir.resolve("outside2.txt");
        Files.writeString(outside, "ext", StandardCharsets.UTF_8);
        Files.createSymbolicLink(inboxDir.resolve("sym.txt"), outside);

        for (String folder : new String[] {"outbox", "sent", "bogus"}) {
            assertThat(downloadStatus(folder, "out.txt")).as(folder).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        for (String bad : new String[] {".env", "../outside2.txt", " ", null}) {
            assertThat(downloadStatus("inbox", bad)).as(bad).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
        for (String target : new String[] {"missing.txt", "sym.txt"}) {
            assertThat(downloadStatus("inbox", target)).as(target).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }
        CarlosProperties.getInstance().remove("ONEDT_ARCHIVE");
        assertThat(downloadStatus("archive", "any.txt")).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }

    /** The status of a download that is refused, which must not be in the audit log as one. */
    private int downloadStatus(String folder, String name) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        try (MockedStatic<LogAction> log = mockStatic(LogAction.class)) {
            controller.download(folder, name, loggedInInfo, response);
            log.verifyNoInteractions();
        }
        return response.getStatus();
    }

    @Test
    void shouldOmitShellScriptsFromListingAndRejectDownloadWithHttp400WithoutAudit_whenShOrUppercaseShPresent()
            throws Exception {
        Files.writeString(inboxDir.resolve("valid.txt"), "ok", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("helper.sh"), "#!/bin/sh\n", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("DEPLOY.SH"), "#!/bin/sh\n", StandardCharsets.UTF_8);

        assertThat(open(null).getFiles())
                .extracting(OnMohFilesViewModel.MohFileEntryDto::getDisplayName)
                .containsExactly("valid.txt");
        for (String shFile : new String[] {"helper.sh", "DEPLOY.SH"}) {
            assertThat(downloadStatus("inbox", shFile)).as(shFile).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }
    }

    @Test
    void shouldArchiveRawDisplayNameWithoutUrlDecodingAndRefuseOverwriteCollision_whenPostArchiveExecuted()
            throws Exception {
        String rawPlusName = "batch+file%20name.txt";
        Files.writeString(inboxDir.resolve(rawPlusName), "raw-bytes", StandardCharsets.UTF_8);

        String collisionName = "duplicate.txt";
        Files.writeString(inboxDir.resolve(collisionName), "new-version", StandardCharsets.UTF_8);
        Files.writeString(archiveDir.resolve(collisionName), "existing-archived", StandardCharsets.UTF_8);

        assertThat(controller.archive("inbox", List.of(rawPlusName, collisionName), Locale.ENGLISH, request))
                .isEqualTo(listOf("inbox"));
        assertThat(Files.exists(inboxDir.resolve(rawPlusName))).isFalse();
        assertThat(Files.readString(archiveDir.resolve(rawPlusName), StandardCharsets.UTF_8))
                .isEqualTo("raw-bytes");

        // Collision must NOT overwrite archived copy.
        assertThat(Files.readString(archiveDir.resolve(collisionName), StandardCharsets.UTF_8))
                .isEqualTo("existing-archived");
        assertThat(Files.readString(inboxDir.resolve(collisionName), StandardCharsets.UTF_8))
                .isEqualTo("new-version");

        OnMohFilesViewModel vm = open("inbox");
        assertThat(vm.getInfoMessages()).anyMatch(m -> m.contains(rawPlusName));
        assertThat(vm.getErrorMessages()).anyMatch(m -> m.contains(collisionName));
    }

    @Test
    void shouldEscapeSingleApostrophesWhilePreservingDoubledApostrophes_forFrenchMessageFormat() {
        assertThat(OnMohFileTransferService.escapeMessageFormatApostrophes("Impossible d'archiver {0}"))
                .isEqualTo("Impossible d''archiver {0}");
        assertThat(OnMohFileTransferService.escapeMessageFormatApostrophes("Impossible d''archiver {0}"))
                .isEqualTo("Impossible d''archiver {0}");

        String frenchArchived = OnMohFileTransferService.formatLocalized(
                Locale.FRENCH, "billing.moveMohFiles.info.archived", "test.txt");
        assertThat(frenchArchived).contains("test.txt");
    }

    @Test
    void shouldExtractValidZipAndRejectInvalidUnzipInputs_whenPostUnzipExecuted() throws Exception {
        Path validZip = inboxDir.resolve("return.zip");
        Files.write(validZip, createZipBytes("L1ES0001", "<REPORT/>"));

        assertThat(controller.unzip("inbox", "return.zip", Locale.ENGLISH, request)).isEqualTo(listOf("inbox"));
        OnMohFilesViewModel unzipped = open("inbox");
        assertThat(unzipped.getInfoMessages()).anyMatch(msg -> msg.contains("return.zip"));
        assertThat(unzipped.getErrorMessages()).isEmpty();
        assertThat(Files.exists(inboxDir.resolve("L1ES0001.xml"))).isTrue();

        for (String bad : List.of("../evil.zip", "L1ES0001.xml", "missing.zip")) {
            assertThat(controller.unzip("inbox", bad, Locale.ENGLISH, request)).as(bad).isEqualTo(listOf("inbox"));
            assertThat(open("inbox").getErrorMessages()).as(bad)
                    .containsExactly(OnMohFileTransferService.GENERIC_UNZIP_FAILURE_MESSAGE);
        }
    }

    @Test
    void shouldReportAnError_whenTheFolderToUnzipInIsNotConfigured() throws Exception {
        Files.write(inboxDir.resolve("return.zip"), createZipBytes("L1ES0001", "<REPORT/>"));
        CarlosProperties.getInstance().remove("ONEDT_INBOX");

        controller.unzip("inbox", "return.zip", Locale.ENGLISH, request);

        assertThat(WebUtils.popErrorMessages(session))
                .containsExactly(OnMohFileTransferService.GENERIC_UNZIP_FAILURE_MESSAGE);
    }

    @Test
    void shouldValidatePostFolderAndSelectionErrors_whenRequiredInputsMissingOrInvalid() throws Exception {
        Path file = Files.writeString(inboxDir.resolve("a.txt"), "content", StandardCharsets.UTF_8);

        controller.archive(null, List.of("a.txt"), Locale.ENGLISH, request);
        controller.unzip(" ", "a.zip", Locale.ENGLISH, request);
        assertThat(open("inbox").getErrorMessages())
                .containsExactly("A folder must be selected.", "A folder must be selected.");

        controller.archive("bogus", List.of("a.txt"), Locale.ENGLISH, request);
        assertThat(open("inbox").getErrorMessages()).containsExactly("Invalid folder selection.");

        assertThat(controller.archive("inbox", null, Locale.ENGLISH, request)).isEqualTo(listOf("inbox"));
        controller.archive("inbox", List.of(" "), Locale.ENGLISH, request);
        controller.unzip("inbox", null, Locale.ENGLISH, request);
        assertThat(open("inbox").getErrorMessages()).hasSize(3).containsOnly("Please select file(s) to archive.");
        assertThat(file).exists();
    }

    @Test
    void shouldRejectArchiveAndUnzipMutations_forRestrictedFolders() throws Exception {
        Path outboxFile = Files.writeString(outboxDir.resolve("pending.txt"), "OUTBOX");
        Path sentZip = Files.write(sentDir.resolve("sent.zip"), createZipBytes("entry.txt", "SENT"));
        Path archivedFile = Files.writeString(archiveDir.resolve("already.txt"), "ARCHIVE");

        assertThat(controller.archive("outbox", List.of("pending.txt"), Locale.ENGLISH, request))
                .isEqualTo(listOf("outbox"));
        controller.archive("archive", List.of("already.txt"), Locale.ENGLISH, request);
        controller.unzip("sent", "sent.zip", Locale.ENGLISH, request);

        assertThat(WebUtils.popErrorMessages(session)).hasSize(3).containsOnly("Invalid folder selection.");
        assertThat(outboxFile).exists();
        assertThat(archiveDir.resolve("pending.txt")).doesNotExist();
        assertThat(archivedFile).exists();
        assertThat(sentZip).exists();
        assertThat(sentDir.resolve("entry.txt.xml")).doesNotExist();
    }

    private static byte[] createZipBytes(String entryName, String content) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            zos.putNextEntry(new ZipEntry(entryName));
            zos.write(content.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return out.toByteArray();
    }

    private static void restore(String key, String previous) {
        CarlosProperties props = CarlosProperties.getInstance();
        if (previous == null) {
            props.remove(key);
        } else {
            props.setProperty(key, previous);
        }
    }
}
