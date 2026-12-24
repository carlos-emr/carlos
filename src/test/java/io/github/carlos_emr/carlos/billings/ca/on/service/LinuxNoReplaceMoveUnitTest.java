/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link LinuxNoReplaceMove}.
 *
 * @since 2026-12-03
 */
@DisplayName("LinuxNoReplaceMove")
@Tag("unit")
@Tag("billing")
class LinuxNoReplaceMoveUnitTest {

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldMoveFileAtomically_whenTargetDoesNotExist(@TempDir Path dir) throws Exception {
        Path source = Files.writeString(dir.resolve("source.txt"), "claim-bytes");
        Path target = dir.resolve("published.txt");

        LinuxNoReplaceMove.move(source, target);

        assertThat(Files.exists(source)).isFalse();
        assertThat(Files.readString(target)).isEqualTo("claim-bytes");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldThrowFileAlreadyExistsException_whenTargetAlreadyExists(@TempDir Path dir) throws Exception {
        Path source = Files.writeString(dir.resolve("source.txt"), "new-bytes");
        Path target = Files.writeString(dir.resolve("existing.txt"), "original-bytes");

        assertThatThrownBy(() -> LinuxNoReplaceMove.move(source, target))
                .isInstanceOf(FileAlreadyExistsException.class);
        assertThat(Files.readString(target)).isEqualTo("original-bytes");
        assertThat(Files.readString(source)).isEqualTo("new-bytes");
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    void shouldThrowNoSuchFileException_whenSourceFileDoesNotExist(@TempDir Path dir) {
        Path missing = dir.resolve("missing.txt");
        Path target = dir.resolve("published.txt");

        assertThatThrownBy(() -> LinuxNoReplaceMove.move(missing, target))
                .isInstanceOf(NoSuchFileException.class);
        assertThat(Files.exists(target)).isFalse();
    }

    @Test
    void shouldThrowAtomicMoveNotSupportedException_whenOperatingSystemIsNotLinux(@TempDir Path dir) throws Exception {
        Path source = Files.writeString(dir.resolve("source.txt"), "payload");
        Path target = dir.resolve("target.txt");
        String originalOs = System.getProperty("os.name");
        try {
            System.setProperty("os.name", "NotLinux");
            assertThatThrownBy(() -> LinuxNoReplaceMove.move(source, target))
                    .isInstanceOf(AtomicMoveNotSupportedException.class);
        } finally {
            if (originalOs == null) {
                System.clearProperty("os.name");
            } else {
                System.setProperty("os.name", originalOs);
            }
        }
        assertThat(Files.readString(source)).isEqualTo("payload");
        assertThat(Files.exists(target)).isFalse();
    }
}
