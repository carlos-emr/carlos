/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore;
import io.github.carlos_emr.carlos.billings.ca.on.MohFileStore.InboxCopy;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService.Duplicate;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService.ImportOutcome;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Real files in a temporary directory; only the reading of the advice into the database is a mock. */
@Tag("unit")
@Tag("billing")
class RaUploadImportServiceUnitTest {

    private static final List<String> SETTINGS =
            List.of("DOCUMENT_DIR", "ONEDT_INBOX", "ONEDT_ARCHIVE", "moh_file_management_enabled");

    @TempDir
    private Path tempDir;

    private final Map<String, String> settingsBefore = new HashMap<>();
    private final BillingOnRaService advices = mock(BillingOnRaService.class);
    private final RaUploadImportService service = new RaUploadImportService(new OnRaImportService(advices));
    private Path documents;
    private Path inbox;
    private Path archive;

    @BeforeEach
    void setUp() throws IOException {
        for (String name : SETTINGS) {
            settingsBefore.put(name, CarlosProperties.getInstance().getProperty(name));
        }
        documents = Files.createDirectory(tempDir.resolve("documents"));
        inbox = Files.createDirectory(tempDir.resolve("inbox"));
        archive = Files.createDirectory(tempDir.resolve("archive"));
        set("DOCUMENT_DIR", documents.toString());
        set("ONEDT_INBOX", inbox.toString());
        set("ONEDT_ARCHIVE", archive.toString());
        set("moh_file_management_enabled", "false");
    }

    @AfterEach
    void tearDown() {
        settingsBefore.forEach(RaUploadImportServiceUnitTest::set);
    }

    private static void set(String name, String value) {
        if (value == null) {
            CarlosProperties.getInstance().remove(name);
        } else {
            CarlosProperties.getInstance().setProperty(name, value);
        }
    }

    private static MultipartFile file(String name, String content) {
        return new MockMultipartFile("file1", name, "text/plain", content.getBytes(StandardCharsets.UTF_8));
    }

    private void verifyImported(String storedName) throws Exception {
        verify(advices).importRAFile(documents.resolve(storedName).toString());
        verifyNoMoreInteractions(advices);
    }

    private static List<String> namesIn(Path directory) throws IOException {
        try (var files = Files.list(directory)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void shouldImportAFileOfTheInbox_afterCopyingIt() throws Exception {
        Files.writeString(inbox.resolve("PA1234.001"), "FAKE remittance");

        RaUploadImportService.Result result = service.importFromInbox("PA1234.001");

        assertThat(documents.resolve("PA1234.001")).hasContent("FAKE remittance");
        assertThat(inbox.resolve("PA1234.001")).hasContent("FAKE remittance");
        assertThat(result.isEveryFileStored()).isTrue();
        assertThat(result.imported()).isEqualTo(new OnRaImportService.Result(ImportOutcome.IMPORTED, null));
        verifyImported("PA1234.001");
    }

    @Test
    void shouldImportAFileOfTheArchive_whenTheInboxDoesNotHaveIt() throws Exception {
        Files.writeString(archive.resolve("PA1234.001"), "FAKE remittance");

        assertThat(service.importFromInbox("PA1234.001").isEveryFileStored()).isTrue();

        verifyImported("PA1234.001");
    }

    /** The name is decoded once, by the server. */
    @ParameterizedTest
    @ValueSource(strings = {"PA 100%.001", "PA+1234.001", "PA%41.001"})
    void shouldTakeTheNameAsItIs_forSignsOfAnAddress(String name) throws Exception {
        Files.writeString(inbox.resolve(name), "FAKE remittance");

        assertThat(service.importFromInbox(name).isEveryFileStored()).isTrue();

        verifyImported(name);
    }

    @Test
    void shouldLookIntoTheOtherDirectory_whenOneSettingIsMissing() throws Exception {
        set("ONEDT_INBOX", null);
        Files.writeString(archive.resolve("PA1234.001"), "FAKE remittance");
        assertThat(service.importFromInbox("PA1234.001").isEveryFileStored()).isTrue();

        set("ONEDT_INBOX", inbox.toString());
        set("ONEDT_ARCHIVE", null);
        assertThat(service.importFromInbox("PA9999.001").isEveryFileStored()).isFalse();

        verifyImported("PA1234.001");
    }

    @Test
    void shouldStoreUnderNumberedName_whenAnOlderFileHasTheUploadedName() throws Exception {
        Files.writeString(documents.resolve("PA1234.001"), "older remittance");

        RaUploadImportService.Result result = service.importUploaded(List.of(file("PA1234.001", "newer remittance")));

        assertThat(documents.resolve("PA1234.001")).hasContent("older remittance");
        assertThat(documents.resolve("PA1234.001-2")).hasContent("newer remittance");
        assertThat(result.isEveryFileStored()).isTrue();
        assertThat(result.inboxCopies()).isEmpty();
        verifyImported("PA1234.001-2");
    }

    @Test
    void shouldKeepTheName_whenTheSameFileIsUploadedAgain() throws Exception {
        Files.writeString(documents.resolve("PA1234.001"), "same remittance");

        service.importUploaded(List.of(file("PA1234.001", "same remittance")));

        assertThat(namesIn(documents)).containsExactly("PA1234.001");
        verifyImported("PA1234.001");
    }

    @Test
    void shouldKeepOwnerOnlyPermissions_whenSpoolingUploadedBytes() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"));

        Path spool = RaUploadImportService.spool(file("PA1234.001", "FAKE remittance for spool testing"));

        try {
            assertThat(spool).hasContent("FAKE remittance for spool testing");
            assertThat(Files.getPosixFilePermissions(spool)).isEqualTo(PosixFilePermissions.fromString("rw-------"));
        } finally {
            Files.deleteIfExists(spool);
        }
    }

    @Test
    void shouldDeleteSpool_whenTheUploadStreamFails() throws Exception {
        Path spoolFile = Files.createFile(tempDir.resolve("part.tmp"));
        IOException readFailure = new IOException("fixture cannot read upload");

        IOException failure = spoolFailure(spoolFile, readFailure);

        assertThat(failure).isSameAs(readFailure);
        assertThat(spoolFile).doesNotExist();
    }

    @Test
    void shouldKeepUploadFailure_whenSpoolCleanupAlsoFails() throws Exception {
        Path nonEmptyDirectory = Files.createDirectory(tempDir.resolve("spool-directory"));
        Files.createFile(nonEmptyDirectory.resolve("fixture-entry"));
        IOException readFailure = new IOException("fixture cannot read upload");

        IOException failure = spoolFailure(nonEmptyDirectory, readFailure);

        assertThat(failure).isSameAs(readFailure);
        assertThat(failure.getSuppressed()).singleElement().isInstanceOf(DirectoryNotEmptyException.class);
    }

    private static IOException spoolFailure(Path spool, IOException readFailure) throws IOException {
        MultipartFile unreadable = mock(MultipartFile.class);
        when(unreadable.getInputStream()).thenThrow(readFailure);
        try (var paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.createSecureTempFile("carlos-moh-upload-", ".tmp"))
                    .thenReturn(spool.toFile());
            return assertThrows(IOException.class, () -> RaUploadImportService.spool(unreadable));
        }
    }

    @Test
    void shouldImportNothing_whenNoFileWasChosen() throws Exception {
        RaUploadImportService.Result result = service.importUploaded(List.of(file("", "1")));

        assertThat(result.isEveryFileStored()).isTrue();
        assertThat(result.imported().outcome()).isEqualTo(ImportOutcome.EMPTY_FILENAME);
        assertThat(namesIn(documents)).isEmpty();
        verifyNoInteractions(advices);
    }

    @Test
    void shouldNotOverwriteStoredFile_whenAnInboxFileOfThatNameIsProcessed() throws Exception {
        Files.writeString(documents.resolve("PA1234.001"), "older remittance");
        Files.writeString(inbox.resolve("PA1234.001"), "newer remittance");

        service.importFromInbox("PA1234.001");

        assertThat(documents.resolve("PA1234.001")).hasContent("older remittance");
        assertThat(documents.resolve("PA1234.001-2")).hasContent("newer remittance");
        verifyImported("PA1234.001-2");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "missing directory")
    void shouldSayThatAFileWasNotStored_withoutADirectoryForDocuments(String setting) throws Exception {
        set("DOCUMENT_DIR", "missing directory".equals(setting) ? tempDir.resolve("no-such-directory").toString() : setting);
        Files.writeString(inbox.resolve("PA1234.001"), "FAKE remittance");

        assertThat(service.importUploaded(List.of(file("PA1234.001", "FAKE remittance"))).isEveryFileStored()).isFalse();
        assertThat(service.importFromInbox("PA1234.001").isEveryFileStored()).isFalse();

        verifyNoInteractions(advices);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "PA9999.001", "..", "subfolder/", "PA1234.001\0.txt"})
    void shouldImportNothing_whenTheNamedFileCannotBeFound(String filename) throws Exception {
        RaUploadImportService.Result result = service.importFromInbox(filename);

        assertThat(result.isEveryFileStored()).isFalse();
        assertThat(result.imported().outcome()).isEqualTo(ImportOutcome.EMPTY_FILENAME);
        assertThat(namesIn(documents)).isEmpty();
        verifyNoInteractions(advices);
    }

    @Test
    void shouldDiscardOnlyNewCopies_whenRenamedUploadIsRefused() throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(documents.resolve("PA0002.001"), "different");
        refuseAsDuplicate("PA0002.001-2");

        RaUploadImportService.Result result = service.importUploaded(
                List.of(file("PA0003.001", "original"), file("PA0002.001", "original")));

        assertRefusedAsDuplicate(result);
        assertThat(documents.resolve("PA0002.001-2")).doesNotExist();
        assertThat(inbox.resolve("PA0002.001-2")).doesNotExist();
        assertThat(documents.resolve("PA0001.001")).hasContent("original");
        assertThat(documents.resolve("PA0002.001")).hasContent("different");
        assertThat(documents.resolve("PA0003.001")).hasContent("original");
        assertThat(inbox.resolve("PA0003.001")).hasContent("original");
    }

    @Test
    void shouldKeepNamedSource_whenImportFromInboxIsRefused() throws Exception {
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(inbox.resolve("PA0002.001"), "original");
        refuseAsDuplicate("PA0002.001");

        assertRefusedAsDuplicate(service.importFromInbox("PA0002.001"));

        assertThat(documents.resolve("PA0002.001")).doesNotExist();
        assertThat(inbox.resolve("PA0002.001")).hasContent("original");
    }

    @ParameterizedTest
    @ValueSource(strings = {"original", "different"})
    void shouldKeepExistingFiles_whenDuplicateUploadReusesAName(String inboxContents) throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(documents.resolve("PA0001.001"), "original");
        Files.writeString(documents.resolve("PA0002.001"), "original");
        Files.writeString(inbox.resolve("PA0002.001"), inboxContents);
        refuseAsDuplicate("PA0002.001");

        assertRefusedAsDuplicate(service.importUploaded(List.of(file("PA0002.001", "original"))));

        assertThat(documents.resolve("PA0002.001")).hasContent("original");
        assertThat(inbox.resolve("PA0002.001")).hasContent(inboxContents);
    }

    /** The import finds the file in its place and then says that the advice was imported from {@code PA0001.001}. */
    private void refuseAsDuplicate(String storedName) throws Exception {
        doAnswer(call -> {
            assertThat(documents.resolve(storedName)).hasContent("original");
            throw new RaAlreadyImportedException("PA0001.001", "20261115", "123.45");
        }).when(advices).importRAFile(documents.resolve(storedName).toString());
    }

    private static void assertRefusedAsDuplicate(RaUploadImportService.Result result) {
        assertThat(result.isEveryFileStored()).isTrue();
        assertThat(result.imported()).isEqualTo(new OnRaImportService.Result(ImportOutcome.ALREADY_IMPORTED,
                new Duplicate("PA0001.001", "20261115", "123.45", true)));
    }

    @Test
    void shouldCopyStoredUploadToInbox_whenFileManagementIsOn() throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(documents.resolve("PA1234.001"), "older remittance");

        RaUploadImportService.Result result = service.importUploaded(List.of(file("PA1234.001", "newer remittance")));

        assertThat(inbox.resolve("PA1234.001-2")).hasContent("newer remittance");
        assertThat(result.inboxCopies()).hasSize(1).doesNotContain(InboxCopy.FAILED, InboxCopy.NAME_TAKEN);
        verifyImported("PA1234.001-2");
    }

    /** A copy under a numbered name would be imported as a new advice from the page of the Ministry files. */
    @Test
    void shouldNotCopyToInboxAndWarn_whenTheInboxHoldsADifferentFileUnderTheStoredName() throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(inbox.resolve("PA1234.001"), "inbox remittance");

        RaUploadImportService.Result result = service.importUploaded(List.of(file("PA1234.001", "uploaded remittance")));

        assertThat(documents.resolve("PA1234.001")).hasContent("uploaded remittance");
        assertThat(namesIn(inbox)).containsExactly("PA1234.001");
        assertThat(inbox.resolve("PA1234.001")).hasContent("inbox remittance");
        assertThat(result.inboxCopies()).containsExactly(InboxCopy.NAME_TAKEN);
        assertThat(result.isEveryFileStored()).isTrue();
        verifyImported("PA1234.001");
    }

    @Test
    void shouldTreatInboxCopyAsMade_whenTheInboxHoldsTheSameFileUnderTheStoredName() throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(inbox.resolve("PA1234.001"), "same remittance");

        RaUploadImportService.Result result = service.importUploaded(List.of(file("PA1234.001", "same remittance")));

        assertThat(namesIn(inbox)).containsExactly("PA1234.001");
        assertThat(result.inboxCopies()).hasSize(1).doesNotContain(InboxCopy.FAILED, InboxCopy.NAME_TAKEN);
    }

    /** The same name, so the import finds the file it already imported instead of a new one. */
    @Test
    void shouldResolveInboxImportToTheStoredFile_whenTheCopyIsImportedFromTheInbox() throws Exception {
        set("moh_file_management_enabled", "true");
        Files.writeString(documents.resolve("PA1234.001"), "older remittance");
        service.importUploaded(List.of(file("PA1234.001", "newer remittance")));

        assertThat(service.importFromInbox("PA1234.001-2").isEveryFileStored()).isTrue();

        assertThat(inbox.resolve("PA1234.001-2")).hasContent("newer remittance");
        assertThat(namesIn(documents)).containsExactly("PA1234.001", "PA1234.001-2");
    }

    @Test
    void shouldImportTheLastStoredFile_whenOneOfSeveralCannotBeStored() throws Exception {
        // Every stored name of the second file would leave the document directory.
        RaUploadImportService.Result result =
                service.importUploaded(List.of(file("PA1234.001", "FAKE remittance"), file("..", "other remittance")));

        assertThat(documents.resolve("PA1234.001")).hasContent("FAKE remittance");
        assertThat(result.isEveryFileStored()).isFalse();
        assertThat(result.imported().outcome()).isEqualTo(ImportOutcome.IMPORTED);
        verifyImported("PA1234.001");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "missing directory")
    void shouldImportTheStoredUploadAndWarn_whenTheInboxCopyCannotBeMade(String setting) throws Exception {
        set("moh_file_management_enabled", "true");
        set("ONEDT_INBOX", "missing directory".equals(setting) ? tempDir.resolve("no-such-directory").toString() : setting);

        RaUploadImportService.Result result = service.importUploaded(List.of(file("PA1234.001", "newer remittance")));

        assertThat(documents.resolve("PA1234.001")).hasContent("newer remittance");
        assertThat(result.isEveryFileStored()).isTrue();
        assertThat(result.inboxCopies()).containsExactly(InboxCopy.FAILED);
        verifyImported("PA1234.001");
    }

    @Test
    void shouldStoreOneCopy_whenTheSameFileIsStoredConcurrently() throws Exception {
        Path upload = tempDir.resolve("upload.tmp");
        byte[] content = new byte[8 * 1024 * 1024];
        new Random(7).nextBytes(content);
        Files.write(upload, content);
        int requests = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(requests);
        try {
            List<Future<String>> stored = new ArrayList<>();
            for (int i = 0; i < requests; i++) {
                stored.add(pool.submit(() -> {
                    start.await();
                    return MohFileStore.storeWithoutOverwriting(upload, "PA1234.001", documents.toFile());
                }));
            }
            start.countDown();
            for (Future<String> name : stored) {
                assertThat(name.get(60, TimeUnit.SECONDS)).isEqualTo("PA1234.001");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(namesIn(documents)).containsExactly("PA1234.001");
        assertThat(Files.mismatch(upload, documents.resolve("PA1234.001"))).isEqualTo(-1L);
    }

    @Test
    void shouldKeepNumberedName_withinTheStoredFileNameWidth() {
        String longName = "P" + "x".repeat(29);

        assertThat(MohFileStore.numberedName("PA1234.001", 1)).isEqualTo("PA1234.001");
        assertThat(MohFileStore.numberedName(longName + "yz", 1)).isEqualTo(longName);
        assertThat(MohFileStore.numberedName("PA1234.001", 2)).isEqualTo("PA1234.001-2");
        assertThat(MohFileStore.numberedName(longName, 12))
                .hasSize(MohFileStore.MAX_STORED_NAME_LENGTH)
                .startsWith("P")
                .endsWith("-12");
    }
}
