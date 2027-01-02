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
package io.github.carlos_emr.carlos.decisionSupport.web;

import java.util.List;

/**
 * View model for {@code encounter/decisionSupport/guidelineList.jsp}.
 *
 * @param demographicNo  canonical demographic number when evaluated for a patient; null otherwise
 * @param showEvaluation whether patient evaluation columns and links should be rendered
 * @param rows           guideline table rows
 * @since 2027-01-01
 */
public record CarlosGuidelineListViewModel(
        String demographicNo,
        boolean showEvaluation,
        List<GuidelineRow> rows) {

    /**
     * One rendered row in the guideline list table.
     *
     * @param versionText            guideline version text
     * @param title                  guideline title
     * @param author                 guideline author
     * @param startDateText          formatted import/start date text
     * @param active                 whether the guideline status is active ({@code A})
     * @param failedStatus           whether the guideline status is invalid/failed ({@code F})
     * @param decommissionedDateText formatted decommissioned date text
     * @param passed                 whether the patient evaluation passed
     * @param detailUrl              context-relative URL to the guideline detail page
     * @param rowCssClass            alternating table row CSS class ({@code even} or {@code odd})
     */
    public record GuidelineRow(
            String versionText,
            String title,
            String author,
            String startDateText,
            boolean active,
            boolean failedStatus,
            String decommissionedDateText,
            boolean passed,
            String detailUrl,
            String rowCssClass) {
    }
}
