/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIOException;
import static org.junit.jupiter.api.Named.named;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

@Tag("unit")
@DisplayName("Content of an uploaded file")
class TemporaryUploadUnitTest {

    /** Every value of a byte, so that nothing reads the content as a text. */
    private static final byte[] CONTENT = new byte[256];

    static {
        for (int i = 0; i < CONTENT.length; i++) {
            CONTENT[i] = (byte) i;
        }
    }

    @TempDir
    private Path directory;

    /** Reads the content in one of the ways that an upload offers. */
    private interface Way {
        byte[] read(TemporaryUpload upload, Path directory) throws IOException;
    }

    private static Stream<Object> ways() {
        return Stream.of(
                named("stream", (Way) (upload, directory) -> {
                    try (InputStream stream = upload.getInputStream()) {
                        return stream.readAllBytes();
                    }
                }),
                named("bytes", (Way) (upload, directory) -> upload.getBytes()),
                named("copy", (Way) TemporaryUploadUnitTest::copy));
    }

    private static byte[] copy(TemporaryUpload upload, Path directory) throws IOException {
        Path target = directory.resolve("copy");
        upload.transferTo(target.toFile());
        return Files.readAllBytes(target);
    }

    private static TemporaryUpload upload(File content) {
        return new TemporaryUpload(content, "scan", "FAKE.pdf", "application/pdf");
    }

    @ParameterizedTest
    @MethodSource("ways")
    @DisplayName("should be the same in every way, and stay where it is")
    void shouldGiveSameBytes_inEveryWay(Way way) throws IOException {
        Path stored = Files.write(directory.resolve("stored"), CONTENT);

        assertThat(way.read(upload(stored.toFile()), directory)).isEqualTo(CONTENT);
        assertThat(stored).hasBinaryContent(CONTENT);
    }

    @ParameterizedTest
    @MethodSource("ways")
    @DisplayName("should be refused when the file is not in a temporary directory of the server")
    void shouldRefuse_whenFileIsOutside(Way way) {
        File outside = new File("/etc/hostname");
        Assumptions.assumeTrue(outside.isFile(), "This file exists on Linux only");

        assertThatIOException().isThrownBy(() -> way.read(upload(outside), directory))
                .withMessage("Invalid upload file");
        assertThat(directory).isEmptyDirectory();
    }

    @Test
    @DisplayName("should replace a file that is already there")
    void shouldReplaceTarget_whenItExists() throws IOException {
        Path stored = Files.write(directory.resolve("stored"), CONTENT);
        Files.write(directory.resolve("copy"), new byte[1000]);

        assertThat(copy(upload(stored.toFile()), directory)).isEqualTo(CONTENT);
    }

    @Test
    @DisplayName("should close the file after reading it, also when the copy fails")
    void shouldCloseStream_whenItHasBeenRead() throws IOException {
        TemporaryUpload upload = upload(directory.resolve("stored").toFile());
        InputStream read = spy(new ByteArrayInputStream(CONTENT));
        InputStream copied = spy(new ByteArrayInputStream(CONTENT));
        InputStream notCopied = spy(new ByteArrayInputStream(CONTENT));

        try (MockedStatic<PathValidationUtils> paths = mockStatic(PathValidationUtils.class)) {
            paths.when(() -> PathValidationUtils.openValidatedUploadInputStream(upload.content()))
                    .thenReturn(read, copied, notCopied);
            assertThat(upload.getBytes()).isEqualTo(CONTENT);
            assertThat(copy(upload, directory)).isEqualTo(CONTENT);
            File nowhere = directory.resolve("missing/copy").toFile();
            assertThatIOException().isThrownBy(() -> upload.transferTo(nowhere));
        }

        verify(read).close();
        verify(copied).close();
        verify(notCopied).close();
    }
}
