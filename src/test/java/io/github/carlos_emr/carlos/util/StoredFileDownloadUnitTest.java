/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.util;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/** What a browser gets for a stored file, and that nothing outside its directory is sent. */
@Tag("unit")
@Tag("security")
class StoredFileDownloadUnitTest {

    private static final byte[] CONTENT = {0x00, (byte) 0xff, 'F', 'A', 'K', 'E'};

    @TempDir
    private Path root;

    private final Runnable opened = mock(Runnable.class);
    private final MockHttpServletResponse response = new MockHttpServletResponse();

    @Test
    void shouldSendTheBytesAsAFile_whenTheFileIsInTheDirectory() throws Exception {
        Files.write(root.resolve("list.txt"), CONTENT);

        assertThat(StoredFileDownload.send(root.toFile(), "list.txt", opened, response)).isTrue();

        assertThat(response.getContentAsByteArray()).isEqualTo(CONTENT);
        assertThat(response.getContentLengthLong()).isEqualTo(CONTENT.length);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).startsWith("attachment;").contains("list.txt");
    }

    @Test
    void shouldReportTheOpenedFile_beforeAnythingIsSent() throws Exception {
        Files.write(root.resolve("list.txt"), CONTENT);
        doAnswer(call -> {
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            return null;
        }).when(opened).run();

        StoredFileDownload.send(root.toFile(), "list.txt", opened, response);

        verify(opened).run();
    }

    @ParameterizedTest
    @ValueSource(strings = {"gone.txt", "folder", "link.txt", "../outside.txt", "folder/inside.txt"})
    void shouldSendNothing_withoutSuchAFileInTheDirectory(String name) throws Exception {
        Path directory = Files.createDirectory(root.resolve("files"));
        Files.write(root.resolve("outside.txt"), CONTENT);
        Files.write(Files.createDirectory(directory.resolve("folder")).resolve("inside.txt"), CONTENT);
        Files.createSymbolicLink(directory.resolve("link.txt"), root.resolve("outside.txt"));

        assertThat(StoredFileDownload.send(directory.toFile(), name, opened, response)).isFalse();

        assertThat(response.getContentAsByteArray()).isEmpty();
        assertThat(response.getHeaderNames()).isEmpty();
        verifyNoInteractions(opened);
    }

    @Test
    void shouldSendAnOpenFile_withTheGivenSize() throws Exception {
        StoredFileDownload.send(new ByteArrayInputStream("FAKE".getBytes(StandardCharsets.UTF_8)), 4, "claim.001", response);

        assertThat(response.getContentAsString()).isEqualTo("FAKE");
        assertThat(response.getContentLengthLong()).isEqualTo(4);
        assertThat(response.getHeader("Content-Disposition")).contains("claim.001");
    }
}
