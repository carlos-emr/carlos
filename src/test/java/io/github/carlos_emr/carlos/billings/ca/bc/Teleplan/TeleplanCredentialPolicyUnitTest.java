/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The source is public, so a Teleplan user name or password in it, a comment included, is published. A failure names
 * the file and the line only, never the text of the line.
 */
@DisplayName("Teleplan user names and passwords come from the clinic, never from the source")
@Tag("unit")
class TeleplanCredentialPolicyUnitTest {

    private static final Path BC_BILLING = Path.of("src/main/java/io/github/carlos_emr/carlos/billings/ca/bc");

    /** A call that takes a user name or a password, with text of the source as its first argument. */
    private static final Pattern FIXED_CREDENTIAL =
            Pattern.compile("\\b(login|changePassword|getTeleplanAPI(ForSend)?)\\s*\\(\\s*\"");

    @Test
    void shouldHoldNoFixedCredential_inCodeOrComments() throws IOException {
        List<String> found = new ArrayList<>();
        try (var files = Files.walk(BC_BILLING)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                List<String> lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    if (FIXED_CREDENTIAL.matcher(lines.get(i)).find()) {
                        found.add(file.getFileName() + ":" + (i + 1));
                    }
                }
            }
        }
        assertThat(found).isEmpty();
    }
}
