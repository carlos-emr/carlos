/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Shared pure-Java filename validator for Ontario MOH EDT report viewing, downloading, archiving,
 * and archive extraction.
 *
 * <p>Deliberately uses pure Java string checks without {@code FilenameUtils.getName} so path
 * separators, parent-traversal segments, null bytes, and leading-dot hidden filenames are rejected
 * outright rather than silently stripped.</p>
 *
 * @since 2026-12-19
 */
@Component
public class OnMohFilenameValidator {

    /**
     * Validates that {@code candidate} is a safe single MOH filename component.
     *
     * <p>Rejects {@code null}, blank values, null bytes ({@code '\0'}), forward or back slashes,
     * parent-directory traversal ({@code ".."}), and leading-dot hidden names.</p>
     *
     * @param candidate String filename to validate
     * @return boolean {@code true} when {@code candidate} passes all pure-Java safety checks
     */
    public boolean isValidFilename(String candidate) {
        if (candidate == null || candidate.isBlank()) {
            return false;
        }
        if (candidate.indexOf('\0') >= 0) {
            return false;
        }
        if (candidate.indexOf('/') >= 0 || candidate.indexOf('\\') >= 0) {
            return false;
        }
        if (candidate.contains("..")) {
            return false;
        }
        return !candidate.startsWith(".");
    }

    /**
     * Validates that {@code candidate} is a safe single MOH filename with a case-insensitive
     * {@code .zip} extension.
     *
     * @param candidate String zip filename to validate
     * @return boolean {@code true} when valid and ending in {@code .zip}
     */
    public boolean isValidZipFilename(String candidate) {
        return isValidFilename(candidate)
                && candidate.length() > 4
                && candidate.toLowerCase(Locale.ROOT).endsWith(".zip");
    }

    /**
     * Validates that {@code candidate} is a safe Ontario MOH L-report filename (never a shell
     * script such as {@code .sh}, and matching an XML or L-report naming pattern).
     *
     * @param candidate String report filename to validate
     * @return boolean {@code true} when safe and permitted for {@code OnMohLReportController}
     */
    public boolean isValidLReportFilename(String candidate) {
        if (!isValidFilename(candidate)) {
            return false;
        }
        String lower = candidate.trim().toLowerCase(Locale.ROOT);
        if (lower.endsWith(".sh")) {
            return false;
        }
        return lower.endsWith(".xml") || (candidate.length() >= 4 && candidate.charAt(0) == 'L');
    }
}
