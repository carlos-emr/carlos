/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.text.MessageFormat;
import java.util.Locale;

import io.github.carlos_emr.carlos.utility.LocaleUtils;

/**
 * Shared pure-Java filename validator and formatting rules for Ontario MOH return files.
 *
 * @since 2026-12-18
 */
public final class OnMohFilenameValidator {

    private OnMohFilenameValidator() {
    }

    /**
     * Validates a candidate Ontario MOH filename without relying on path-stripping utilities.
     *
     * <p>Rejects null/blank strings, null bytes, forward/back slashes, parent directory
     * traversal sequences ({@code ..}), hidden dot-prefixed files, and case-insensitive
     * {@code .sh} scripts.</p>
     *
     * @param candidate String filename candidate
     * @return boolean {@code true} when safe to pass to {@code PathValidationUtils}
     */
    public static boolean isValidFilename(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        if (candidate.indexOf('\0') >= 0
                || candidate.indexOf('/') >= 0
                || candidate.indexOf('\\') >= 0
                || candidate.contains("..")) {
            return false;
        }
        if (candidate.startsWith(".")) {
            return false;
        }
        return !candidate.toLowerCase(Locale.ROOT).endsWith(".sh");
    }

    /**
     * Validates that a candidate filename is a valid MOH filename ending in {@code .zip}
     * (case-insensitive).
     *
     * @param candidate String zip filename candidate
     * @return boolean {@code true} if valid and ends with {@code .zip}
     */
    public static boolean isValidZipFilename(String candidate) {
        return isValidFilename(candidate) && candidate.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /**
     * Selects the XSLT stylesheet base name for an Ontario MOH "L"-report filename.
     *
     * @param filename String report filename
     * @return String {@code "OU"} when characters at index 2..4 equal {@code "OU"}, otherwise {@code "ES"}
     */
    public static String selectXslStylesheet(String filename) {
        if (filename != null && filename.length() >= 4 && "OU".equals(filename.substring(2, 4))) {
            return "OU";
        }
        return "ES";
    }

    /**
     * Formats a localized {@code oscarResources} pattern with {@link MessageFormat}, escaping
     * single unescaped apostrophes while preserving already-doubled apostrophes so French
     * resource strings substitute placeholders accurately.
     *
     * @param locale Locale resolved request bundle locale
     * @param key String resource bundle key
     * @param args Object... optional format arguments
     * @return String formatted plain-text localized message
     */
    public static String formatLocalizedMessage(Locale locale, String key, Object... args) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        String pattern = LocaleUtils.getMessage(effectiveLocale, key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        return new MessageFormat(escapeSingleApostrophes(pattern), effectiveLocale).format(args);
    }

    static String escapeSingleApostrophes(String pattern) {
        StringBuilder escaped = new StringBuilder(pattern.length() + 4);
        for (int i = 0; i < pattern.length(); i++) {
            char ch = pattern.charAt(i);
            if (ch == '\'') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '\'') {
                    escaped.append("''");
                    i++;
                } else {
                    escaped.append("''");
                }
            } else {
                escaped.append(ch);
            }
        }
        return escaped.toString();
    }
}
