/**
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable view model for the LOINC measurement mapping overview table.
 *
 * @param labTypes sorted non-flowsheet laboratory feed columns
 * @param tableColumnCount total column count including the four leading columns
 * @param rows distinct LOINC code mapping rows
 * @param unmappedColumns unmapped observation codes grouped by laboratory feed column
 * @since 2027-01-01
 */
public record CarlosMeasurementMapOverviewViewModel(
        List<String> labTypes,
        int tableColumnCount,
        List<LoincRow> rows,
        List<UnmappedColumn> unmappedColumns) {

    public CarlosMeasurementMapOverviewViewModel {
        labTypes = List.copyOf(labTypes);
        rows = List.copyOf(rows);
        unmappedColumns = List.copyOf(unmappedColumns);
    }

    /**
     * One LOINC mapping row across all configured laboratory feeds.
     *
     * @param oddRow whether alternating row shading applies
     * @param flowsheetDisplay mapped flowsheet measurement display text, or empty when unmapped
     * @param addMapUrl application-relative path to map a flowsheet type to this LOINC code
     * @param loincCode LOINC code value
     * @param description description from the first mapped row for this LOINC code
     * @param labDisplays display text aligned with {@code labTypes}
     */
    public record LoincRow(
            boolean oddRow,
            String flowsheetDisplay,
            String addMapUrl,
            String loincCode,
            String description,
            List<String> labDisplays) {

        public LoincRow {
            labDisplays = List.copyOf(labDisplays);
        }
    }

    /**
     * Unmapped codes for one laboratory feed column.
     *
     * @param labType laboratory feed name
     * @param entries unmapped codes belonging to {@code labType}
     */
    public record UnmappedColumn(String labType, List<UnmappedEntry> entries) {

        public UnmappedColumn {
            entries = List.copyOf(entries);
        }
    }

    /**
     * One unmapped observation code entry.
     *
     * @param identifier observation identifier code
     * @param name observation display name
     */
    public record UnmappedEntry(String identifier, String name) {
    }
}
