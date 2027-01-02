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
package io.github.carlos_emr.carlos.encounter.immunization.pageUtil;

import java.util.List;

/**
 * View model for the patient immunization schedule page ({@code Schedule.jsp}).
 *
 * @param demoNo           String canonical patient demographic number
 * @param patientLastName  String patient surname
 * @param patientFirstName String patient given name
 * @param patientSex       String patient sex
 * @param patientAge       String patient age
 * @param scheduleVersion  Integer current schedule row ID used for optimistic locking
 * @param showDeleted      boolean whether deleted sets are shown
 * @param configUrl        String context-relative URL for configuring sets for this patient
 * @param showAllUrl       String context-relative URL for showing all sets including deleted ones
 * @param editBaseUrl      String context-relative URL for opening the dose editor popup
 * @param deleteAction     String context-relative POST action for deleting a set
 * @param restoreAction    String context-relative POST action for restoring a set
 * @param sets             List of immunization sets in the current schedule
 * @since 2026-12-31
 */
public record CarlosImmunizationScheduleViewModel(
        String demoNo,
        String patientLastName,
        String patientFirstName,
        String patientSex,
        String patientAge,
        Integer scheduleVersion,
        boolean showDeleted,
        String configUrl,
        String showAllUrl,
        String editBaseUrl,
        String deleteAction,
        String restoreAction,
        List<ScheduleSet> sets) {

    public CarlosImmunizationScheduleViewModel {
        sets = List.copyOf(sets);
    }

    /**
     * One immunization set section inside the patient's schedule.
     *
     * @param index       int zero-based index including deleted sets
     * @param name        String set display name
     * @param deleted     boolean whether this set is marked deleted
     * @param visible     boolean whether the header row is rendered for the current view mode
     * @param showHeaders boolean whether column headers are rendered
     * @param columns     List of column heading labels (may include {@code <br>} break markers)
     * @param rows        List of vaccine rows in this set
     */
    public record ScheduleSet(
            int index,
            String name,
            boolean deleted,
            boolean visible,
            boolean showHeaders,
            List<String> columns,
            List<ScheduleRow> rows) {

        public ScheduleSet {
            columns = List.copyOf(columns);
            rows = List.copyOf(rows);
        }
    }

    /**
     * One vaccine row inside an immunization set table.
     *
     * @param name             String row label when non-editable
     * @param nameFieldId      String HTML id/name prefix when the row name is editable
     * @param editableName     boolean true when the XML row name is blank
     * @param cells            List of dose slots across the row
     * @param commentsFieldId  String HTML id/name prefix for the comments cell
     * @param editableComments boolean true when the comments node can be safely edited as text
     * @param commentsText     String comment text content
     */
    public record ScheduleRow(
            String name,
            String nameFieldId,
            boolean editableName,
            List<ScheduleCell> cells,
            String commentsFieldId,
            boolean editableComments,
            String commentsText) {

        public ScheduleRow {
            cells = List.copyOf(cells);
        }
    }

    /**
     * One cell slot inside a schedule row.
     *
     * @param present     boolean true when a dose cell exists at this column position
     * @param cellClass   String CSS class for the cell when present
     * @param fieldId     String HTML id/name prefix for the cell's hidden inputs and label
     * @param colName     String popup title description for the dose editor
     * @param givenDate   String recorded administration date
     * @param refusedDate String recorded refusal date
     * @param lot         String vaccine lot number
     * @param provider    String provider number (read from {@code providers} or {@code provider})
     * @param comments    String dose-specific comments
     */
    public record ScheduleCell(
            boolean present,
            String cellClass,
            String fieldId,
            String colName,
            String givenDate,
            String refusedDate,
            String lot,
            String provider,
            String comments) {
    }
}
