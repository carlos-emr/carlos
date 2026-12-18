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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Immutable validated page selection entry ({@code <pageNo>,<rotationDegrees>}) for PDF splitting.
 *
 * @param pageNumber    1-based source page number ({@code >= 1})
 * @param rotationDelta visual rotation delta in degrees (multiple of 90)
 * @since 2026-12-18
 */
public record StoredDocumentPageSelection(int pageNumber, int rotationDelta) {

    private static final Pattern PAGE_SPEC = Pattern.compile("^[1-9][0-9]{0,9},-?[0-9]{1,10}$");

    /**
     * Parses and validates repeatable {@code page} request parameter values.
     *
     * @param rawValues raw {@code page} parameter values
     * @return immutable non-empty list of selections
     * @throws IllegalArgumentException if absent, empty, or malformed
     */
    public static List<StoredDocumentPageSelection> parseAll(String[] rawValues) {
        if (rawValues == null || rawValues.length == 0) {
            throw new IllegalArgumentException("At least one page selection is required.");
        }
        List<StoredDocumentPageSelection> result = new ArrayList<>(rawValues.length);
        for (String raw : rawValues) {
            if (raw == null || !PAGE_SPEC.matcher(raw).matches()) {
                throw new IllegalArgumentException("Invalid page selection format.");
            }
            int comma = raw.indexOf(',');
            int pageNo;
            int rotation;
            try {
                pageNo = Integer.parseInt(raw.substring(0, comma));
                rotation = Integer.parseInt(raw.substring(comma + 1));
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Page selection values out of range.");
            }
            if (pageNo < 1 || rotation % 90 != 0) {
                throw new IllegalArgumentException("Page number must be >= 1 and rotation a multiple of 90.");
            }
            result.add(new StoredDocumentPageSelection(pageNo, rotation));
        }
        return List.copyOf(result);
    }
}
