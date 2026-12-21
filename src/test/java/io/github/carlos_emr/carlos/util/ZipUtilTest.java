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
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.test.logging.LogCapture;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("zip utility tests")
@Tag("unit")
@Tag("fast")
class ZipUtilTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("unzipXML should handle short entry names")
    void shouldUnzipXml_whenEntryNameIsShort() throws Exception {
        Path zipPath = tempDir.resolve("short.zip");
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            zipOutputStream.putNextEntry(new ZipEntry("a"));
            zipOutputStream.write("data".getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
        }

        boolean result = zip.unzipXML(tempDir.toString(), "short.zip");

        assertThat(result).isTrue();
        assertThat(Files.readString(tempDir.resolve("a.xml"))).isEqualTo("data");
    }

    @Test
    void shouldKeepNestedDestinationsAndPreserveEmbeddedZipNames() throws Exception {
        try (var archive = new ZipOutputStream(Files.newOutputStream(tempDir.resolve("nested.zip")))) {
            archive.putNextEntry(new ZipEntry("reports/billing"));
            archive.write("invoice".getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
            archive.putNextEntry(new ZipEntry("reports/records.ZIP"));
            archive.write(new byte[] {1, 2, 3});
            archive.closeEntry();
        }

        assertThat(zip.unzipXML(tempDir.toString(), "nested.zip")).isTrue();
        assertThat(Files.readString(tempDir.resolve("reports/billing.xml"))).isEqualTo("invoice");
        assertThat(Files.readAllBytes(tempDir.resolve("reports/records.ZIP"))).containsExactly(1, 2, 3);
        assertThat(tempDir.resolve("unzip_archive/nested.zip")).isRegularFile();
    }

    @Test
    void shouldLeaveOriginalsUntouchedWhenAnImportWouldOverwriteAnExistingFile() throws Exception {
        Files.writeString(tempDir.resolve("existing.xml"), "original");
        try (var archive = new ZipOutputStream(Files.newOutputStream(tempDir.resolve("duplicate.zip")))) {
            archive.putNextEntry(new ZipEntry("first"));
            archive.closeEntry();
            archive.putNextEntry(new ZipEntry("existing"));
            archive.closeEntry();
        }

        assertThat(zip.unzipXML(tempDir.toString(), "duplicate.zip")).isFalse();
        assertThat(Files.readString(tempDir.resolve("existing.xml"))).isEqualTo("original");
        assertThat(tempDir.resolve("first.xml")).doesNotExist();
        assertThat(tempDir.resolve("duplicate.zip")).isRegularFile();
    }

    @Test
    @DisplayName("unzipXML should block ZIP Slip entries that escape the target directory")
    void shouldBlockZipSlip_whenEntryNameEscapesTargetDirectory() throws Exception {
        // unzipXML appends ".xml" to non-.zip entries, so "../slip-evil" becomes "../slip-evil.xml",
        // which resolves OUTSIDE tempDir. PathValidationUtils.validateZipEntryPath must reject it so
        // the entry is skipped, while a benign sibling entry still extracts normally.
        Path zipPath = tempDir.resolve("evil.zip");
        try (ZipOutputStream zipOutputStream = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            zipOutputStream.putNextEntry(new ZipEntry("../slip-evil"));
            zipOutputStream.write("pwned".getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
            zipOutputStream.putNextEntry(new ZipEntry("good"));
            zipOutputStream.write("safe".getBytes(StandardCharsets.UTF_8));
            zipOutputStream.closeEntry();
        }

        boolean result = zip.unzipXML(tempDir.toString(), "evil.zip");

        // Extraction completes (malicious entry skipped, not fatal).
        assertThat(result).isTrue();
        // The escaping entry was NOT written outside the extraction directory.
        assertThat(tempDir.getParent().resolve("slip-evil.xml")).doesNotExist();
        // The benign entry still extracted inside the directory.
        assertThat(Files.readString(tempDir.resolve("good.xml"))).isEqualTo("safe");
    }

    @Test
    @DisplayName("unzipXML should omit invalid file name before logging")
    void shouldOmitFileName_whenZipExtensionIsMissing() {
        try (LogCapture capture = LogCapture.forLogger(zip.class)) {
            boolean result = zip.unzipXML(tempDir.toString(), "claim\r\nforged.txt");

            assertThat(result).isFalse();
            assertThat(capture.messages()).hasSize(1);
            String logged = capture.messages().get(0);
            assertThat(logged).doesNotContain("\r").doesNotContain("\n");
            assertThat(logged).doesNotContain("claim\r\nforged.txt", "claim\\r\\nforged.txt", "forged.txt");
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"2,20,4", "8,4,4", "8,20,2"})
    void shouldLeaveNoPartialFiles_whenArchiveExceedsAnyBudget(int entry, int total, int count) throws Exception {
        Path archive = tempDir.resolve("messages.zip");
        try (var zipOutput = new ZipOutputStream(Files.newOutputStream(archive))) {
            zipOutput.putNextEntry(new ZipEntry("dir/"));
            zipOutput.putNextEntry(new ZipEntry("first"));
            zipOutput.write(new byte[2]);
            zipOutput.putNextEntry(new ZipEntry("dir/second"));
            zipOutput.write(new byte[3]);
        }
        assertThat(zip.unzipXML(tempDir.toString(), "messages.zip", entry, total, count)).isFalse();
        try (var files = Files.list(tempDir)) {
            assertThat(files.toList()).containsExactly(archive);
        }
        assertThat(zip.unzipXML(tempDir.toString(), "messages.zip", 3, 5, 3)).isTrue();
        assertThat(tempDir.resolve("dir/second.xml")).hasSize(3);
        assertThat(tempDir.resolve("dir/.xml")).doesNotExist();
    }
}
