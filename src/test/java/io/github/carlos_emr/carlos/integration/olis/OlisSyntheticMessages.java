/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Reads independent test messages, preserving empty fields and the final segment terminator. */
public final class OlisSyntheticMessages {

    private OlisSyntheticMessages() {
    }

    /** Converts checkout line endings to HL7 carriage returns without adding or removing any segments. */
    public static String read(String name) throws IOException {
        String path = "/olis/synthetic/" + name;
        try (InputStream input = OlisSyntheticMessages.class.getResourceAsStream(path)) {
            byte[] bytes = Objects.requireNonNull(input, path).readAllBytes();
            return new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").replace('\n', '\r');
        }
    }
}
