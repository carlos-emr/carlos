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
package io.github.carlos_emr.carlos.lab.ca.on.CML.Upload;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.db.LegacyJdbcQuery;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.on.CML.ABCDParser;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/** Exercises CML upload authorization, key validation, and the real archive writer.
 * @since 2026-09-20
 */
@Tag("unit")
@Tag("lab")
class LabUploadControllerUnitTest extends CarlosUnitTestBase {
    @TempDir Path root;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private LoggedInInfo info;
    private SecurityInfoManager security;
    private RecordingTransactionManager transactions;

    @BeforeEach
    void setUpAction() {
        request = new MockHttpServletRequest();
        request.getSession().setAttribute("user", "999998");
        request.setParameter("key", "fixture-key");
        response = new MockHttpServletResponse();
        info = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), info);
        security = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, security);
        when(security.hasPrivilege(eq(info), eq("_lab"), eq("w"), isNull())).thenReturn(true);
        transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
    }

    @Test
    void shouldRejectUpload_whenLabWritePrivilegeMissing() {
        when(security.hasPrivilege(eq(info), eq("_lab"), eq("w"), isNull())).thenReturn(false);
        assertThatThrownBy(() -> execute(null)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_lab");
    }

    @Test
    void shouldDenyUpload_whenKeyDoesNotMatch() {
        request.setParameter("key", "wrong-key");
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("CML_UPLOAD_KEY")).thenReturn("fixture-key");

            assertThat(execute(null)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("accessDenied");
        }
    }

    /** A blank configured key is "no key", never a key that an empty parameter matches. */
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void shouldDenyUpload_whenConfiguredKeyIsBlank(String blankKey) throws Exception {
        request.setParameter("key", blankKey);
        Path uploaded = Files.writeString(root.resolve("lab.txt"), "lab", StandardCharsets.UTF_8);
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("CML_UPLOAD_KEY")).thenReturn(blankKey);

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("accessDenied");
            paths.verifyNoInteractions();
        }
    }

    /**
     * The upload is present, so only the key comparison can deny it: an implementation that accepted a
     * prefix would go on to validate the file's path, which this test forbids.
     */
    @Test
    void shouldDenyUpload_whenKeyIsOnlyAPrefixOfConfiguredKey() throws Exception {
        request.setParameter("key", "fixture");
        Path uploaded = Files.writeString(root.resolve("lab.txt"), "lab", StandardCharsets.UTF_8);
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("CML_UPLOAD_KEY")).thenReturn("fixture-key");

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("accessDenied");
            paths.verifyNoInteractions();
        }
    }

    /**
     * The key matches, so only the upload-source check can deny the request: a file the validator refuses
     * (outside the container's temporary upload area) is reported as denied before its checksum is read.
     */
    @Test
    void shouldDenyUpload_whenUploadSourceFailsPathValidation() throws Exception {
        Path uploaded = Files.writeString(root.resolve("lab.txt"), "lab", StandardCharsets.UTF_8);
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("CML_UPLOAD_KEY")).thenReturn("fixture-key");
            paths.when(() -> PathValidationUtils.validateUpload(uploaded.toFile()))
                    .thenThrow(new SecurityException("outside the upload area"));

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("accessDenied");
            checksums.verifyNoInteractions();
        }
    }

    /** A missing key on either side never matches, so neither an absent parameter nor an unset property opens the upload. */
    @Test
    void shouldRefuseKeyMatch_whenEitherKeyIsMissing() {
        assertThat(LabUploadController.uploadKeyMatches(null, "fixture-key")).isFalse();
        assertThat(LabUploadController.uploadKeyMatches("fixture-key", null)).isFalse();
        assertThat(LabUploadController.uploadKeyMatches("fixture-key", "fixture-key")).isTrue();
    }

    @Test
    void shouldRecordChecksumAndSaveInOneTransaction_whenAuthorizedUploadIsNew() throws Exception {
        Path uploaded = Files.writeString(root.resolve("source.hl7"), "MSH|fixture CML content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        AtomicReference<BufferedReader> parserReader = new AtomicReference<>();
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class, (parser, context) -> {
                 doAnswer(invocation -> {
                     BufferedReader reader = invocation.getArgument(0);
                     parserReader.set(reader);
                     assertThat(reader.readLine()).isEqualTo("MSH|fixture CML content");
                     return null;
                 }).when(parser).parse(any(BufferedReader.class));
                 doAnswer(invocation -> {
                     assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                     return null;
                 }).when(parser).save();
             })) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            checksums.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenAnswer(invocation -> {
                        // Recorded inside the lab's transaction, so the checksum exists exactly when
                        // the lab does (FileUploadCheckUnitTest pins the per-content lock around it).
                        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                        InputStream stream = invocation.getArgument(1);
                        assertThat(stream.readAllBytes()).isEqualTo("MSH|fixture CML content".getBytes(StandardCharsets.UTF_8));
                        return 1;
                    });

            assertThat(execute(uploaded, "original.hl7")).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("uploaded");
            assertThat(parsers.constructed()).hasSize(1);
            verify(parsers.constructed().get(0)).save();
            checksums.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")));
            assertThat(transactions.commits).isEqualTo(1);
            assertThat(transactions.rollbacks).isZero();
            // The parser's reader over the archived lab must not leak a file handle.
            assertThatThrownBy(() -> parserReader.get().ready())
                    .isInstanceOf(IOException.class).hasMessageContaining("closed");
            try (var children = Files.list(documentDir)) {
                var archived = children.toList();
                assertThat(archived).hasSize(1);
                assertThat(archived.get(0).getFileName().toString()).startsWith("LabUpload.original.hl7.");
                assertThat(archived.get(0)).hasBinaryContent("MSH|fixture CML content".getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void shouldReadEveryLetter_whenTheLabIsNotWrittenInUtf8() throws Exception {
        Path uploaded = Files.writeString(root.resolve("french.txt"), "FAKEH\u00c9BERT 80 \u00b5mol/L",
                Charset.forName("windows-1252"));
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        AtomicReference<String> read = new AtomicReference<>();
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class, (parser, context) ->
                     doAnswer(invocation -> {
                         read.set(invocation.<BufferedReader>getArgument(0).readLine());
                         return null;
                     }).when(parser).parse(any(BufferedReader.class)))) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            checksums.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"))).thenReturn(1);

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            assertThat(read).hasValue("FAKEH\u00c9BERT 80 \u00b5mol/L");
            assertThat(request.getAttribute("outcome")).isEqualTo("uploaded");
        }
    }

    @Test
    void shouldReportUploadedPreviously_whenChecksumAlreadyRecorded() throws Exception {
        Path uploaded = Files.writeString(root.resolve("duplicate.hl7"), "MSH|duplicate CML content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class)) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class)))
                    .thenAnswer(invocation -> {
                        InputStream stream = invocation.getArgument(0);
                        return "MSH|duplicate CML content".equals(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
                    });

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            // Before the fix a duplicate left the outcome empty, so the XML client saw <outcome/>.
            assertThat(request.getAttribute("outcome")).isEqualTo("uploadedPreviously");
            assertThat(parsers.constructed()).isEmpty();
            assertThat(transactions.begun).isEqualTo(1);
            checksums.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), anyString()), never());
            jdbc.verifyNoInteractions();
            // #4086: the duplicate's archived copy is not left behind.
            assertArchiveEmpty(documentDir);
        }
    }

    @Test
    void shouldReportRetryableFailure_whenChecksumLookupFails() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unconfirmed.hl7"), "MSH|unconfirmed CML content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class)) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class)))
                    .thenThrow(new IllegalStateException("database unavailable"));

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            // Nothing is known about the content, so the client is told to retry, not "exception".
            assertThat(request.getAttribute("outcome")).isEqualTo("databaseNotStarted");
            assertThat(parsers.constructed()).isEmpty();
            assertThat(transactions.begun).isEqualTo(1);
            jdbc.verifyNoInteractions();
            assertArchiveEmpty(documentDir);
        }
    }

    @Test
    void shouldRollBackChecksum_whenParsingFails() throws Exception {
        Path uploaded = Files.writeString(root.resolve("malformed.hl7"), "not a CML report");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class, (parser, context) ->
                     doThrow(new IllegalStateException("unparseable")).when(parser).parse(any(BufferedReader.class)))) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            checksums.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"))).thenReturn(1);

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            // The parse runs in the transaction holding the checksum, so its failure takes the
            // checksum with it and a corrected retry is not refused.
            assertThat(request.getAttribute("outcome")).isEqualTo("exception");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            verify(parsers.constructed().get(0), never()).save();
            jdbc.verifyNoInteractions();
            assertArchiveEmpty(documentDir);
        }
    }

    @Test
    void shouldRollBackChecksumWithLab_whenSavingFails() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unsaved.hl7"), "MSH|unsaved CML content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class, (parser, context) ->
                     doThrow(new IllegalStateException("result insert failed")).when(parser).save())) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            checksums.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")))
                    .thenAnswer(invocation -> {
                        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                        return 1;
                    });

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            // The checksum was written in the transaction that rolled back, so it went with the
            // partial lab rows and a retry stores the lab; no separate cleanup can fail.
            assertThat(request.getAttribute("outcome")).isEqualTo("exception");
            checksums.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")));
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            jdbc.verifyNoInteractions();
            assertArchiveEmpty(documentDir);
        }
    }

    @Test
    void shouldRecordNothing_whenTransactionCannotStart() throws Exception {
        Path uploaded = Files.writeString(root.resolve("no-transaction.hl7"), "MSH|no transaction");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        transactions.failBegin = true;
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class)) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            assertThat(request.getAttribute("outcome")).isEqualTo("exception");
            checksums.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), anyString()), never());
            assertThat(parsers.constructed()).isEmpty();
            jdbc.verifyNoInteractions();
            assertArchiveEmpty(documentDir);
        }
    }

    @Test
    void shouldReportException_whenCommitOutcomeIsUnknown() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unconfirmed-commit.hl7"), "MSH|unconfirmed commit");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        transactions.failCommit = true;
        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class, CALLS_REAL_METHODS);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> checksums = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedStatic<LegacyJdbcQuery> jdbc = mockStatic(LegacyJdbcQuery.class);
             MockedConstruction<ABCDParser> parsers = mockConstruction(ABCDParser.class)) {
            stubAuthorizedUpload(paths, configuration, uploaded, documentDir);
            checksums.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class))).thenReturn(false);
            checksums.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"))).thenReturn(1);

            assertThat(execute(uploaded)).isEqualTo(PageSupport.SUCCESS);

            // Checksum and lab rows share the commit, so they stand or fall together and a retry
            // sees a consistent answer either way; there is nothing to clean up afterwards.
            assertThat(request.getAttribute("outcome")).isEqualTo("exception");
            verify(parsers.constructed().get(0)).save();
            checksums.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998")));
            // The lab may have committed and reference its archive, so the archive is kept.
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).hasSize(1);
            }
        }
    }

    private static void assertArchiveEmpty(Path documentDir) throws IOException {
        try (var children = Files.list(documentDir)) {
            assertThat(children.toList()).isEmpty();
        }
    }

    private void stubAuthorizedUpload(MockedStatic<PathValidationUtils> paths, MockedStatic<CarlosProperties> configuration,
                                      Path uploaded, Path documentDir) {
        paths.when(() -> PathValidationUtils.validateUpload(uploaded.toFile())).thenReturn(uploaded.toFile());
        CarlosProperties properties = mock(CarlosProperties.class);
        configuration.when(CarlosProperties::getInstance).thenReturn(properties);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
        when(properties.getProperty("CML_UPLOAD_KEY")).thenReturn("fixture-key");
    }

    private String execute(Path uploaded) {
        return execute(uploaded, null);
    }

    private String execute(Path uploaded, String originalName) {
        try (MockedStatic<CurrentRequest> context = mockStatic(CurrentRequest.class)) {
            context.when(CurrentRequest::getRequest).thenReturn(request);
            context.when(CurrentRequest::getResponse).thenReturn(response);
            LabUploadController action = newController(LabUploadController.class);
            if (uploaded != null && originalName != null) {
                var multipart = mock(UploadedFile.class);
                when(multipart.getContent()).thenReturn(uploaded.toFile());
                when(multipart.getOriginalName()).thenReturn(originalName);
                action.withUploadedFiles(List.of(multipart));
            } else if (uploaded != null) action.setImportFile(uploaded.toFile());
            return action.execute();
        }
    }
}
