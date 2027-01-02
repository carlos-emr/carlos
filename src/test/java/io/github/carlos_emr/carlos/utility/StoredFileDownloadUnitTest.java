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

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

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

    @Test
    void shouldReportAMissingFile_whenTheDirectoryCannotBeCanonicalized() throws Exception {
        File uncanonicalizable = new File(directory + "\u0000unavailable");
        Path missing = directory.resolve("FAKE-missing.txt");

        try (var warnings = mockStatic(DownloadStorageWarnings.class)) {
            assertThatThrownBy(() -> StoredFileDownload.open(uncanonicalizable, missing))
                    .isInstanceOf(FileNotFoundException.class).hasMessageNotContaining("FAKE").hasNoCause();
            warnings.verify(() -> DownloadStorageWarnings.reportIfUnavailable(uncanonicalizable));
        }
    }

    @Test
    void shouldStreamAttachment_withoutClosingResponseStream() throws Exception {
        byte[] content = new byte[] {1, 2, 3, 4};
        Path stored = Files.write(directory.resolve("report.bin"), content);
        TrackingResponse response = new TrackingResponse();

        try (var file = StoredFileDownload.open(directory.toFile(), stored)) {
            StoredFileDownload.send(response, file);
        }

        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"report.bin\"");
        assertThat(response.getContentLengthLong()).isEqualTo(content.length);
        assertThat(response.bytes.toByteArray()).containsExactly(content);
        assertThat(response.outputClosed).isFalse();
    }

    @Test
    void shouldPropagateResponseWriteFailures_withoutClosingTheContainerStream() throws Exception {
        Path stored = Files.write(directory.resolve("report.bin"), new byte[] {1, 2, 3});
        var output = mock(ServletOutputStream.class);
        var failure = new FileNotFoundException("FAKE response write failure");
        doThrow(failure).when(output).write(any(byte[].class), anyInt(), anyInt());
        var response = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                return output;
            }
        };

        try (var file = StoredFileDownload.open(directory.toFile(), stored)) {
            assertThatThrownBy(() -> StoredFileDownload.send(response, file))
                    .isSameAs(failure);
        }

        assertThat(response.getStatus()).isEqualTo(200);
        verify(output, never()).close();
    }

    private static final class TrackingResponse extends MockHttpServletResponse {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private boolean outputClosed;
        private final ServletOutputStream output = new ServletOutputStream() {
            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setWriteListener(WriteListener writeListener) {
            }

            @Override
            public void write(int value) {
                bytes.write(value);
            }

            @Override
            public void close() throws IOException {
                outputClosed = true;
                super.close();
            }
        };

        @Override
        public ServletOutputStream getOutputStream() {
            return output;
        }
    }
}
