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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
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
import jakarta.servlet.http.HttpServletRequest;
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
 * Clean-room unit tests for Ontario MOH return-files management ({@code billing/CA/ON/moveMOHFiles}).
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
    private OnMohFilenameValidator validator;
    private OnMohFileTransferService transferService;
    private OnMohFilesViewModelAssembler assembler;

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
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);

        validator = new OnMohFilenameValidator();
        transferService = new OnMohFileTransferService(validator);
        assembler = new OnMohFilesViewModelAssembler(validator);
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
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohFiles2Action action = new OnMohFiles2Action(security, transferService, assembler);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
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

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "100");
        WebUtils.addInfoMessage(session, "Pre-existing notice");
        request.setSession(session);
        MockHttpServletResponse response = new MockHttpServletResponse();

        String result = executeAction(request, response);
        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(session.getAttribute("backupfilepath")).isNull();
        assertThat(WebUtils.popInfoMessages(session)).isNull();

        OnMohFilesViewModel vm = (OnMohFilesViewModel) request.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(vm.isInboxSelected()).isTrue();
        assertThat(vm.isDirectAccessPermitted()).isTrue();
        assertThat(vm.getFiles())
                .extracting(OnMohFilesViewModel.MohFileEntryDto::getDisplayName)
                .containsExactly("newer.txt", "older.txt");
        assertThat(vm.getInfoMessages()).containsExactly("Pre-existing notice");
        assertThat(request.getAttribute(OnMohFiles2Action.ROLE_NAME_ATTR)).isEqualTo("admin,100");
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

        try (JspRenderServer server = JspRenderServer.builder(pages).jsp(PAGE).grantRole("admin", "r").start()) {
            assertThat(pageText(server, empty)).contains("No files found in this folder.");
            assertThat(pageText(server, unread))
                    .contains("CARLOS could not read this folder")
                    .doesNotContain("No files found");
        }
    }

    private static String pageText(JspRenderServer server, OnMohFilesViewModel page) throws Exception {
        return server.render(PAGE, request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.setAttribute(OnMohFiles2Action.ROLE_NAME_ATTR, "admin");
            request.setAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR, page);
        }).assertOk().document().text();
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

    private OnMohFilesViewModel open(String folder) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", folder);
        assertThat(executeAction(request, new MockHttpServletResponse())).isEqualTo(ActionSupport.SUCCESS);
        return (OnMohFilesViewModel) request.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
    }

    @Test
    void shouldRejectNonPostMutationWithHttp405AndAllowPost_whenMohFileOrUnzipfileProvided() throws Exception {
        Path file = inboxDir.resolve("keep.txt");
        Files.writeString(file, "content", StandardCharsets.UTF_8);

        MockHttpServletRequest archiveGet = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        archiveGet.setParameter("folder", "inbox");
        archiveGet.setParameter("mohFile", "keep.txt");
        MockHttpServletResponse response1 = new MockHttpServletResponse();
        assertThat(executeAction(archiveGet, response1)).isEqualTo(ActionSupport.NONE);
        assertThat(response1.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response1.getHeader("Allow")).isEqualTo("POST");
        assertThat(Files.exists(file)).isTrue();

        MockHttpServletRequest unzipGet = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        unzipGet.setParameter("folder", "inbox");
        unzipGet.setParameter("unzipfile", "bundle.zip");
        MockHttpServletResponse response2 = new MockHttpServletResponse();
        assertThat(executeAction(unzipGet, response2)).isEqualTo(ActionSupport.NONE);
        assertThat(response2.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response2.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldStreamDownloadWithSecurityHeadersAndAuditAfterOpen_whenFolderPermitsDirectAccess()
            throws Exception {
        byte[] content = "FAKE MOH RETURN PAYLOAD\n".getBytes(StandardCharsets.UTF_8);
        Files.write(inboxDir.resolve("report.txt"), content);

        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "inbox");
        request.setParameter("download", "report.txt");
        MockHttpServletResponse response = new MockHttpServletResponse();

        List<String> events = new ArrayList<>();
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class);
             MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            logMock.when(() -> LogAction.addLogSynchronous(eq(loggedInInfo), anyString(), anyString()))
                    .thenAnswer(inv -> {
                        events.add("audit:" + inv.getArgument(2));
                        return null;
                    });

            OnMohFiles2Action action = new OnMohFiles2Action(security, transferService, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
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

        // OUTBOX and SENT -> 400
        for (String folder : new String[] {"outbox", "sent", "bogus"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
            req.setParameter("folder", folder);
            req.setParameter("download", "out.txt");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            assertThat(executeAction(req, resp)).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        // Dotfile / traversal -> 400
        for (String bad : new String[] {".env", "../outside2.txt", " "}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
            req.setParameter("folder", "inbox");
            req.setParameter("download", bad);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            assertThat(executeAction(req, resp)).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        }

        // Missing or symlink -> 404 (and zero audit logs)
        for (String target : new String[] {"missing.txt", "sym.txt"}) {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
            req.setParameter("folder", "inbox");
            req.setParameter("download", target);
            MockHttpServletResponse resp = new MockHttpServletResponse();
            assertThat(executeAction(req, resp)).isEqualTo(ActionSupport.NONE);
            assertThat(resp.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        }

        // Unconfigured directory -> 503
        CarlosProperties.getInstance().remove("ONEDT_ARCHIVE");
        MockHttpServletRequest unconfReq = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        unconfReq.setParameter("folder", "archive");
        unconfReq.setParameter("download", "any.txt");
        MockHttpServletResponse unconfResp = new MockHttpServletResponse();
        assertThat(executeAction(unconfReq, unconfResp)).isEqualTo(ActionSupport.NONE);
        assertThat(unconfResp.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }

    @Test
    void shouldOmitShellScriptsFromListingAndRejectDownloadWithHttp400WithoutAudit_whenShOrUppercaseShPresent()
            throws Exception {
        Files.writeString(inboxDir.resolve("valid.txt"), "ok", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("helper.sh"), "#!/bin/sh\n", StandardCharsets.UTF_8);
        Files.writeString(inboxDir.resolve("DEPLOY.SH"), "#!/bin/sh\n", StandardCharsets.UTF_8);

        MockHttpServletRequest listReq = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse listResp = new MockHttpServletResponse();
        assertThat(executeAction(listReq, listResp)).isEqualTo(ActionSupport.SUCCESS);
        OnMohFilesViewModel vm = (OnMohFilesViewModel) listReq.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(vm.getFiles())
                .extracting(OnMohFilesViewModel.MohFileEntryDto::getDisplayName)
                .containsExactly("valid.txt");

        for (String shFile : new String[] {"helper.sh", "DEPLOY.SH"}) {
            MockHttpServletRequest dlReq = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
            dlReq.setParameter("folder", "inbox");
            dlReq.setParameter("download", shFile);
            MockHttpServletResponse dlResp = new MockHttpServletResponse();

            List<String> auditEvents = new ArrayList<>();
            try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
                 MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class);
                 MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
                servletMock.when(ServletActionContext::getRequest).thenReturn(dlReq);
                servletMock.when(ServletActionContext::getResponse).thenReturn(dlResp);
                loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                        .thenReturn(loggedInInfo);
                logMock.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString()))
                        .thenAnswer(inv -> {
                            auditEvents.add(inv.getArgument(2));
                            return null;
                        });

                OnMohFiles2Action action = new OnMohFiles2Action(security, transferService, assembler);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            }

            assertThat(dlResp.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(auditEvents).isEmpty();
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

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        request.setParameter("folder", "inbox");
        request.setParameter("mohFile", new String[] {rawPlusName, collisionName});
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(executeAction(request, response)).isEqualTo(ActionSupport.SUCCESS);
        assertThat(Files.exists(inboxDir.resolve(rawPlusName))).isFalse();
        assertThat(Files.readString(archiveDir.resolve(rawPlusName), StandardCharsets.UTF_8))
                .isEqualTo("raw-bytes");

        // Collision must NOT overwrite archived copy.
        assertThat(Files.readString(archiveDir.resolve(collisionName), StandardCharsets.UTF_8))
                .isEqualTo("existing-archived");
        assertThat(Files.readString(inboxDir.resolve(collisionName), StandardCharsets.UTF_8))
                .isEqualTo("new-version");

        OnMohFilesViewModel vm = (OnMohFilesViewModel) request.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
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

        MockHttpServletRequest validReq = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        validReq.setParameter("folder", "inbox");
        validReq.setParameter("unzipfile", "return.zip");
        MockHttpServletResponse validResp = new MockHttpServletResponse();

        assertThat(executeAction(validReq, validResp)).isEqualTo(ActionSupport.SUCCESS);
        OnMohFilesViewModel okVm = (OnMohFilesViewModel) validReq.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(okVm.getInfoMessages()).anyMatch(msg -> msg.contains("return.zip"));
        assertThat(okVm.getUnzipMessage()).isEmpty();
        assertThat(Files.exists(inboxDir.resolve("L1ES0001.xml"))).isTrue();

        // Traversal or non-.zip filename produces generic error notice.
        MockHttpServletRequest badReq = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        badReq.setParameter("folder", "inbox");
        badReq.setParameter("unzipfile", "../evil.zip");
        MockHttpServletResponse badResp = new MockHttpServletResponse();
        assertThat(executeAction(badReq, badResp)).isEqualTo(ActionSupport.SUCCESS);
        OnMohFilesViewModel badVm = (OnMohFilesViewModel) badReq.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(badVm.getUnzipMessage())
                .isEqualTo(OnMohFilesViewModelAssembler.GENERIC_UNZIP_FAILURE_MESSAGE);
    }

    @Test
    void shouldValidatePostFolderAndSelectionErrors_whenRequiredInputsMissingOrInvalid() throws Exception {
        MockHttpServletRequest missingFolder = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        missingFolder.setParameter("mohFile", "a.txt");
        assertThat(executeAction(missingFolder, new MockHttpServletResponse())).isEqualTo(ActionSupport.SUCCESS);
        OnMohFilesViewModel vm1 = (OnMohFilesViewModel) missingFolder.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(vm1.getErrorMessages()).isNotEmpty();

        MockHttpServletRequest emptySelection = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        emptySelection.setParameter("folder", "inbox");
        assertThat(executeAction(emptySelection, new MockHttpServletResponse())).isEqualTo(ActionSupport.SUCCESS);
        OnMohFilesViewModel vm2 = (OnMohFilesViewModel) emptySelection.getAttribute(OnMohFiles2Action.VIEW_MODEL_ATTR);
        assertThat(vm2.getErrorMessages()).isNotEmpty();
    }

    private String executeAction(MockHttpServletRequest request, MockHttpServletResponse response)
            throws Exception {
        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class);
             MockedStatic<LogAction> logMock = mockStatic(LogAction.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            logMock.when(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), anyString(), anyString()))
                    .thenAnswer(inv -> null);

            OnMohFiles2Action action = new OnMohFiles2Action(security, transferService, assembler);
            return action.execute();
        }
    }

    @Test
    void shouldRejectArchiveAndUnzipMutations_forRestrictedFolders() throws Exception {
        Path outboxFile = Files.writeString(outboxDir.resolve("pending.txt"), "OUTBOX");
        Path sentZip = Files.write(sentDir.resolve("sent.zip"), createZipBytes("entry.txt", "SENT"));
        Path archivedFile = Files.writeString(archiveDir.resolve("already.txt"), "ARCHIVE");

        MockHttpServletRequest archiveOutbox = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        archiveOutbox.setParameter("folder", "outbox");
        archiveOutbox.setParameter("mohFile", "pending.txt");
        executeAction(archiveOutbox, new MockHttpServletResponse());
        assertThat(Files.exists(outboxFile)).isTrue();
        assertThat(Files.exists(archiveDir.resolve("pending.txt"))).isFalse();

        MockHttpServletRequest archiveSelf = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        archiveSelf.setParameter("folder", "archive");
        archiveSelf.setParameter("mohFile", "already.txt");
        executeAction(archiveSelf, new MockHttpServletResponse());
        assertThat(Files.exists(archivedFile)).isTrue();

        MockHttpServletRequest unzipSent = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        unzipSent.setParameter("folder", "sent");
        unzipSent.setParameter("unzipfile", "sent.zip");
        executeAction(unzipSent, new MockHttpServletResponse());
        assertThat(Files.exists(sentZip)).isTrue();
        assertThat(Files.exists(sentDir.resolve("entry.txt.xml"))).isFalse();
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
