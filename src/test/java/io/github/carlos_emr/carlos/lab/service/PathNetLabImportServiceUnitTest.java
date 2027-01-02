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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7LinkDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MessageDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7MshDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObrDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7ObxDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7OrcDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.Hl7PidDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.Connection;
import io.github.carlos_emr.carlos.lab.ca.bc.PathNet.HL7.Message;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;


/** What becomes of a batch from PathNet: the reports, the checksum and the kept file.
 * @since 2026-09-20
 */
@Tag("unit")
@Tag("lab")
class PathNetLabImportServiceUnitTest extends CarlosUnitTestBase {
    @TempDir Path root;
    private RecordingTransactionManager transactions;
    private MultipartFile sent;

    @BeforeEach
    void setUpTransactions() {
        transactions = new RecordingTransactionManager();
        registerMock(PlatformTransactionManager.class, transactions);
    }

    @Test
    void shouldRefuseBatch_whenNameOfTheFileIsAPath() throws Exception {
        Path uploaded = Files.writeString(root.resolve("source.hl7"), "MSH|fixture PathNet content");

        assertThatThrownBy(() -> execute(uploaded, "../source.hl7")).isInstanceOf(FileValidationException.class);

        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldReportException_whenTheFileCannotBeRead() throws Exception {
        MultipartFile sent = mock(MultipartFile.class);
        when(sent.getOriginalFilename()).thenReturn("source.hl7");
        when(sent.getBytes()).thenThrow(new IOException("synthetic read failure"));

        assertThat(newService().receive("999998", sent)).isEqualTo("exception");

        assertThat(transactions.begun).isZero();
    }

    @Test
    void shouldParseAndArchiveHashedSnapshot_whenDuplicateCheckConsumesInput() throws Exception {
        Path uploaded = Files.writeString(root.resolve("source.hl7"), "MSH|fixture PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenAnswer(invocation -> {
                         InputStream parserStream = invocation.getArgument(0);
                         assertThat(parserStream.readAllBytes()).isEqualTo("MSH|fixture PathNet content".getBytes(StandardCharsets.UTF_8));
                         // Messages are stored in the transaction holding the upload's checksum row.
                         assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
                         return new ArrayList<>(List.of("MSH|stored message"));
                     }));
             MockedConstruction<Message> messages = mockConstruction(Message.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any()))
                    .thenAnswer(invocation -> {
                        InputStream hashStream = invocation.getArgument(0);
                        assertThat(hashStream.readAllBytes()).isEqualTo("MSH|fixture PathNet content".getBytes(StandardCharsets.UTF_8));
                        // Rewrite the temp upload after hashing: parse and archive must still see the hashed bytes.
                        Files.writeString(uploaded, "MSH|replaced after duplicate check");
                        return false;
                    });
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenAnswer(invocation -> {
                        InputStream recordStream = invocation.getArgument(1);
                        assertThat(recordStream.readAllBytes()).isEqualTo("MSH|fixture PathNet content".getBytes(StandardCharsets.UTF_8));
                        return 1;
                    });

            String outcome = execute(uploaded, "original.hl7");

            assertThat(outcome).isEqualTo("success");
            assertThat(transactions.commits).isEqualTo(1);
            assertThat(connections.constructed()).hasSize(1);
            verify(messages.constructed().get(0)).Parse("MSH|stored message");
            verify(messages.constructed().get(0)).ToDatabase();
            try (var children = Files.list(documentDir)) {
                var archived = children.toList();
                assertThat(archived).hasSize(1);
                assertThat(archived.get(0).getFileName().toString()).startsWith("LabUpload.original.hl7.");
                assertThat(archived.get(0)).hasBinaryContent("MSH|fixture PathNet content".getBytes(StandardCharsets.UTF_8));
            }
            // Read once, for all three readers.
            verify(sent).getBytes();
            verify(sent, never()).getInputStream();
        }
    }

    @Test
    void shouldArchiveOriginalBytesWithoutParsing_whenChecksumLookupFails() throws Exception {
        Path uploaded = Files.writeString(root.resolve("lookup-failure.hl7"), "MSH|lookup failure fixture");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any()))
                    .thenThrow(new IllegalStateException("synthetic checksum outage"));

            String outcome = execute(uploaded, "original.hl7");

            assertThat(outcome).isEqualTo("exception");
            assertThat(connections.constructed()).isEmpty();
            assertThat(transactions.commits).isZero();
            assertThat(transactions.rollbacks).isEqualTo(1);
            duplicateCheck.verify(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), anyString(), any()), never());
            try (var children = Files.list(documentDir)) {
                var archived = children.toList();
                assertThat(archived).hasSize(1);
                assertThat(archived.get(0).getFileName().toString()).startsWith("LabUpload.original.hl7.");
                assertThat(archived.get(0)).hasBinaryContent("MSH|lookup failure fixture".getBytes(StandardCharsets.UTF_8));
            }
            verify(sent).getBytes();
            verify(sent, never()).getInputStream();
        }
    }

    @Test
    void shouldSkipParseAndArchive_whenDuplicateCheckRejectsUpload() throws Exception {
        Path uploaded = Files.writeString(root.resolve("duplicate.hl7"), "MSH|duplicate PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(true);

            String outcome = execute(uploaded);

            assertThat(outcome).isEqualTo("uploadedPreviously");
            assertThat(connections.constructed()).isEmpty();
            assertThat(transactions.begun).isEqualTo(1);
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).isEmpty();
            }
            verify(sent).getBytes();
            verify(sent, never()).getInputStream();
        }
    }

    @Test
    void shouldRollBackChecksumAndReportException_whenMessageCannotBeStored() throws Exception {
        Path uploaded = Files.writeString(root.resolve("broken.hl7"), "MSH|broken PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>(List.of("MSH|1", "MSH|2"))));
             MockedConstruction<Message> messages = mockConstruction(Message.class, (message, context) -> {
                 if (context.getCount() == 2) {
                     doThrow(new java.sql.SQLException("result insert failed")).when(message).ToDatabase();
                 }
             })) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // The first message's rows and the checksum roll back with the failing second message,
            // so a retry stores the batch instead of being answered uploadedPreviously.
            assertThat(outcome).isEqualTo("exception");
            assertThat(messages.constructed()).hasSize(2);
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).hasSize(1);
            }
        }
    }

    @Test
    void shouldRollBackChecksumAndReportException_whenUploadHoldsNoMessages() throws Exception {
        Path uploaded = Files.writeString(root.resolve("empty.hl7"), "not a PathNet batch");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(null))) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // Before, an unreadable batch kept its checksum and left the outcome empty.
            assertThat(outcome).isEqualTo("exception");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
        }
    }

    @Test
    void shouldRollBackChecksumAndReportException_whenBatchDeclaresZeroMessages() throws Exception {
        Path uploaded = Files.writeString(root.resolve("zero.hl7"), "<Batch MessageCount=\"0\"/>");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             // Retrieve answers an empty list, not null, for a well-formed batch declaring no messages.
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>()));
             MockedConstruction<Message> messages = mockConstruction(Message.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // Committing here would record a checksum for a batch that stored nothing and refuse the retry.
            assertThat(outcome).isEqualTo("exception");
            assertThat(messages.constructed()).isEmpty();
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
        }
    }

    @Test
    void shouldRollBackStoredMessagesAndReportException_whenArchiveCannotBeWritten() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unarchived.hl7"), "MSH|unarchivable PathNet content");
        // A regular file where DOCUMENT_DIR should be: every archive write fails.
        Path notADirectory = Files.writeString(root.resolve("document-store"), "not a directory");
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>(List.of("MSH|1"))));
             MockedConstruction<Message> messages = mockConstruction(Message.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(notADirectory.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // Before, the messages and checksum committed first and the failed archive answered a
            // retryable "exception" that the retry then refused as uploadedPreviously.
            verify(messages.constructed().get(0)).ToDatabase();
            assertThat(outcome).isEqualTo("exception");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
        }
    }

    @Test
    void shouldAvoidSecondArchive_whenPartialWriteCannotBeDeleted() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unarchived.hl7"), "MSH|unarchivable PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>(List.of("MSH|1"))));
             MockedConstruction<Message> messages = mockConstruction(Message.class);
             MockedStatic<Files> files = mockStatic(Files.class, CALLS_REAL_METHODS)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            files.when(() -> Files.newOutputStream(any(Path.class),
                    eq(java.nio.file.StandardOpenOption.CREATE_NEW), eq(java.nio.file.StandardOpenOption.WRITE)))
                    .thenAnswer(invocation -> new java.io.FilterOutputStream((java.io.OutputStream) invocation.callRealMethod()) {
                        @Override
                        public void write(byte[] bytes, int offset, int length) throws java.io.IOException {
                            out.write(bytes, offset, Math.min(length, 3));
                            throw new java.io.IOException("synthetic full disk");
                        }
                    });
            files.when(() -> Files.deleteIfExists(any(Path.class)))
                    .thenThrow(new java.nio.file.AccessDeniedException("synthetic cleanup failure"));
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // Before, the messages and checksum committed first and the failed archive answered a
            // retryable "exception" that the retry then refused as uploadedPreviously.
            verify(messages.constructed().get(0)).ToDatabase();
            assertThat(outcome).isEqualTo("exception");
            assertThat(transactions.rollbacks).isEqualTo(1);
            assertThat(transactions.commits).isZero();
            files.verify(() -> Files.newOutputStream(any(Path.class),
                    eq(java.nio.file.StandardOpenOption.CREATE_NEW), eq(java.nio.file.StandardOpenOption.WRITE)), times(1));
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).hasSize(1);
            }
        }
    }

    @Test
    void shouldKeepSingleArchive_whenCommitOutcomeIsUnknown() throws Exception {
        Path uploaded = Files.writeString(root.resolve("unacknowledged.hl7"), "MSH|unacknowledged PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        transactions.failCommit = true;
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>(List.of("MSH|1"))));
             MockedConstruction<Message> messages = mockConstruction(Message.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // The batch may have committed with its archive, so the failure path must not archive
            // a second copy of it.
            assertThat(outcome).isEqualTo("exception");
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).hasSize(1);
            }
        }
    }

    @Test
    void shouldReplaceRolledBackArchiveWithSingleCopy_whenCommitRollsBack() throws Exception {
        Path uploaded = Files.writeString(root.resolve("rolledback.hl7"), "MSH|rolled back PathNet content");
        Path documentDir = Files.createDirectory(root.resolve("document-store"));
        transactions.rollBackOnCommit = true;
        try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class);
             MockedStatic<FileUploadCheck> duplicateCheck = mockStatic(FileUploadCheck.class, CALLS_REAL_METHODS);
             MockedConstruction<Connection> connections = mockConstruction(Connection.class, (connection, context) ->
                     when(connection.Retrieve(any(InputStream.class))).thenReturn(new ArrayList<>(List.of("MSH|1"))));
             MockedConstruction<Message> messages = mockConstruction(Message.class)) {
            CarlosProperties properties = mock(CarlosProperties.class);
            configuration.when(CarlosProperties::getInstance).thenReturn(properties);
            when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documentDir.toString());
            duplicateCheck.when(() -> FileUploadCheck.isFileRecorded(any(InputStream.class), any())).thenReturn(false);
            duplicateCheck.when(() -> FileUploadCheck.recordFile(anyString(), any(InputStream.class), eq("999998"), any()))
                    .thenReturn(1);

            String outcome = execute(uploaded);

            // The confirmed rollback removed the in-transaction archive, so the failure path wrote
            // the one diagnostic copy that remains.
            assertThat(outcome).isEqualTo("exception");
            assertThat(transactions.rollbacks).isEqualTo(1);
            try (var children = Files.list(documentDir)) {
                assertThat(children.toList()).hasSize(1);
            }
        }
    }

    private String execute(Path uploaded) throws IOException {
        return execute(uploaded, uploaded.getFileName().toString());
    }

    /** The content is read from the file whenever somebody asks for it, as with a real upload. */
    private String execute(Path uploaded, String name) throws IOException {
        sent = mock(MultipartFile.class);
        when(sent.getOriginalFilename()).thenReturn(name);
        when(sent.getBytes()).thenAnswer(_ -> Files.readAllBytes(uploaded));
        return newService().receive("999998", sent);
    }

    private PathNetLabImportService newService() {
        io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao checksumDao;
        try {
            checksumDao = io.github.carlos_emr.carlos.utility.SpringUtils.getBean(
                    io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class);
        } catch (IllegalStateException _) {
            checksumDao = mock(io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao.class);
        }
        return new PathNetLabImportService(
                mock(Hl7MessageDao.class),
                mock(Hl7MshDao.class),
                mock(Hl7PidDao.class),
                mock(Hl7OrcDao.class),
                mock(Hl7ObrDao.class),
                mock(Hl7ObxDao.class),
                mock(Hl7LinkDao.class),
                mock(PatientLabRoutingDao.class),
                mock(ProviderLabRoutingDao.class),
                mock(ProviderDao.class),
                mock(DemographicDao.class),
                mock(MrpRoutingService.class),
                checksumDao,
                transactions);
    }
}
