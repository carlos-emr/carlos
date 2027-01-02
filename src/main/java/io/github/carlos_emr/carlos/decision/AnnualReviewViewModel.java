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
 * Modifications by CARLOS Contributors, 2026: derived from WEB-INF/jsp/decision/annualreview/annualreviewplanner.jsp
 * and annualreviewplannerprint.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.decision;

import java.util.List;

/**
 * Prepared display values for {@code annualreviewplanner.jsp} and {@code annualreviewplannerprint.jsp}.
 *
 * @param demographicNo     patient demographic number
 * @param formId            annual review form identifier ({@code 0} when unsaved)
 * @param patientName       formatted patient name, or {@code null} when demographic is absent
 * @param patientSex        patient sex code, or {@code null}
 * @param patientAge        calculated age string
 * @param checkedFieldNames lowercased names of checkboxes checked in the last saved plan
 * @param riskRows          parsed risk panel rows (empty on the print view)
 * @param risksError        error text if the risk XML could not be read or parsed, or {@code null}
 * @param checklistSections parsed checklist sections filtered for this patient
 * @param checklistError    error text if the checklist XML could not be read or parsed, or {@code null}
 * @since 2027-01-01
 */
public record AnnualReviewViewModel(
        String demographicNo,
        String formId,
        String patientName,
        String patientSex,
        String patientAge,
        List<String> checkedFieldNames,
        List<PlannerRiskRow> riskRows,
        String risksError,
        List<ChecklistSection> checklistSections,
        String checklistError) {

    public AnnualReviewViewModel {
        checkedFieldNames = List.copyOf(checkedFieldNames);
        riskRows = List.copyOf(riskRows);
        checklistSections = List.copyOf(checklistSections);
    }

    /**
     * A section of the annual-review checklist.
     *
     * @param heading numbered section heading text
     * @param items   visible checklist items in this section
     */
    public record ChecklistSection(String heading, List<ChecklistItem> items) {
        public ChecklistSection {
            items = List.copyOf(items);
        }
    }

    /**
     * A visible checklist item row.
     *
     * @param doneFieldName name and id for the Done checkbox, or {@code null}
     * @param naFieldName   name and id for the N/A checkbox, or {@code null}
     * @param segments      styled text segments making up the item label
     */
    public record ChecklistItem(
            String doneFieldName,
            String naFieldName,
            List<PlannerInlineSegment> segments) {
        public ChecklistItem {
            segments = List.copyOf(segments);
        }
    }
}
