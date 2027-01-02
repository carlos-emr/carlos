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
package io.github.carlos_emr.carlos.lab.service;

import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.commn.model.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.pageUtil.SignedLabUploadController;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import io.github.carlos_emr.carlos.lab.service.LabSenderLoader.Sender;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** What a sender that reads the HTTP status gets, and that it can send a report again which was not stored. */
@Tag("unit")
@Tag("lab")
class SignedLabFeedUnitTest extends CarlosUnitTestBase {
    @TempDir Path root;
    private LoggedInInfo user;
    private MockHttpServletResponse response;
    private Model model;
    private FileUploadCheckDao dao;
    private MessageHandler handler;
    private RecordingTransactionManager transactions;
    private String signedFeedResult;

    @BeforeEach
    void setUpUpload() {
        response = new MockHttpServletResponse();
        model = new ExtendedModelMap();
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
        dao = mock(FileUploadCheckDao.class);
        doAnswer(invocation -> {
            invocation.<FileUploadCheck>getArgument(0).setId(1);
            return null;
        }).when(dao).persist(any());
        registerMock(FileUploadCheckDao.class, dao);
        handler = mock(MessageHandler.class);
    }

    @Test
    void shouldRollBackAndReportFailure_whenSignedFeedParserRejects() throws Exception {
        Path saved = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getErrorMessage()).isEqualTo("upload failed");
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(saved).doesNotExist();
    }

    @Test
    void shouldReportServerFailureInsteadOfDuplicate_whenSignedFeedLookupFails() throws Exception {
        when(dao.findByMd5Sum(anyString())).thenThrow(new IllegalStateException("synthetic failure"));
        Path saved = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getErrorMessage()).isEqualTo("exception");
        verifyNoInteractions(handler);
        assertThat(saved).doesNotExist();
    }

    @Test
    void shouldReportConflictWithoutParsing_whenSignedFeedIsDuplicate() throws Exception {
        when(dao.findByMd5Sum(anyString())).thenReturn(List.of(new FileUploadCheck()));
        Path saved = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(409);
        verifyNoInteractions(handler);
        // The duplicate's decrypted copy is not left in DOCUMENT_DIR.
        assertThat(saved).doesNotExist();
    }

    @Test
    void shouldAcceptRetry_whenFirstSignedFeedUploadFailedReadingTheLab() throws Exception {
        // #4086: the first attempt fails after its checksum was recorded (e.g. DOCUMENT_DIR briefly
        // unavailable). The checksum must roll back so the sender's retry is stored, not answered 409.
        Set<String> committed = ConcurrentHashMap.newKeySet();
        Set<String> pending = ConcurrentHashMap.newKeySet();
        doAnswer(invocation -> {
            FileUploadCheck row = invocation.getArgument(0);
            row.setId(1);
            pending.add(row.getMd5sum());
            return null;
        }).when(dao).persist(any());
        when(dao.findByMd5Sum(anyString())).thenAnswer(invocation ->
                committed.contains(invocation.<String>getArgument(0))
                        ? List.of(new FileUploadCheck()) : List.of());
        when(handler.parse(any(), anyString(), anyString(), anyInt(), anyString(), any(), any(), any()))
                .thenThrow(new IllegalStateException("document folder unavailable"))
                .thenAnswer(invocation -> {
                    committed.addAll(pending);
                    return "synthetic audit";
                });

        Path first = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(first).doesNotExist();

        response = new MockHttpServletResponse();
        model = new ExtendedModelMap();
        pending.clear();
        Path retry = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getErrorMessage()).isNull();
        assertThat(model.getAttribute("outcome")).isEqualTo("uploaded");
        assertThat(retry).exists();
        assertThat(transactions.rollbacks).isEqualTo(1);
        assertThat(transactions.commits).isEqualTo(1);
    }

    @Test
    void shouldKeepSavedFile_whenSignedFeedIsStored() throws Exception {
        when(dao.findByMd5Sum(anyString())).thenReturn(List.of());
        when(handler.parse(any(), anyString(), anyString(), anyInt(), anyString(), any(), any(), any())).thenReturn("synthetic audit");
        Path saved = runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(model.getAttribute("audit")).isEqualTo("synthetic audit");
        assertThat(saved).exists();
        // Not sendError(200): errorpage.jsp turns any status below 400 into 500, so a delivered
        // lab would reach the sender as a failure. The result view renders the outcome instead.
        assertThat(response.getErrorMessage()).isNull();
        assertThat(signedFeedResult).isEqualTo("lab/CA/ALL/uploadComplete");
    }

    @Test
    void shouldAnswerErrorsThroughSendError_whenSignedFeedUsesHttpResponseCodes() throws Exception {
        when(dao.findByMd5Sum(anyString())).thenReturn(List.of(new FileUploadCheck()));
        runSignedFeed(true);
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getErrorMessage()).isEqualTo("uploaded previously");
        assertThat(signedFeedResult).isNull();
    }

    @Test
    void shouldRemoveDecryptedCopy_whenSignedFeedSignatureFails() throws Exception {
        Path saved = runSignedFeed(false);
        assertThat(response.getStatus()).isEqualTo(406);
        verifyNoInteractions(handler, dao);
        assertThat(saved).doesNotExist();
    }

    /** Runs the signed feed with distinct upload/staging/saved paths and the real storage helper. */
    private Path runSignedFeed(boolean signatureValid) throws Exception {
        Path staged = Files.createTempFile("lab-upload-entry-staged", ".tmp");
        Path saved = root.resolve("synthetic.hl7");
        PublicKey key = mock(PublicKey.class);
        PrivateKey ownKey = mock(PrivateKey.class);
        LabSenderLoader senders = mock(LabSenderLoader.class);
        when(senders.load("synthetic")).thenReturn(new Sender(key, "CML"));
        when(senders.receiverKey()).thenReturn(ownKey);
        MultipartFile sent = mock(MultipartFile.class);
        when(sent.getOriginalFilename()).thenReturn("synthetic.enc");
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class);
                MockedStatic<Utilities> utilities = mockStatic(Utilities.class);
                MockedStatic<HandlerClassFactory> handlers = mockStatic(HandlerClassFactory.class);
                MockedStatic<SignedLabMessage> feed = mockStatic(SignedLabMessage.class)) {
            paths.when(() -> PathValidationUtils.createSecureTempFile("LabUploadVerify", ".tmp"))
                    .thenReturn(staged.toFile());
            InputStream encrypted = spy(new ByteArrayInputStream("SYNTHETIC".getBytes(StandardCharsets.UTF_8)));
            when(sent.getInputStream()).thenReturn(encrypted);
            feed.when(() -> SignedLabMessage.decrypt(encrypted, "test", ownKey)).thenReturn(encrypted);
            paths.when(() -> PathValidationUtils.validateExistingDocumentPath(saved.toString())).thenReturn(saved.toFile());
            paths.when(PathValidationUtils::getRequiredDocumentDirectory).thenReturn(root.toFile());
            paths.when(() -> PathValidationUtils.validateExistingPath(saved.toFile(), root.toFile())).thenReturn(saved.toFile());
            utilities.when(() -> Utilities.saveFile(any(InputStream.class), anyString())).thenAnswer(invocation -> {
                // Create the durable copy only when the receiver calls the saver after verification.
                assertThat(staged).exists();
                assertThat(Files.readString(staged)).isEqualTo("SYNTHETIC");
                try (InputStream verified = invocation.getArgument(0)) {
                    Files.write(saved, verified.readAllBytes());
                }
                return saved.toString();
            });
            handlers.when(() -> HandlerClassFactory.getHandler("CML")).thenReturn(handler);
            feed.when(() -> SignedLabMessage.isSignedBy(key, "test", staged.toFile())).thenReturn(signatureValid);
            feed.when(() -> SignedLabMessage.isSignedBy(key, "test", saved.toFile())).thenReturn(true);
            signedFeedResult = new SignedLabUploadController(new SignedLabImportService(
                    senders, dao, transactions,
                    mock(io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader.class),
                    mock(io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport.class),
                    mock(io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory.class)))
                    .receive(sent, "synthetic", "test",
                    "test", "true", user, new MockHttpServletRequest(), response, model);
            feed.verify(() -> SignedLabMessage.isSignedBy(key, "test", staged.toFile()));
            if (signatureValid) {
                feed.verify(() -> SignedLabMessage.isSignedBy(key, "test", saved.toFile()));
            } else {
                utilities.verifyNoInteractions();
            }
            verify(encrypted, atLeastOnce()).close();
            assertThat(staged).doesNotExist();
        } finally {
            Files.deleteIfExists(staged);
        }
        return saved;
    }
}
