/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The quarantine where files patients send wait for the scanner (issue #282). */
@Tag("unit")
@Tag("patient-portal")
class PortalMyCarlosSendQuarantineUnitTest {
    private static final byte[] FAKE_FILE = "FAKE patient document".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path dir;

    private PortalMyCarlosSendQuarantine quarantine() throws IOException {
        Path documents = Files.createDirectories(dir.resolve("documents"));
        return new PortalMyCarlosSendQuarantine(dir.resolve("quarantine").toFile(), documents.toFile());
    }

    @Test
    @DisplayName("should keep a file under a generated token and give the same bytes back")
    void shouldStoreAndReturnTheBytes_underAGeneratedToken() throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();

        String token = quarantine.store(new ByteArrayInputStream(FAKE_FILE), FAKE_FILE.length);

        assertThat(UUID.fromString(token).toString()).isEqualTo(token);
        assertThat(quarantine.holds(token)).isTrue();
        try (InputStream in = quarantine.open(token)) {
            assertThat(in.readAllBytes()).isEqualTo(FAKE_FILE);
        }
        try (var listing = Files.list(dir.resolve("quarantine"))) {
            assertThat(listing.map(p -> p.getFileName().toString())).containsExactly(token);
        }
    }

    @Test
    @DisplayName("should keep nothing of a file longer than it was declared")
    void shouldKeepNothing_whenTheFileIsLongerThanDeclared() throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();

        assertThatThrownBy(() -> quarantine.store(new ByteArrayInputStream(FAKE_FILE), FAKE_FILE.length - 1))
                .isInstanceOf(PortalMyCarlosSendQuarantine.LargerThanDeclaredException.class);
        try (var listing = Files.list(dir.resolve("quarantine"))) {
            assertThat(listing).isEmpty();
        }
    }

    @Test
    @DisplayName("should delete a file and then hold it no more")
    void shouldDelete_aStoredFile() throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();
        String token = quarantine.store(new ByteArrayInputStream(FAKE_FILE), FAKE_FILE.length);

        assertThat(quarantine.delete(token)).isTrue();
        assertThat(quarantine.holds(token)).isFalse();
        assertThat(quarantine.delete(token)).isFalse();
        assertThatThrownBy(() -> quarantine.open(token)).isInstanceOf(NoSuchFileException.class);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"../outside", "x", "", "0B5F6F0A-1C3D-4E8A-9A41-0D1E2F3A4B5C",
        "5b0f6f0a-1c3d-4e8a-9a41-0d1e2f3a4b5c/../x", "5b0f6f0a-1c3d-4e8a-9a41-0d1e2f3a4b5c.pdf"})
    @DisplayName("should take only tokens it makes, never a path")
    void shouldRefuse_forANameThatIsNotAToken(String name) throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();

        assertThatThrownBy(() -> quarantine.open(name)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> quarantine.holds(name)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> quarantine.delete(name)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should refuse a link planted under a token's name that leads out of the quarantine")
    void shouldRefuseALink_leadingOutOfTheQuarantine() throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();
        Path secret = Files.writeString(dir.resolve("elsewhere.txt"), "FAKE not for the scanner");
        // A name of the token's form that the quarantine never issued (made here, not written as a literal).
        String token = UUID.randomUUID().toString();
        Files.createSymbolicLink(dir.resolve("quarantine").resolve(token), secret);

        assertThatThrownBy(() -> quarantine.holds(token)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> quarantine.open(token)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> quarantine.file(token)).isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should not follow a link planted under a token's name to another file in the quarantine")
    void shouldNotFollowALink_toAnotherQuarantineFile() throws IOException {
        PortalMyCarlosSendQuarantine quarantine = quarantine();
        Path other = Files.writeString(dir.resolve("quarantine").resolve("other"), "FAKE another file");
        // A name of the token's form that the quarantine never issued (made here, not written as a literal).
        String token = UUID.randomUUID().toString();
        Files.createSymbolicLink(dir.resolve("quarantine").resolve(token), other);

        assertThat(quarantine.holds(token)).isFalse();
        assertThatThrownBy(() -> quarantine.open(token)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> quarantine.file(token)).isInstanceOf(NoSuchFileException.class);
    }

    @Test
    @DisplayName("should refuse a quarantine inside the document store, or around it")
    void shouldRefuse_whenTheQuarantineOverlapsTheDocumentStore() throws IOException {
        Path documents = Files.createDirectories(dir.resolve("documents"));

        assertThatThrownBy(() -> new PortalMyCarlosSendQuarantine(documents.resolve("q").toFile(), documents.toFile()))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> new PortalMyCarlosSendQuarantine(documents.toFile(), documents.toFile()))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> new PortalMyCarlosSendQuarantine(dir.toFile(), documents.toFile()))
                .isInstanceOf(SecurityException.class);
    }

    @Test
    @DisplayName("should make the directory and its files owner-only")
    void shouldMakeEverythingOwnerOnly_onPosix() throws IOException {
        assumeThat(FileSystems.getDefault().supportedFileAttributeViews()).contains("posix");
        PortalMyCarlosSendQuarantine quarantine = quarantine();
        String token = quarantine.store(new ByteArrayInputStream(FAKE_FILE), FAKE_FILE.length);

        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.resolve("quarantine"))))
                .isEqualTo("rwx------");
        assertThat(PosixFilePermissions.toString(Files.getPosixFilePermissions(dir.resolve("quarantine").resolve(token))))
                .isEqualTo("rw-------");
    }

    @Test
    @DisplayName("should need its directory to be set")
    void shouldRefuse_whenTheDirectoryIsNotSet() {
        assertThatThrownBy(() -> PortalMyCarlosSendQuarantine.fromSettings(key -> null))
                .isInstanceOf(PatientPortalConfigurationException.class)
                .hasMessageContaining(PortalMyCarlosSendQuarantine.DIRECTORY_KEY);
    }
}
