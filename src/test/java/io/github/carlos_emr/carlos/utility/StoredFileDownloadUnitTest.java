/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

import io.github.carlos_emr.carlos.util.DownloadStorageWarnings;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

@Tag("unit")
class StoredFileDownloadUnitTest {

    private static final byte[] CONTENT = {0, 1, (byte) 255, '\n', '<'};

    @TempDir
    private Path directory;

    @Test
    void shouldSendTheBytesAsADownload_whenTheFileIsThere() throws Exception {
        Path stored = Files.write(directory.resolve("FAKE.html"), CONTENT);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (var file = StoredFileDownload.open(directory.toFile(), stored)) {
            StoredFileDownload.send(response, file);
        }

        assertThat(response.getContentAsByteArray()).containsExactly(CONTENT);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"FAKE.html\"");
        assertThat(response.getContentLengthLong()).isEqualTo(CONTENT.length);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "directory"})
    void shouldReportAMissingFile_whenThereIsNothingToRead(String state) throws Exception {
        Path stored = directory.resolve("FAKE-secret-name");
        if (state.equals("directory")) {
            Files.createDirectory(stored);
        }

        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            assertThatThrownBy(() -> StoredFileDownload.open(directory.toFile(), stored))
                    .isInstanceOf(FileNotFoundException.class).hasMessageNotContaining("FAKE").hasNoCause();
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(directory.toFile()));
        }
    }

    @Test
    void shouldFollowALink_unlessTheCallerRefusesLinks() throws Exception {
        Path link = Files.createSymbolicLink(directory.resolve("link"), Files.write(directory.resolve("target"), CONTENT));

        try (var file = StoredFileDownload.open(directory.toFile(), link)) {
            assertThat(file.content().readAllBytes()).containsExactly(CONTENT);
        }
        assertThatThrownBy(() -> StoredFileDownload.open(directory.toFile(), link, LinkOption.NOFOLLOW_LINKS))
                .isInstanceOf(FileNotFoundException.class);
    }

    @Test
    void shouldCloseTheContent_withTheFile() throws Exception {
        var file = StoredFileDownload.open(directory.toFile(), Files.write(directory.resolve("FAKE.txt"), CONTENT));

        file.close();

        assertThatThrownBy(() -> file.content().read()).isInstanceOf(java.nio.channels.ClosedChannelException.class);
    }
}
