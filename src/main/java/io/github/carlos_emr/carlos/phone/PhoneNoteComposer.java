/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import java.util.List;

/** Exact, labelled chart notes shared by conversion and intake. */
public final class PhoneNoteComposer {
    private PhoneNoteComposer() {}

    public static String moved(String label, String text) {
        return label + ": " + text;
    }

    public static String asReceived(String label, String text) {
        return label + " as received: " + text;
    }

    /** Preserve existing whitespace and suppress only a complete matching line. */
    public static String append(String notes, List<String> lines) {
        String result = notes;
        for (var line : lines) {
            if (line == null || line.isBlank()) continue;
            if (result == null || result.isEmpty()) result = line;
            else if (!("\n" + result.replace("\r\n", "\n") + "\n").contains("\n" + line.replace("\r\n", "\n") + "\n"))
                result += (result.endsWith("\n") ? "" : "\n") + line;
        }
        return result;
    }
}
