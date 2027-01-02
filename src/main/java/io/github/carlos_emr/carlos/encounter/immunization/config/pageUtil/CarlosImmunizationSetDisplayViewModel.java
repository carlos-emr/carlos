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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.immunization.config.pageUtil;

import java.util.List;

/**
 * View model for previewing a clinic immunization set template ({@code ImmunizationSetDisplay.jsp}).
 *
 * @param setName     String set display name
 * @param showHeaders boolean whether column headers are rendered
 * @param columns     List of column heading labels (may include {@code <br>} break markers)
 * @param rows        List of vaccine rows in the template
 * @param editBaseUrl String context-relative URL for opening the dose editor preview popup
 * @since 2026-12-31
 */
public record CarlosImmunizationSetDisplayViewModel(
        String setName,
        boolean showHeaders,
        List<String> columns,
        List<SetRow> rows,
        String editBaseUrl) {

    public CarlosImmunizationSetDisplayViewModel {
        columns = List.copyOf(columns);
        rows = List.copyOf(rows);
    }

    /**
     * One row in the immunization set display table.
     *
     * @param name            String row label when non-blank
     * @param nameFieldId     String HTML id for the blank row-name cell
     * @param editableName    boolean true when the row name is blank
     * @param cells           List of cell slots across the row
     * @param commentsFieldId String HTML id for the comments cell
     */
    public record SetRow(
            String name,
            String nameFieldId,
            boolean editableName,
            List<SetCell> cells,
            String commentsFieldId) {

        public SetRow {
            cells = List.copyOf(cells);
        }
    }

    /**
     * One cell slot inside a template row.
     *
     * @param present     boolean true when a dose cell exists at this column position
     * @param fieldId     String HTML id/name prefix for the cell's hidden inputs and label
     * @param givenDate   String recorded administration date
     * @param refusedDate String recorded refusal date
     * @param lot         String vaccine lot number
     * @param provider    String provider number (read from {@code providers} or {@code provider})
     * @param comments    String dose-specific comments
     */
    public record SetCell(
            boolean present,
            String fieldId,
            String givenDate,
            String refusedDate,
            String lot,
            String provider,
            String comments) {
    }
}
