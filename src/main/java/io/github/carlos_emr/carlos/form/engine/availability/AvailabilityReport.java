/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.availability;

import io.github.carlos_emr.carlos.form.engine.status.HandlerState;

import java.time.LocalDateTime;
import java.util.List;

/**
 * What is installed, what the clinic has saved and what is wrong with either, for the administrator. It has counts only and
 * never names a patient. Counts of different lines overlap: a record in a relation of its own is counted for the relation
 * and for the release that wrote it.
 *
 * @param generation installed generation, empty when nothing is installed
 * @param lines the ones that need attention first
 */
public record AvailabilityReport(String generation, LocalDateTime created, List<Line> lines) {
    /** Installed and usable, and no record needs it. */
    public static final String UNUSED = "UNUSED";
    /** Nothing opens these records, and there are none. */
    public static final String EMPTY = "EMPTY";
    /** A reader of CARLOS itself opens these records. */
    public static final String BUILT_IN = "BUILT_IN";
    /** Registered by the clinic, but nobody described how its records are read or who may see them. */
    public static final String UNDESCRIBED = "UNDESCRIBED";
    /** Kept, but a setting of the source leaves the records out of the chart, and no installed form opens them. */
    public static final String NOT_LISTED = "NOT_LISTED";
    /** A setting of the source leaves the records out of the chart, but an installed form opens them, so the chart shows them. */
    public static final String SHOWN_AGAIN = "SHOWN_AGAIN";
    /** A relation that this clinic does not have and does not need. */
    public static final String NOT_PRESENT = "NOT_PRESENT";
    /** An entry of the site inventory that contradicts what the database holds. What CARLOS knew before still counts. */
    public static final String NOT_APPLIED = "NOT_APPLIED";

    public enum Kind { FORM, RELEASE, SOURCE, MENU, DELIVERY, SYSTEM }

    public AvailabilityReport {
        lines = List.copyOf(lines);
    }

    /**
     * @param label name that the clinic knows, or the key
     * @param key form id, source key, address or state of the work
     * @param release null when the line is not about one release
     * @param policy what the site allows the release to do: {@code active}, {@code history} or {@code revoked}
     * @param required the site says that it cannot do without this form
     * @param state name of a {@link HandlerState}, one of the constants above, or the state of a delivery
     * @param records null when they were not counted
     * @param opener form that opens the records of a source, null when none does
     * @param detail technical reason in English, null when there is nothing to say
     */
    public record Line(Kind kind, String label, String key, String release, String policy, boolean required, String state, boolean needsAttention,
                       Long records, LocalDateTime lastSaved, String opener, String detail) { }
}
