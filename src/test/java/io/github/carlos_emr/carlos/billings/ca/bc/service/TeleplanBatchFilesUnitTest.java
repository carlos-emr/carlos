/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

/** Recovery contracts for interrupted legacy exports. @since 2026-11-09 */
@Tag("unit")
class TeleplanBatchFilesUnitTest {
    @TempDir Path directory;
    private static final String CLAIM = "HK81234.001";
    private static final String HTML = "HK91234_001.htm";

    @Test
    void shouldFinishTheLastRecordOnce_whenPublishingTheSubmissionAndReport() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        String name = "HL261212_120000_001";
        String report = name + ".html";
        Path batch = files.stage(Map.of(name, "VS1\r\nC02\r", report, "html"), Map.of(name, 42, report, 42));
        files.publish(batch);
        files.recover((id, filename) -> id == 42);
        assertThat(Files.readString(directory.resolve(name))).isEqualTo("VS1\r\nC02\r\n");
        assertThat(directory.resolve(report)).hasContent("html" + System.lineSeparator());
    }

    @Test
    void shouldRecoverInterruptedPrivateCopies_whenHardLinksAreUnavailable() throws Exception {
        var files = new TeleplanBatchFiles(directory, (target, source) -> {
            throw new UnsupportedOperationException("no links");
        });
        Path batch = files.stage(Map.of(CLAIM, "complete"), Map.of(CLAIM, 42));
        Files.writeString(batch.resolve("copy-incomplete"), "partial");
        files.recover((id, name) -> true);
        assertThat(directory.resolve(CLAIM)).hasContent("complete" + System.lineSeparator());
        assertThat(batch).doesNotExist();

        Path rolledBack = files.stage(Map.of(HTML, "uncommitted"), Map.of(HTML, 43));
        Files.writeString(rolledBack.resolve("copy-incomplete"), "partial");
        files.recover((id, name) -> false);
        assertThat(directory.resolve(HTML)).doesNotExist();
        assertThat(rolledBack).doesNotExist();
    }

    @Test
    void shouldNeverReplaceAnotherFile_whenLinkCreationRacesAnExistingDestination() throws Exception {
        var files = new TeleplanBatchFiles(directory, (target, source) -> {
            Files.writeString(target, "operator file");
            throw new java.nio.file.FileAlreadyExistsException(target.toString());
        });
        Path batch = files.stage(Map.of(CLAIM, "submission"), Map.of(CLAIM, 42));
        assertThatThrownBy(() -> files.publish(batch)).isInstanceOf(java.nio.file.FileAlreadyExistsException.class);
        assertThat(directory.resolve(CLAIM)).hasContent("operator file");
        assertThat(batch.resolve(CLAIM)).hasContent("submission" + System.lineSeparator());
    }

    @Test
    void shouldRefuseCrossDeviceCopies_beforeExposingAnyBytes() throws Exception {
        var zip = directory.resolve("separate.zip");
        try (var other = java.nio.file.FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
            var staged = Files.writeString(other.getPath("/claim"), "submission");
            assertThatThrownBy(() -> TeleplanBatchFiles.publishCopy(staged, directory.resolve(CLAIM)))
                    .isInstanceOf(java.io.IOException.class).hasMessageContaining("share a filesystem");
            assertThat(directory.resolve(CLAIM)).doesNotExist();
        }
    }

    @Test
    void shouldDiscardOwnedArtifacts_whenDatabaseConfirmsRollback() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim", HTML, "synthetic report"), Map.of(CLAIM, 42, HTML, 42));
        files.publish(journal);
        files.recover((id, filename) -> false);
        assertThat(directory.resolve(CLAIM)).doesNotExist();
        assertThat(directory.resolve(HTML)).doesNotExist();
        assertThat(journal).doesNotExist();
    }

    @Test
    void shouldRestoreCompleteArtifacts_whenCommitSucceededButAcknowledgementWasLost() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim", HTML, "synthetic report"), Map.of(CLAIM, 42, HTML, 42));
        files.publish(journal);
        Files.delete(directory.resolve(HTML));
        files.recover((id, filename) -> id == 42);
        assertThat(directory.resolve(CLAIM)).hasContent("synthetic claim" + System.lineSeparator());
        assertThat(directory.resolve(HTML)).hasContent("synthetic report" + System.lineSeparator());
        assertThat(journal).doesNotExist();
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {CLAIM, HTML})
    void shouldFinishCommittedCleanup_whenAStagedArtifactHasAlreadyBeenDeleted(String removed) throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim", HTML, "synthetic report"), Map.of(CLAIM, 42, HTML, 42));
        files.publish(journal);
        Files.delete(journal.resolve(removed));
        files.recover((id, filename) -> id == 42);
        files.recover((id, filename) -> id == 42);
        assertThat(directory.resolve(CLAIM)).hasContent("synthetic claim" + System.lineSeparator());
        assertThat(directory.resolve(HTML)).hasContent("synthetic report" + System.lineSeparator());
        assertThat(journal).doesNotExist();
    }

    @Test
    void shouldFinishRetiredJournalCleanup_withoutConsultingTheDatabaseAgain() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim"), Map.of(CLAIM, 42));
        files.publish(journal);
        Files.delete(journal.resolve("manifest.properties"));
        files.recover((id, filename) -> { throw new AssertionError("Retired journal must not query activity"); });
        assertThat(directory.resolve(CLAIM)).hasContent("synthetic claim" + System.lineSeparator());
        assertThat(journal).doesNotExist();
    }

    @Test
    void shouldRetainEvidence_whenCommittedPublishedAndStagedArtifactsAreBothMissing() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim"), Map.of(CLAIM, 42));
        Files.delete(journal.resolve(CLAIM));
        assertThatThrownBy(() -> files.recover((id, filename) -> true)).isInstanceOf(java.io.IOException.class);
        assertThat(journal.resolve("manifest.properties")).isRegularFile();
    }

    @Test
    void shouldPreserveChangedArtifactsAndJournal_whenRecoveryCannotProveOwnership() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim"), Map.of(CLAIM, 42));
        files.publish(journal);
        // Replace, rather than modifying the hard-linked staging copy.
        Files.delete(directory.resolve(CLAIM));
        Files.writeString(directory.resolve(CLAIM), "operator replacement");
        assertThatThrownBy(() -> files.recover((id, filename) -> false)).isInstanceOf(java.io.IOException.class);
        assertThat(directory.resolve(CLAIM)).hasContent("operator replacement");
        assertThat(journal).isDirectory();
    }

    @Test
    void shouldRefuseMixedCommitEvidence_withoutRemovingAnyFile() throws Exception {
        var files = new TeleplanBatchFiles(directory);
        Path journal = files.stage(Map.of(CLAIM, "synthetic claim", HTML, "synthetic report"), Map.of(CLAIM, 42, HTML, 42));
        files.publish(journal);
        assertThatThrownBy(() -> files.recover((id, filename) -> CLAIM.equals(filename))).isInstanceOf(java.io.IOException.class);
        assertThat(directory.resolve(CLAIM)).exists();
        assertThat(directory.resolve(HTML)).exists();
        assertThat(journal).exists();
    }

    @Test
    void shouldRefuseExistingOrEscapingFilenames_withoutOverwritingThem() throws Exception {
        Files.writeString(directory.resolve(CLAIM), "existing content");
        var files = new TeleplanBatchFiles(directory);
        assertThatThrownBy(() -> files.stage(Map.of(CLAIM, "replacement"), Map.of(CLAIM, 42))).isInstanceOf(java.io.IOException.class);
        assertThatThrownBy(() -> files.stage(Map.of("../escape", "replacement"), Map.of("../escape", 42))).isInstanceOf(java.io.IOException.class);
        files.recover((id, filename) -> false);
        assertThat(directory.resolve(CLAIM)).hasContent("existing content");
    }
}
