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
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Prepared view model for {@code oscarReport/oscarReportCatchment.jsp}.
 *
 * @param rows       patient rows for the current page
 * @param prevOffset offset parameter for the previous-page link
 * @param hasPrev    whether a previous page is available
 * @param nextOffset offset parameter for the next-page link
 * @param hasNext    whether another page may exist
 * @param limit2     current page size
 * @since 2027-01-01
 */
public record CatchmentReportViewModel(
        List<Row> rows,
        int prevOffset,
        boolean hasPrev,
        int nextOffset,
        boolean hasNext,
        int limit2) {

    public CatchmentReportViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One rostered patient row displayed in the catchment report.
     *
     * @param lastName      patient last name
     * @param firstName     patient first name
     * @param sex           patient sex
     * @param dob           formatted date of birth ({@code DD-MM-YYYY})
     * @param city          patient city
     * @param province      patient province
     * @param postal        patient postal code
     * @param patientStatus patient status
     */
    public record Row(
            String lastName,
            String firstName,
            String sex,
            String dob,
            String city,
            String province,
            String postal,
            String patientStatus) {
    }
}
