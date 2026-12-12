/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Keeps the libphonenumber library inside the {@code phone} package. */
@Tag("unit")
@DisplayName("libphonenumber boundary")
class PhoneLibraryBoundaryUnitTest {

    private static final String LIBRARY = "com.google.i18n." + "phonenumbers";
    private static final String PHONE_PACKAGE = "io/github/carlos_emr/carlos/phone/";

    @Test
    void shouldRejectObsoleteStringSplitters_whenCheckingLegacyHelpers() {
        assertThat(io.github.carlos_emr.Misc.class.getDeclaredMethods()).noneMatch(method ->
                ("phoneNumber".equals(method.getName()) || "areaCode".equals(method.getName()))
                        && java.util.Arrays.equals(method.getParameterTypes(), new Class<?>[]{String.class}));
    }

    @Test
    @DisplayName("only the phone package names libphonenumber")
    void shouldKeepLibphonenumber_insideThePhonePackage() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (String root : new String[] {"src/main/java", "src/test/java"}) {
            Path base = Paths.get(root);
            // A missing root would make the scan pass without reading anything.
            assertThat(Files.isDirectory(base)).as("source root %s exists", base.toAbsolutePath()).isTrue();
            try (Stream<Path> walk = Files.walk(base)) {
                for (Path file : (Iterable<Path>) walk.filter(Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".java"))::iterator) {
                    String normalized = file.toString().replace('\\', '/');
                    if (normalized.contains(PHONE_PACKAGE)) {
                        continue;
                    }
                    if (Files.readString(file, StandardCharsets.UTF_8).contains(LIBRARY)) {
                        offenders.add(normalized);
                    }
                }
            }
        }
        assertThat(offenders).as("files outside the phone package that name libphonenumber").isEmpty();
    }
}
