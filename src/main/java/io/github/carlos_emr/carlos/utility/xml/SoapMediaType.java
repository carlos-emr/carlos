/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import io.github.carlos_emr.carlos.utility.AsciiStrings;

/** Compatibility with HTTP Content-Type headers accepted by the legacy SOAP 1.1 services. */
public final class SoapMediaType {
    private SoapMediaType() {}

    /**
     * Metro matches text/xml case-sensitively. Its MIME readers also reject empty
     * parameter slots allowed by RFC 9110 section 5.6.6. Preserve the original
     * parameters, including quotes and semicolons in actions and MIME boundaries.
     */
    public static String normalize(String value) {
        if (value == null) return null;
        int separator = value.indexOf(';');
        if (separator < 0) separator = value.length();
        String type = value.substring(0, separator);
        if (AsciiStrings.equalsIgnoreCase(type.trim(), "text/xml")) type = "text/xml";
        var result = new StringBuilder(type);
        while (separator < value.length()) {
            int end = parameterEnd(value, separator + 1);
            if (!value.substring(separator + 1, end).isBlank()) result.append(value, separator, end);
            separator = end;
        }
        return result.toString();
    }

    private static int parameterEnd(String value, int start) {
        boolean quoted = false;
        for (int i = start; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"') quoted = !quoted;
            else if (quoted && c == '\\') i++;
            else if (!quoted && c == ';') return i;
        }
        return value.length();
    }
}
