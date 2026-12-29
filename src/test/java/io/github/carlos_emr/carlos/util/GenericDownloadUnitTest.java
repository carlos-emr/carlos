/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.util;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@DisplayName("GenericDownload")
@Tag("unit")
@Tag("fast")
@Tag("security")
class GenericDownloadUnitTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("should stream fixed-type attachment without closing the container response stream")
    void shouldStreamAttachment_withoutClosingResponseStream() throws Exception {
        byte[] content = new byte[] {1, 2, 3, 4};
        Files.write(tempDir.resolve("report.bin"), content);
        TrackingResponse response = new TrackingResponse();

        new Download().download(true, response, tempDir.toString(), "report.bin");

        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"report.bin\"");
        assertThat(response.getHeader("Content-Length")).isEqualTo("4");
        assertThat(response.bytes.toByteArray()).containsExactly(content);
        assertThat(response.outputClosed).isFalse();
    }

    @Test
    void shouldPropagateResponseWriteFailures_withoutClosingTheContainerStream() throws Exception {
        Files.write(tempDir.resolve("report.bin"), new byte[] {1, 2, 3});
        var output = mock(ServletOutputStream.class);
        var failure = new java.io.FileNotFoundException("synthetic response write failure");
        doThrow(failure).when(output).write(any(byte[].class), anyInt(), anyInt());
        var response = new MockHttpServletResponse() {
            @Override public ServletOutputStream getOutputStream() { return output; }
        };
        assertThatThrownBy(() -> new Download().download(true, response, tempDir.toString(), "report.bin"))
                .isSameAs(failure);
        assertThat(response.getStatus()).isEqualTo(200);
        verify(output, never()).close();
    }

    /** The base class as a servlet has it. */
    private static final class Download extends GenericDownload {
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
