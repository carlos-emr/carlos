/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.utility;

/** Legacy contact, specialist and role links use numeric identifiers. Provider IDs remain strings. */
public final class ContactIds {
    private ContactIds() { }

    /** Return null for a missing, malformed or out-of-range directory link. */
    public static Integer numeric(String value) {
        if (value == null || value.isEmpty() || !value.chars().allMatch(Character::isDigit)) return null;
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException overflow) {
            return null;
        }
    }
}
