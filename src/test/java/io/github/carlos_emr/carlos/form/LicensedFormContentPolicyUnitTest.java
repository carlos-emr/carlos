/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Keeps form content supplied by clinics or separate form packages out of CARLOS.
 *
 * <p>The Rourke Baby Record is licensed work. Its pages, charts, notes and print backgrounds come only
 * with the packages of the {@code carlos-forms-rourke} repository. The pictures and the printed pages of the
 * other forms travel with their packages too. Clinics supply their own optional eForm assets.
 * A merge from an older branch can bring a deleted file back without a conflict, so the removed
 * files are listed by checksum.</p>
 */
@Tag("unit")
@Tag("forms")
@DisplayName("Form content that comes only with a form package")
class LicensedFormContentPolicyUnitTest {

    private static final Path DIGESTS = Path.of("src/test/resources/policy/form-package-content.sha256");
    /** Include the synthetic stamp used by package validation so it cannot be replaced with a retired form. */
    private static final List<Path> SHIPPED = List.of(
            Path.of("src/main"), Path.of("release"), Path.of("docs"), Path.of("scripts/fixtures/eform"));
    private static final Path LEGACY = Path.of("src/main/resources/oscar/form");
    private static final List<Path> FORM_FOLDERS = List.of(
            Path.of("src/main/webapp/form"),
            Path.of("src/main/webapp/WEB-INF/jsp/form"),
            LEGACY, Path.of("release"));

    @Test
    @DisplayName("should hold no retired form content under any name")
    void shouldHoldNoMovedFile_underAnyName() throws IOException {
        Map<String, String> moved = movedFiles();
        List<String> returned = new ArrayList<>();
        for (Path file : files(SHIPPED)) {
            String original = moved.get(sha256(file));
            if (original != null) returned.add(file + " is " + original);
        }

        assertThat(moved).as("digests of moved files").hasSizeGreaterThan(170);
        assertThat(returned).as("retired form files; delete them here").isEmpty();
    }

    @Test
    @DisplayName("should hold no page, picture or print template named after the Rourke record")
    void shouldHoldNoRourkeFile_inFormFolders() throws IOException {
        assertThat(files(FORM_FOLDERS))
                .isNotEmpty()
                .noneMatch(file -> file.toString().toLowerCase(Locale.ROOT).contains("rourke"));
    }

    /** A form that needs a picture or a printed page brings it in its package. {@code release/} is not installed with CARLOS. */
    @Test
    @DisplayName("should hold no picture or printed page of any form")
    void shouldHoldNoPictureOrPrintedPage_inFormFolders() throws IOException {
        assertThat(files(FORM_FOLDERS)).filteredOn(file -> !file.startsWith("release"))
                .isNotEmpty()
                .noneMatch(file -> file.toString().toLowerCase(Locale.ROOT)
                        .matches(".*\\.(pdf|jrxml|png|gif|jpe?g|bmp|svg|webp|tiff?|ico)"));
    }

    @Test
    void shouldKeepLegacyPrintLayoutsAndAnswerListsOutOfFormResources() {
        assertThat(LEGACY.resolve("prop")).doesNotExist();
        assertThat(LEGACY.resolve("dataFiles")).doesNotExist();
    }

    private static Map<String, String> movedFiles() throws IOException {
        Map<String, String> moved = new HashMap<>();
        for (String line : Files.readAllLines(DIGESTS, StandardCharsets.UTF_8)) {
            if (line.startsWith("#") || line.isBlank()) continue;
            String[] parts = line.split("  ", 2);
            assertThat(parts).as(line).hasSize(2);
            moved.put(parts[0], parts[1]);
        }
        return moved;
    }

    private static List<Path> files(List<Path> roots) throws IOException {
        List<Path> found = new ArrayList<>();
        for (Path root : roots) {
            if (LEGACY.equals(root) && Files.notExists(root)) continue;
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(Files::isRegularFile).forEach(found::add);
            }
        }
        return found;
    }

    private static String sha256(Path file) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
