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
 * View model for {@code encounter/decisionSupport/guidelineDetail.jsp}.
 *
 * @param patientName      patient full name when a patient is evaluated; null otherwise
 * @param consequenceTexts recommendation or warning messages from triggered consequences
 * @param title            guideline title
 * @param author           guideline author
 * @param startDateText    formatted guideline start date text
 * @param conditionRows    evaluated or loaded condition rows
 * @param guidelineListUrl context-relative URL back to the guideline list
 * @since 2027-01-01
 */
public record CarlosGuidelineDetailViewModel(
        String patientName,
        List<String> consequenceTexts,
        String title,
        String author,
        String startDateText,
        List<ConditionRow> conditionRows,
        String guidelineListUrl) {

    /**
     * One rendered condition row in the guideline detail table.
     *
     * @param conditionType  condition module name
     * @param operatorText   list operator name
     * @param expectedValues expected values text from the guideline definition
     * @param valuesShown    whether the condition type displays patient values
     * @param actualValues   patient values text; null indicates a lookup error, blank indicates none recorded
     * @param passed         whether the condition evaluated as passed
     * @param rowCssClass    alternating table row CSS class ({@code even} or {@code odd})
     */
    public record ConditionRow(
            String conditionType,
            String operatorText,
            String expectedValues,
            boolean valuesShown,
            String actualValues,
            boolean passed,
            String rowCssClass) {
    }
}
