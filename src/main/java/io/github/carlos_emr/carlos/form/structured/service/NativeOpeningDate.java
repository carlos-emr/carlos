/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.structured.service;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ConcurrentModificationException;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Retain the server-supplied day for date-dependent defaults in an editor ticket.
 * Callers rebuild all other defaults from the chart and verify the complete fingerprint.
 *
 * @since 2026-12-20
 */
public final class NativeOpeningDate {
    private static final Pattern DIGEST = Pattern.compile("[0-9a-f]{64}");
    private static final int DAY_LENGTH = 10;

    private NativeOpeningDate() {}

    /**
     * @param day date used by the server when generating the defaults
     * @param digest fingerprint of the complete snapshot, including the defaults
     * @return value for the server-side editor ticket
     * @throws IllegalArgumentException for an unsupported day or invalid digest
     */
    public static String bind(LocalDate day, String digest) {
        if (day.getYear() < 1 || day.getYear() > 9999 || !isDigest(digest)) {
            throw new IllegalArgumentException("Invalid new form snapshot");
        }
        return day + ":" + digest;
    }

    /**
     * @param fingerprint value read from the server-side editor ticket
     * @return the opening day, or empty for an earlier ticket or a snapshot without a date default
     * @throws ConcurrentModificationException if the ticket has an invalid date or digest
     */
    public static Optional<LocalDate> from(String fingerprint) {
        if (isDigest(fingerprint)) return Optional.empty();
        if (fingerprint == null || fingerprint.length() != DAY_LENGTH + 1 + 64
                || fingerprint.charAt(DAY_LENGTH) != ':' || !isDigest(fingerprint.substring(DAY_LENGTH + 1))) {
            throw stale();
        }
        try {
            var day = LocalDate.parse(fingerprint.substring(0, DAY_LENGTH));
            if (day.getYear() < 1) throw stale();
            return Optional.of(day);
        } catch (DateTimeException _) {
            // Keep parser diagnostics and the ticket out of the exception.
            throw stale();
        }
    }

    private static ConcurrentModificationException stale() {
        return new ConcurrentModificationException("Reopen the form from the chart");
    }

    /**
     * Earlier tickets must match the full recomputed digest using the current defaults.
     *
     * @param ticket fingerprint retained at opening
     * @param current fingerprint regenerated from the current chart under the patient lock
     * @return true only for a matching snapshot
     */
    public static boolean matches(String ticket, String current) {
        if (isDigest(ticket) && from(current).isPresent()) {
            return ticket.equals(current.substring(DAY_LENGTH + 1));
        }
        return current.equals(ticket);
    }

    private static boolean isDigest(String value) {
        return value != null && DIGEST.matcher(value).matches();
    }
}
