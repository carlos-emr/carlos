/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/decision/antenatal/antenatalplanner.jsp
 * and antenatalplannerprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import java.util.List;

/**
 * Prepared display values for {@code antenatalplanner.jsp} and {@code antenatalplannerprint.jsp}.
 *
 * @param demographicNo     patient demographic number
 * @param formId            antenatal record form identifier ({@code 0} when unsaved)
 * @param patientName       patient name from the antenatal record, or {@code null}
 * @param finalEdb          validated ISO-8601 expected date of birth, or {@code null}
 * @param hasEdb            whether a valid expected date of birth exists
 * @param checkedFieldsJson hardened JSON array of saved checkbox IDs produced by {@link AntenatalPlannerCheckedFields}
 * @param riskRows          parsed antenatal risk rows (empty on the print view)
 * @param risksError        error text if the risk XML could not be read or parsed, or {@code null}
 * @param checklistWeeks    parsed recommendation and gestational week sections
 * @param checklistError    error text if the checklist XML could not be read or parsed, or {@code null}
 * @since 2027-01-01
 */
public record AntenatalPlannerViewModel(
        String demographicNo,
        String formId,
        String patientName,
        String finalEdb,
        boolean hasEdb,
        String checkedFieldsJson,
        List<PlannerRiskRow> riskRows,
        String risksError,
        List<ChecklistWeek> checklistWeeks,
        String checklistError) {

    public AntenatalPlannerViewModel {
        riskRows = List.copyOf(riskRows);
        checklistWeeks = List.copyOf(checklistWeeks);
    }

    /**
     * A recommendations block (with {@code null} heading) or gestational week section.
     *
     * @param heading week heading text with computed visit date, or {@code null} for general recommendations
     * @param items   visible checklist items in this section
     */
    public record ChecklistWeek(String heading, List<ChecklistItem> items) {
        public ChecklistWeek {
            items = List.copyOf(items);
        }
    }

    /**
     * A visible antenatal checklist item row.
     *
     * @param hasCheckboxes   whether Done and N/A checkboxes should be drawn
     * @param doneFieldName   name and id for the Done checkbox, or {@code null}
     * @param naFieldName     name and id for the N/A checkbox, or {@code null}
     * @param riskHighlighted whether the item is emphasized as triggered by an active risk factor
     * @param segments        styled text segments making up the item label
     */
    public record ChecklistItem(
            boolean hasCheckboxes,
            String doneFieldName,
            String naFieldName,
            boolean riskHighlighted,
            List<PlannerInlineSegment> segments) {
        public ChecklistItem {
            segments = List.copyOf(segments);
        }
    }
}
