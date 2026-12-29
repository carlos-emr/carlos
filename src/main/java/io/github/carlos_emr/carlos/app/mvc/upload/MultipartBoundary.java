/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The line between the parts of a multipart body, as the content type of the request names it.
 *
 * <p>Whoever looks into such a body depends on this value. A content type in which two readers could
 * find two different ones has none.</p>
 *
 * @since 2026-12-29
 */
public final class MultipartBoundary {

    /** The longest one that RFC 2046, section 5.1.1, allows. */
    static final int MAX_LENGTH = 70;

    private static final String NAME = "boundary";

    /** The characters of RFC 2046; the last one is not a space. */
    private static final Pattern VALID =
            Pattern.compile("[0-9A-Za-z'()+_,./:=? -]{0,69}[0-9A-Za-z'()+_,./:=?-]");

    private MultipartBoundary() {
    }

    /** The boundary; empty if there is none, more than one or no valid one. */
    public static Optional<String> of(String contentType) {
        if (contentType == null) {
            return Optional.empty();
        }
        String boundary = null;
        for (String part : contentType.split(";")) {
            String parameter = part.strip();
            if (startsWith(parameter, NAME)) {
                // Also for "boundary*=" and "boundary =", which some readers take and others do not.
                if (boundary != null || !startsWith(parameter, NAME + "=")) {
                    return Optional.empty();
                }
                boundary = unquoted(parameter.substring(NAME.length() + 1).strip());
            }
        }
        return Optional.ofNullable(boundary).filter(text -> VALID.matcher(text).matches());
    }

    private static boolean startsWith(String text, String beginning) {
        return text.regionMatches(true, 0, beginning, 0, beginning.length());
    }

    private static String unquoted(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        // Without quotes a comma ends the value for some readers, and belongs to it for others.
        return value.contains(",") ? "" : value;
    }
}
