/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.support;

import java.util.regex.Pattern;

/**
 * Prepares text that came from outside CARLOS for a transaction log row. A message DHDR or the
 * Context Management Service returned can repeat what was sent (a health card number, a date of
 * birth, a phone number), so runs of six or more digits are removed, with any single spaces or
 * hyphens inside them; control characters become spaces; and the text is cut to its column.
 *
 * @since 2026-12-08
 */
public final class DhdrLogRedaction {

    /** What takes the place of a removed run of digits. */
    public static final String REMOVED = "[removed]";

    // Possessive: Java's matcher then walks a long run in a loop. A greedy group repetition recurses once
    // per digit, and a run of about 2,000 digits in a provincial message overflowed a 1 MB stack.
    private static final Pattern LONG_DIGIT_RUN = Pattern.compile("\\d(?:[ -]?\\d){5,}+");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}+");

    private DhdrLogRedaction() {
    }

    /**
     * @param text      String a message returned by a provincial service, or {@code null}
     * @param maxLength int the most characters to keep
     * @return String the message without long digit runs or control characters, cut to the
     *         length; {@code null} when there is no text
     */
    public static String message(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        String cleaned = CONTROL.matcher(text).replaceAll(" ").trim();
        cleaned = LONG_DIGIT_RUN.matcher(cleaned).replaceAll(REMOVED);
        if (cleaned.isEmpty()) {
            return null;
        }
        return cut(cleaned, maxLength);
    }

    /**
     * Cuts an identifier a service returned (a header value, a Bundle id) to its column, without
     * changing it otherwise: production MariaDB would truncate it silently, and strict mode
     * would lose the whole row.
     *
     * @param text      String the identifier, or {@code null}
     * @param maxLength int the column's length
     * @return String the identifier without control characters, cut to the length; {@code null}
     *         when there is none
     */
    public static String identifier(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        String cleaned = CONTROL.matcher(text).replaceAll(" ").trim();
        if (cleaned.isEmpty()) {
            return null;
        }
        return cut(cleaned, maxLength);
    }

    private static String cut(String text, int maxLength) {
        if (maxLength <= 0) {
            return "";
        }
        if (text.length() <= maxLength) {
            return text;
        }
        int end = maxLength;
        // Never cut between the two halves of a character outside the basic plane.
        if (Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }
}
