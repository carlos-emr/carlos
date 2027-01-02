/*
 * SPDX-FileCopyrightText: 2027 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
@Tag("lab")
class LabArchiveUnitTest {
    private static final LabArchive ARCHIVE = LabArchive.PATHL7;

    @Test
    void shouldIgnoreDirectoriesAndPreserveReportOrderAndLineEndings() throws IOException {
        var reports = ARCHIVE.read(archive(report(6).getBytes(StandardCharsets.UTF_8)));
        assertThat(reports.values()).containsExactly(report(1), report(2), report(3), report(4), report(5), report(6));
    }

    @Test
    void shouldRejectMissingOrIncompleteArchives() throws IOException {
        assertThatThrownBy(() -> ARCHIVE.read(null)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("Missing lab archive");
        var partial = archive(null);
        assertThatThrownBy(() -> ARCHIVE.read(partial)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("expected 6 reports, found 5");
    }

    @Test
    void shouldRejectBlankOrDuplicatedReportsEvenWhenTheEntryCountMatches() throws IOException {
        var blank = archive(new byte[0]);
        assertThatThrownBy(() -> ARCHIVE.read(blank)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("missing HL7 message header");
        var duplicate = archive(report(1).stripTrailing().getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> ARCHIVE.read(duplicate)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("duplicate report");
    }

    @Test
    void shouldRejectInvalidUtf8InsteadOfSubstitutingCharacters() throws IOException {
        var invalid = archive(new byte[]{'M', 'S', 'H', '|', (byte) 0xff});
        assertThatThrownBy(() -> ARCHIVE.read(invalid)).isInstanceOf(UncheckedIOException.class)
                .hasCauseInstanceOf(java.nio.charset.MalformedInputException.class);
    }

    private static String report(int id) {
        return "MSH|^~\\&|SYNTHETIC||||||ORU^R01|" + id + "|P|2.3\r\nOBX|1|TX|||résultat " + id + "\r\n";
    }

    private static ByteArrayInputStream archive(byte[] last) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("examples/"));
            for (int i = 1; i <= 6; i++) {
                if (i == 6 && last == null) {
                    break;
                }
                zip.putNextEntry(new ZipEntry("examples/" + (7 - i) + ".txt"));
                zip.write(i == 6 ? last : report(i).getBytes(StandardCharsets.UTF_8));
            }
        }
        return new ByteArrayInputStream(bytes.toByteArray());
    }
}
