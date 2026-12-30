/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

/**
 * Pins how a Ministry return file is stored in the document directory and copied to the MOH
 * inbox: a name holding a different file is never overwritten, a name holding the same bytes is
 * reused, and the inbox copy reports what became of it.
 *
 * @since 2026-12-10
 */
@Tag("unit")
@Tag("billing")
class MohFileStoreUnitTest {

    @TempDir
    Path tempDir;

    private final MohFileStore.RaUpload copies = new MohFileStore.RaUpload();

    @AfterEach
    void releaseCopies() {
        copies.close();
    }

    @Test
    void shouldRetainNewCopies_whenAnotherRequestReusedThemBeforeTheRefusal() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "original");
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        String name = MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
        MohFileStore.copyToInbox(original, name, inbox.toFile(), copies);
        try (var other = new MohFileStore.RaUpload()) {
            assertThat(MohFileStore.storeWithoutOverwriting(inbox.resolve(name), name, tempDir.toFile(), other))
                    .isEqualTo(name);
            copies.discardDuplicate(tempDir.toFile(), name, "original");
        }

        assertThat(tempDir.resolve(name)).hasContent("original");
        assertThat(inbox.resolve(name)).hasContent("original");
    }

    @Test
    void shouldRetainOnlyTheDownloadedCopy_whenAnOverlappingDownloadReusedTheInboxFile() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "original");
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        String name = MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
        MohFileStore.copyToInbox(original, name, inbox.toFile(), copies);
        assertThat(MohFileStore.storeWithoutOverwriting(original, name, tempDir.toFile(), copies)).isEqualTo(name);
        assertThat(MohFileStore.storeDownload(Files.readAllBytes(original), name, inbox.toFile())).isEqualTo(name);

        copies.discardDuplicate(tempDir.toFile(), name, "original");

        assertThat(tempDir.resolve(name)).doesNotExist();
        assertThat(inbox.resolve(name)).hasContent("original");
    }

    @Test
    void shouldKeepTheWholeUpload_whenOnlyOnePaymentDateMatches() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "first");
        Path upload = Files.writeString(tempDir.resolve("source"), "first\nsecond");
        String name = MohFileStore.storeWithoutOverwriting(upload, "copy", tempDir.toFile(), copies);

        copies.discardDuplicate(tempDir.toFile(), name, "original");

        assertThat(tempDir.resolve(name)).hasSameBinaryContentAs(upload);
        assertThat(original).hasContent("first");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "copy", "invalid.jsp"})
    void shouldKeepTheNewFile_whenTheOriginalCannotBeVerified(String original) throws Exception {
        Path upload = Files.writeString(tempDir.resolve("source"), "original");
        String name = MohFileStore.storeWithoutOverwriting(upload, "copy", tempDir.toFile(), copies);

        copies.discardDuplicate(tempDir.toFile(), name, original);

        assertThat(tempDir.resolve(name)).hasContent("original");
    }

    @Test
    void shouldKeepReplacements_whenNewCopiesHaveBeenMoved() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "original");
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        String name = MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
        MohFileStore.copyToInbox(original, name, inbox.toFile(), copies);
        Files.move(tempDir.resolve(name), tempDir.resolve("moved"));
        Files.writeString(tempDir.resolve(name), "original");
        Files.move(inbox.resolve(name), inbox.resolve("moved"));
        Files.createDirectory(inbox.resolve(name));

        copies.discardDuplicate(tempDir.toFile(), name, "original");

        assertThat(tempDir.resolve(name)).hasContent("original");
        assertThat(inbox.resolve(name)).isDirectory();
    }

    @Test
    void shouldStillCleanUpTheInbox_whenDocumentCleanupFails() throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "original");
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        String name = MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
        MohFileStore.copyToInbox(original, name, inbox.toFile(), copies);
        try (var _ = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("delete") && tempDir.resolve(name).equals(call.getArgument(0))) {
                throw new IOException("fixture cannot remove document");
            }
            return call.callRealMethod();
        })) {
            copies.discardDuplicate(tempDir.toFile(), name, "original");
        }

        assertThat(tempDir.resolve(name)).hasContent("original");
        assertThat(inbox.resolve(name)).doesNotExist();
    }

    @ParameterizedTest
    @ValueSource(strings = {"readFailed", "noFileKey", "reusedFileKey"})
    void shouldKeepCopies_whenFileIdentityCannotBeVerified(String failure) throws Exception {
        Path original = Files.writeString(tempDir.resolve("original"), "original");
        Path copy = tempDir.resolve("copy");
        BasicFileAttributes unknown = mock(BasicFileAttributes.class);
        if (!"readFailed".equals(failure)) {
            MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
            if ("reusedFileKey".equals(failure)) {
                when(unknown.fileKey()).thenReturn(Files.readAttributes(copy, BasicFileAttributes.class).fileKey());
                when(unknown.creationTime()).thenReturn(FileTime.fromMillis(1));
            }
        }
        try (var _ = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("readAttributes") && copy.equals(call.getArgument(0))) {
                if ("readFailed".equals(failure)) {
                    throw new IOException("fixture cannot identify upload");
                }
                return unknown;
            }
            return call.callRealMethod();
        })) {
            if ("readFailed".equals(failure)) {
                MohFileStore.storeWithoutOverwriting(original, "copy", tempDir.toFile(), copies);
            }
            copies.discardDuplicate(tempDir.toFile(), "copy", "original");
        }

        assertThat(copy).hasContent("original");
    }

    @Test
    void shouldStoreUnderNumberedName_whenTheDirectoryHoldsADifferentFile() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("documents"));
        Files.writeString(directory.resolve("X1234.001"), "old");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "new");

        String stored = MohFileStore.storeWithoutOverwriting(upload, "X1234.001", directory.toFile());

        assertThat(stored).isEqualTo("X1234.001-2");
        assertThat(directory.resolve("X1234.001")).hasContent("old");
        assertThat(directory.resolve("X1234.001-2")).hasContent("new");
    }

    @Test
    void shouldKeepTheName_whenTheDirectoryHoldsTheSameBytes() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("documents"));
        Files.writeString(directory.resolve("X1234.001"), "same");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "same");

        String stored = MohFileStore.storeWithoutOverwriting(upload, "X1234.001", directory.toFile());

        assertThat(stored).isEqualTo("X1234.001");
        try (var files = Files.list(directory)) {
            assertThat(files).containsExactly(directory.resolve("X1234.001"));
        }
    }

    @Test
    void shouldKeepTheMinistrysName_whenTheInboxHoldsNoOtherFileOfThatName() throws Exception {
        String name = "LU_A_FAKE_REPORT_NAME_OF_MORE_THAN_30_CHARACTERS.001";

        assertThat(download("report", name)).isEqualTo(name);
        assertThat(download("report", name)).isEqualTo(name);
        assertThat(tempDir.resolve(name)).hasContent("report");
    }

    @ParameterizedTest
    @CsvSource({"PL999999.001,PL999999.001-2,PL999999.001-3", "LUOU1234.XML,LUOU1234-2.XML,LUOU1234-3.XML",
            "reports.zip,reports-2.zip,reports-3.zip"})
    void shouldNumberADownload_whenItsNameIsTaken(String name, String second, String third) throws Exception {
        assertThat(download("last year", name)).isEqualTo(name);
        assertThat(download("this year", name)).isEqualTo(second);
        assertThat(download("next year", name)).isEqualTo(third);
        assertThat(download("this year", name)).isEqualTo(second);

        assertThat(tempDir.resolve(name)).hasContent("last year");
        assertThat(tempDir.resolve(second)).hasContent("this year");
        assertThat(tempDir.resolve(third)).hasContent("next year");
    }

    private String download(String content, String name) throws IOException {
        return MohFileStore.storeDownload(content.getBytes(StandardCharsets.UTF_8), name, tempDir.toFile());
    }

    @Test
    void shouldReportCopied_whenTheInboxNameIsFree() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        MohFileStore.InboxCopy copy = MohFileStore.copyToInbox(upload, "X1234.001", inbox.toFile());

        assertThat(copy).isEqualTo(MohFileStore.InboxCopy.COPIED);
        assertThat(inbox.resolve("X1234.001")).hasContent("report");
    }

    @Test
    void shouldReportNameTaken_whenTheInboxHoldsADifferentFile() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(inbox.resolve("X1234.001"), "other");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        MohFileStore.InboxCopy copy = MohFileStore.copyToInbox(upload, "X1234.001", inbox.toFile());

        assertThat(copy).isEqualTo(MohFileStore.InboxCopy.NAME_TAKEN);
        assertThat(inbox.resolve("X1234.001")).hasContent("other");
        try (var files = Files.list(inbox)) {
            assertThat(files).containsExactly(inbox.resolve("X1234.001"));
        }
    }

    @Test
    void shouldLogTheNameButNotTheContents_whenTheInboxHoldsADifferentFile() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(inbox.resolve("X1234.001"), "other");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "SYNTHETIC REPORT CONTENT");

        try (LogCapture log = LogCapture.forLogger(MohFileStore.class)) {
            assertThat(MohFileStore.copyToInbox(upload, "X1234.001", inbox.toFile()))
                    .isEqualTo(MohFileStore.InboxCopy.NAME_TAKEN);

            assertThat(log.messages()).singleElement().satisfies(message -> assertThat(message)
                    .contains("already holds a different file named X1234.001")
                    .doesNotContain("SYNTHETIC REPORT CONTENT"));
        }
    }

    @Test
    void shouldReportNameTaken_whenTheInboxHoldsADirectoryUnderTheName() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.createDirectory(inbox.resolve("X1234.001"));
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        assertThat(MohFileStore.copyToInbox(upload, "X1234.001", inbox.toFile()))
                .isEqualTo(MohFileStore.InboxCopy.NAME_TAKEN);
        assertThat(inbox.resolve("X1234.001")).isEmptyDirectory();
    }

    @Test
    void shouldReportCopied_whenTheInboxHoldsTheSameBytes() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Files.writeString(inbox.resolve("X1234.001"), "report");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        assertThat(MohFileStore.copyToInbox(upload, "X1234.001", inbox.toFile()))
                .isEqualTo(MohFileStore.InboxCopy.COPIED);
    }

    @Test
    void shouldReportFailed_whenTheInboxIsNotADirectory() throws Exception {
        Path notADirectory = Files.writeString(tempDir.resolve("inbox"), "a regular file");
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        try (LogCapture log = LogCapture.forLogger(MohFileStore.class)) {
            MohFileStore.InboxCopy copy = MohFileStore.copyToInbox(upload, "X1234.001", notADirectory.toFile());

            assertThat(copy).isEqualTo(MohFileStore.InboxCopy.FAILED);
            assertThat(log.messages()).singleElement().satisfies(message -> assertThat(message)
                    .contains("Could not copy the stored upload X1234.001 to the Ministry inbox"));
        }
        assertThat(notADirectory).hasContent("a regular file");
    }

    @Test
    void shouldReportFailed_whenPathValidationRefusesTheStoredName() throws Exception {
        Path inbox = Files.createDirectory(tempDir.resolve("inbox"));
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "report");

        // A blocked final extension: PathValidationUtils refuses it before anything is written.
        assertThat(MohFileStore.copyToInbox(upload, "X1234.jsp", inbox.toFile()))
                .isEqualTo(MohFileStore.InboxCopy.FAILED);
        assertThat(inbox).isEmptyDirectory();
    }

    @Test
    void shouldKeepNumberedName_withinTheStoredFileNameWidth() {
        String thirtyCharacters = "PA" + "x".repeat(MohFileStore.MAX_STORED_NAME_LENGTH - 2);

        String numbered = MohFileStore.numberedName(thirtyCharacters, 12);

        assertThat(numbered).hasSize(MohFileStore.MAX_STORED_NAME_LENGTH).endsWith("-12").startsWith("PA");
        assertThat(MohFileStore.numberedName("X1234.001", 1)).isEqualTo("X1234.001");
        assertThat(MohFileStore.numberedName(thirtyCharacters + "yz", 1)).isEqualTo(thirtyCharacters);

        String longXml = "LU_" + "A".repeat(35) + ".XML";
        String numberedXml = MohFileStore.numberedName(longXml, 12);
        assertThat(numberedXml).hasSize(MohFileStore.MAX_STORED_NAME_LENGTH).endsWith("-12.XML").startsWith("LU_");

        String longZip = "BATCH_" + "B".repeat(35) + ".zip";
        String numberedZip = MohFileStore.numberedName(longZip, 2);
        assertThat(numberedZip).hasSize(MohFileStore.MAX_STORED_NAME_LENGTH).endsWith("-2.zip").startsWith("BATCH_");
    }

    @Test
    void shouldRejectNullDownloadContent_withoutCreatingAnEmptyFile() {
        assertThatThrownBy(() -> MohFileStore.storeDownload(null, "X1234.001", tempDir.toFile()))
                .isInstanceOf(NullPointerException.class);
        assertThat(tempDir.resolve("X1234.001")).doesNotExist();
    }

    @Test
    void shouldReuseTheSourceName_whenTheSourceIsAlreadyInTheDirectory() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("documents"));
        Path stored = Files.writeString(directory.resolve("X1234.001"), "report");

        assertThat(MohFileStore.storeWithoutOverwriting(stored, "X1234.001", directory.toFile()))
                .isEqualTo("X1234.001");
        assertThat(stored).hasContent("report");
    }

    @Test
    void shouldLeaveAnInboxDirectoryAlone_whenDownloadNeedsANewName() throws Exception {
        Path taken = Files.createDirectory(tempDir.resolve("X1"));
        assertThat(download("new", "X1")).isEqualTo("X1-2");
        assertThat(taken).isEmptyDirectory();
        assertThat(tempDir.resolve("X1-2")).hasContent("new");
    }

    @Test
    void shouldReleaseTheNewName_whenWritingADownloadFails() throws Exception {
        Path target = tempDir.resolve("X1");
        try (var _ = mockStatic(Files.class, call -> {
            if (call.getMethod().getName().equals("write") && target.equals(call.getArgument(0))) {
                throw new IOException("fixture cannot finish download");
            }
            return call.callRealMethod();
        })) {
            assertThatThrownBy(() -> download("new", "X1"))
                    .isInstanceOf(IOException.class).hasMessage("fixture cannot finish download");
        }
        assertThat(target).doesNotExist();
        assertThat(download("new", "X1")).isEqualTo("X1");
    }

    @Test
    void shouldRefuse_whenEveryNumberedNameIsTaken() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("documents"));
        Files.writeString(directory.resolve("X1"), "other");
        for (int number = 2; number <= 999; number++) {
            Files.writeString(directory.resolve("X1-" + number), "other");
        }
        Path upload = Files.writeString(tempDir.resolve("upload.tmp"), "new");
        byte[] content = Files.readAllBytes(upload);
        File dir = directory.toFile();

        assertThatThrownBy(() -> MohFileStore.storeDownload(content, "X1", dir))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No free name");
        assertThatThrownBy(() -> MohFileStore.storeWithoutOverwriting(upload, "X1", dir))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("No free name");
    }
}
