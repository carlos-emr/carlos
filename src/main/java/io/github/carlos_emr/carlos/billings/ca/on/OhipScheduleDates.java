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
 */
package io.github.carlos_emr.carlos.billings.ca.on;

import java.time.format.DateTimeFormatter;

/**
 * OHIP Schedule of Benefits date normalizers that include file-format
 * sentinels not shared by the generic Ontario billing date utility.
 *
 * @since 2026-05-01
 */
public final class OhipScheduleDates {
    private static final DateTimeFormatter SERVICE_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private OhipScheduleDates() {
    }

    /** Both arguments have already been normalized to ISO dates. */
    public static void validatePeriod(String effective, String termination) {
        if (termination.compareTo(effective) < 0) {
            throw new IllegalArgumentException("The termination date precedes the effective date");
        }
    }

    public static String terminationDate(String raw) {
        // Ministry schedule extracts use 99999999 as the open-ended sentinel
        // for "no termination date yet", not as a literal calendar date.
        if ("99999999".equals(raw)) {
            return "9999-12-31";
        }
        return OhipDateTokens.parse(raw, OhipDateTokens.ZeroDayPolicy.NORMALIZE_ZERO_DAY_TO_FIRST).format(SERVICE_DATE);
    }
}
