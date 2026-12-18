/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.adapter;

/**
 * Chooses the text to read from an incoming HL7 v2 {@code XTN}. Takes strings, not a HAPI type, so
 * both {@code PhsStarHandler} classes can use it whatever HAPI version structure they hold.
 */
public final class XtnPhoneParser {

    private XtnPhoneParser() {
    }

    /**
     * The raw text to read: component 1 when present, as before; else the country code, area code,
     * local number and extension of components 5 to 8 written as {@code +<cc> <area> <local> x<ext>}
     * (a missing part is left out, the {@code +} only when there is a country code); components 5 to 8 count only when the area code or the local number is present; else
     * component 12; else empty. The result is read by the parser like any typed value.
     *
     * @param component1 the formatted number (XTN-1)
     * @param countryCode XTN-5
     * @param areaCode XTN-6
     * @param localNumber XTN-7
     * @param extension XTN-8
     * @param unformatted XTN-12
     * @return the text to read; empty when the field holds no number
     */
    public static String typedValue(String component1, String countryCode, String areaCode,
                                    String localNumber, String extension, String unformatted) {
        if (!blank(component1)) {
            return component1;
        }
        StringBuilder parts = new StringBuilder();
        if (!blank(countryCode)) {
            parts.append('+').append(countryCode.strip());
        }
        append(parts, areaCode);
        append(parts, localNumber);
        // A country code or an extension alone is not a number put together from components 5 to 8:
        // it would read as refused and hide a real number in component 12.
        if (!blank(areaCode) || !blank(localNumber)) {
            if (!blank(extension)) {
                parts.append(" x").append(extension.strip());
            }
            return parts.toString();
        }
        return blank(unformatted) ? "" : unformatted;
    }

    private static void append(StringBuilder out, String part) {
        if (blank(part)) {
            return;
        }
        if (out.length() > 0) {
            out.append(' ');
        }
        out.append(part.strip());
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
