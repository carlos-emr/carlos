/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code report/GenerateLetters.jsp}.
 *
 * @param canManageTemplates boolean whether the caller may open the letter template manager
 * @param calendarLang       String allowlisted JSCalendar script filename
 * @param hasFollowUp        boolean whether follow-up measurement fields are carried
 * @param followUpType       String optional follow-up measurement type
 * @param followUpValue      String optional follow-up measurement value
 * @param patients           List&lt;PatientRow&gt; preselected patients shown in the checklist table
 * @since 2027-01-01
 */
public record GenerateLettersViewModel(
        boolean canManageTemplates,
        String calendarLang,
        boolean hasFollowUp,
        String followUpType,
        String followUpValue,
        List<PatientRow> patients) {

    public GenerateLettersViewModel {
        calendarLang = calendarLang == null ? "calendar-en.js" : calendarLang;
        followUpType = followUpType == null ? "" : followUpType;
        followUpValue = followUpValue == null ? "" : followUpValue;
        patients = patients == null ? List.of() : List.copyOf(patients);
    }

    /**
     * One selectable patient row on the letter generation form.
     *
     * @param rowNumber     int 1-based original parameter position
     * @param demographicNo String patient demographic number
     * @param lastName      String patient last name
     * @param firstName     String patient first name
     * @param sex           String patient sex
     * @param age           String patient age
     */
    public record PatientRow(
            int rowNumber,
            String demographicNo,
            String lastName,
            String firstName,
            String sex,
            String age) {
    }
}
