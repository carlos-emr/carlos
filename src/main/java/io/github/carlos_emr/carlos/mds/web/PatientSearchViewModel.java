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
package io.github.carlos_emr.carlos.mds.web;

import java.util.List;

/**
 * Immutable view model backing {@code oscarMDS/PatientSearch.jsp}.
 *
 * @param from String optional return address for legacy addName callers
 * @param labNo String laboratory report identifier
 * @param labType String laboratory source type
 * @param keyword String trimmed search keyword
 * @param searchMode String search mode ({@code search_name}, {@code search_phone}, {@code search_dob}, {@code search_address}, {@code search_hin})
 * @param orderby String requested order column
 * @param nextLimit1 int offset for Load More pagination
 * @param hasSearch boolean whether a search mode and keyword were supplied
 * @param truncated boolean whether the 500-row cap was reached
 * @param searchUnavailable boolean whether validation or database errors stopped the search
 * @param searchErrorMessage String message bundle key for {@code searchUnavailable}
 * @param patientRows List&lt;PatientRow&gt; matching demographic rows
 * @param prefill Prefill HL7 demographic fields for Add as New Patient
 * @since 2026-12-31
 */
public record PatientSearchViewModel(
        String from,
        String labNo,
        String labType,
        String keyword,
        String searchMode,
        String orderby,
        int nextLimit1,
        boolean hasSearch,
        boolean truncated,
        boolean searchUnavailable,
        String searchErrorMessage,
        List<PatientRow> patientRows,
        Prefill prefill) {

    /**
     * Normalizes nullable values and defensively copies result rows.
     */
    public PatientSearchViewModel {
        from = from == null ? "" : from;
        labNo = labNo == null ? "" : labNo;
        labType = labType == null ? "" : labType;
        keyword = keyword == null ? "" : keyword;
        searchMode = searchMode == null ? "" : searchMode;
        orderby = (orderby == null || orderby.isEmpty()) ? "last_name" : orderby;
        searchErrorMessage = searchErrorMessage == null ? "" : searchErrorMessage;
        patientRows = patientRows == null ? List.of() : List.copyOf(patientRows);
        prefill = prefill == null ? Prefill.EMPTY : prefill;
    }

    /**
     * One candidate patient row in the results table.
     *
     * @param demoNo String demographic identifier
     * @param lastName String formatted last name
     * @param firstName String formatted first name
     * @param age String calculated age
     * @param rosterStatus String patient roster status
     * @param patientStatus String patient status
     * @param sex String patient sex
     * @param dob String date of birth ({@code YYYY-MM-DD})
     * @param providerName String resolved MRP label
     */
    public record PatientRow(
            String demoNo,
            String lastName,
            String firstName,
            String age,
            String rosterStatus,
            String patientStatus,
            String sex,
            String dob,
            String providerName) {
    }

    /**
     * Pre-filled patient fields sent via POST to {@code /demographic/DemographicAdd}.
     *
     * @param lastName String surname
     * @param firstName String given name
     * @param yearOfBirth String four-digit year
     * @param monthOfBirth String two-digit month
     * @param dateOfBirth String two-digit day
     * @param sex String sex code
     * @param address String street address
     * @param city String city
     * @param province String province
     * @param postal String postal code
     * @param phone String home phone
     * @param hin String health insurance number
     * @param ver String health insurance version code
     * @param hcType String health card type (kept empty so DemographicAdd applies clinic default)
     */
    public record Prefill(
            String lastName,
            String firstName,
            String yearOfBirth,
            String monthOfBirth,
            String dateOfBirth,
            String sex,
            String address,
            String city,
            String province,
            String postal,
            String phone,
            String hin,
            String ver,
            String hcType) {

        /** Empty prefill used when no HL7 lab data is available. */
        public static final Prefill EMPTY = new Prefill("", "", "", "", "", "", "", "", "", "", "", "", "", "");
    }
}
