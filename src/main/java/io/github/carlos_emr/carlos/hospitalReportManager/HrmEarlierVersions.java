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
package io.github.carlos_emr.carlos.hospitalReportManager;

/**
 * The earlier versions of a hospital report, as the address that opens the report names them.
 *
 * @since 2026-12-29
 */
public final class HrmEarlierVersions {

    private static final String DUPLICATE_IDS_PARAM = "&duplicateLabIds=";

    private HrmEarlierVersions() {
    }

    /**
     * Formats validated earlier-version identifiers as a query fragment for HRM display links.
     *
     * <p>Validation scans characters in linear time without regular-expression backtracking.</p>
     *
     * @param earlierVersions Object candidate comma-separated ASCII digit sequence
     * @return String {@code "&duplicateLabIds=<ids>"} when valid, otherwise {@code ""}
     */
    public static String earlierVersionsParameter(Object earlierVersions) {
        if (!(earlierVersions instanceof String raw) || raw.isEmpty()) {
            return "";
        }
        if (!isValidDigitCsv(raw)) {
            return "";
        }
        return DUPLICATE_IDS_PARAM + raw;
    }

    private static boolean isValidDigitCsv(String value) {
        int segmentLength = 0;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch >= '0' && ch <= '9') {
                segmentLength++;
            } else if (ch == ',') {
                if (segmentLength == 0) {
                    return false;
                }
                segmentLength = 0;
            } else {
                return false;
            }
        }
        return segmentLength > 0;
    }
}
