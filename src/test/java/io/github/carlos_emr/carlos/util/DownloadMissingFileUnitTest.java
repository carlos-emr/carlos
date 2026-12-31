/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.util;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;

/** Exercises the download of a stored file with real filesystem IO. */
@Tag("unit")
@Tag("security")
class DownloadMissingFileUnitTest {
    @TempDir
    Path directory;

    @Test
    void shouldReturnNotFoundWithoutAttachmentHeaders_whenTheFileIsMissing() throws Exception {
        assertNothingIsSent(download("missing.txt", directory.toString()));
    }

    @Test
    void shouldStreamTheExistingFile_whenItIsThere() throws Exception {
        byte[] bytes = new byte[] {0, 1, (byte) 255, 10};
        Files.write(directory.resolve("report.bin"), bytes);
        var response = download("report.bin", directory.toString());
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"report.bin\"");
        assertThat(response.getHeader("Content-Length")).isEqualTo("4");
        assertThat(response.getContentAsByteArray()).containsExactly(bytes);
    }

    @Test
    void shouldReturnNotFound_whenTheDirectoryCannotBeCanonicalized() throws Exception {
        assertNothingIsSent(download("missing.txt", directory + "\u0000unavailable"));
    }

    @Test
    void shouldReportUnavailableStorage_whenTheDirectoryDisappears() throws Exception {
        Path missingDirectory = Files.createDirectory(directory.resolve("FAKE-private-mount"));
        Files.delete(missingDirectory);
        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            assertNothingIsSent(download("missing.txt", missingDirectory.toString()));
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(missingDirectory.toFile().getCanonicalFile()));
        }
    }

    private static void assertNothingIsSent(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getHeader("Content-Length")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private static MockHttpServletResponse download(String filename, String serverDirectory) throws Exception {
        var response = new MockHttpServletResponse();
        new Download().download(true, response, serverDirectory, filename);
        return response;
    }

    /** The base class as a servlet has it. */
    private static final class Download extends GenericDownload {
    }
}
