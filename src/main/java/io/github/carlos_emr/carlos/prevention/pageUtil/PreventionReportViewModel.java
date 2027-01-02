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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.pageUtil;

import java.util.List;

/**
 * View model for the prevention reporting page.
 *
 * @param queryTypes           saved patient demographic queries available in the dropdown
 * @param patientSet           selected patient-set ID or {@code -1}
 * @param prevention           selected prevention report type or {@code -1}
 * @param asofDate             as-of date field value ({@code yyyy-MM-dd})
 * @param asDateDisplay        formatted cutoff date displayed in the table header
 * @param clinicView           clinic view property posted by the batch billing form
 * @param preventionDateReview whether a date-precision conflict prevented running the report
 * @param hasReport            whether report results are present
 * @param childImmunizations   whether the child immunizations report layout is active
 * @param eligibilityReview    whether any row requires eligibility review (withholding totals)
 * @param unreadablePatients   count of patients whose preventions or demographics could not be read
 * @param totalPatients        total number of rows in the report
 * @param ineligible           formatted ineligible patient count
 * @param up2date              formatted up-to-date patient count
 * @param percent              formatted percentage up to date
 * @param rows                 report rows ready for rendering
 */
public record PreventionReportViewModel(
        List<QueryOption> queryTypes,
        String patientSet,
        String prevention,
        String asofDate,
        String asDateDisplay,
        String clinicView,
        boolean preventionDateReview,
        boolean hasReport,
        boolean childImmunizations,
        boolean eligibilityReview,
        int unreadablePatients,
        int totalPatients,
        String ineligible,
        String up2date,
        String percent,
        List<ReportRow> rows) {

    /** Creates immutable copies of the query option and row lists. */
    public PreventionReportViewModel {
        queryTypes = List.copyOf(queryTypes);
        rows = List.copyOf(rows);
    }

    /**
     * One saved demographic query option.
     *
     * @param id   saved query identifier
     * @param name saved query display name
     */
    public record QueryOption(String id, String name) {
    }

    /**
     * One patient row in the prevention report table.
     *
     * @param demographicNo           patient demographic number
     * @param unreadablePatient       whether the demographic record was missing
     * @param demographicUrl          application-relative URL to the patient's master record
     * @param dob                     formatted date of birth
     * @param ageAsOf                 age calculated as of the report date
     * @param sex                     patient sex code
     * @param lastName                patient last name
     * @param firstName               patient first name
     * @param phoneHome               home phone number (non-empty when present)
     * @param phoneHomeExt            home phone extension
     * @param phoneWork               work phone number (non-empty when present)
     * @param phoneWorkExt            work phone extension
     * @param phoneCell               cell phone number (non-empty when present)
     * @param email                   patient email address
     * @param address                 formatted patient street, city, province, postal code
     * @param sdmName                 substitute decision maker name (child immunizations)
     * @param sdmPhone                substitute decision maker phone (child immunizations)
     * @param sdmEmail                substitute decision maker email (child immunizations)
     * @param sdmAddress              substitute decision maker address (child immunizations)
     * @param nextAppt                formatted next appointment date
     * @param badgeClass              Bootstrap badge CSS class for the status cell
     * @param unreadableState         whether the row's prevention status could not be read
     * @param eligibilityReviewState  whether the row's eligibility requires review
     * @param state                   raw status text when neither unreadable nor eligibility review
     * @param papResultPending        whether a PAP result is still pending
     * @param numShots                number of shots (child immunizations)
     * @param numMonths               months since last procedure
     * @param lastDate                date of last procedure
     * @param rosterPhysician         roster physician name
     */
    public record ReportRow(
            String demographicNo,
            boolean unreadablePatient,
            String demographicUrl,
            String dob,
            String ageAsOf,
            String sex,
            String lastName,
            String firstName,
            String phoneHome,
            String phoneHomeExt,
            String phoneWork,
            String phoneWorkExt,
            String phoneCell,
            String email,
            String address,
            String sdmName,
            String sdmPhone,
            String sdmEmail,
            String sdmAddress,
            String nextAppt,
            String badgeClass,
            boolean unreadableState,
            boolean eligibilityReviewState,
            String state,
            boolean papResultPending,
            String numShots,
            String numMonths,
            String lastDate,
            String rosterPhysician) {
    }
}
