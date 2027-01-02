/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.pageUtil;

import java.util.List;

/**
 * View model for {@code lab/CA/BC/demo_select.jsp}.
 *
 * @param pid String validated PathNet report PID
 * @param keyword String current search keyword
 * @param column String active search column
 * @param sortDemographicNoUrl String sort link for demographic number
 * @param sortLastNameUrl String sort link for last name
 * @param sortFirstNameUrl String sort link for first name
 * @param sortChartNoUrl String sort link for chart number
 * @param sortSexUrl String sort link for sex
 * @param sortYearOfBirthUrl String sort link for year of birth
 * @param sortPatientStatusUrl String sort link for patient status
 * @param previousUrl String previous-page URL, or empty when on the first page
 * @param nextUrl String next-page URL, or empty when fewer than 10 rows returned
 * @param rows List of matching patient rows
 * @since 2027-01-01
 */
public record PathNetDemoSelectViewModel(
        String pid,
        String keyword,
        String column,
        String sortDemographicNoUrl,
        String sortLastNameUrl,
        String sortFirstNameUrl,
        String sortChartNoUrl,
        String sortSexUrl,
        String sortYearOfBirthUrl,
        String sortPatientStatusUrl,
        String previousUrl,
        String nextUrl,
        List<Row> rows) {

    /** Creates an immutable view model. */
    public PathNetDemoSelectViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One demographic search result row.
     *
     * @param demographicNo String demographic ID
     * @param lastName String display last name
     * @param firstName String display first name
     * @param chartNo String chart number
     * @param sex String sex code
     * @param birthDate String formatted birth date
     * @param patientStatus String roster/patient status
     * @param odd boolean row striping flag
     */
    public record Row(
            String demographicNo,
            String lastName,
            String firstName,
            String chartNo,
            String sex,
            String birthDate,
            String patientStatus,
            boolean odd) {
    }
}
