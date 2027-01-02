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
package io.github.carlos_emr.carlos.report.gate;

import java.util.List;

/**
 * Immutable rendering model for {@code report/reportdaysheet.jsp}, pre-grouping rows into
 * provider/date sections and formatting comments, sort links, and acknowledgement payloads.
 *
 * @param printedAt             String formatted generation timestamp
 * @param acknowledged          boolean whether acknowledgement just completed
 * @param acknowledgedCount     int number of acknowledged rows
 * @param skipped               int number of skipped rows when {@code acknowledged} is {@code true}
 * @param offersAcknowledgement boolean whether the acknowledgement form should render
 * @param withBirthDate         boolean whether DOB/referring-doctor mode is active
 * @param provider              String query provider parameter
 * @param startDate             String query start date parameter
 * @param endDate               String query end date parameter
 * @param orderby               String query sort key parameter
 * @param nonRosteredOnly       boolean whether non-rostered filter is active
 * @param fromHour              String optional start hour parameter
 * @param untilHour             String optional end hour parameter
 * @param displayedAppointments List&lt;String&gt; {@code appointmentNo:editVersion} tokens
 * @param sortBaseUrl           String context-relative sort link base URL (parameters encoded)
 * @param dsmodeQuery           String trailing mode query parameter ({@code &dsmode=new} or {@code &dsmode=all})
 * @param sections              List&lt;DaySheetSection&gt; provider/date appointment tables
 * @since 2027-01-01
 */
public record DaySheetPageViewModel(
        String printedAt,
        boolean acknowledged,
        int acknowledgedCount,
        int skipped,
        boolean offersAcknowledgement,
        boolean withBirthDate,
        String provider,
        String startDate,
        String endDate,
        String orderby,
        boolean nonRosteredOnly,
        String fromHour,
        String untilHour,
        List<String> displayedAppointments,
        String sortBaseUrl,
        String dsmodeQuery,
        List<DaySheetSection> sections) {

    public DaySheetPageViewModel {
        displayedAppointments = displayedAppointments == null ? List.of() : List.copyOf(displayedAppointments);
        sections = sections == null ? List.of() : List.copyOf(sections);
    }

    /**
     * One provider/date table section on the day sheet.
     *
     * @param heading String section header label
     * @param rows    List&lt;DaySheetEntry&gt; appointments in this section
     */
    public record DaySheetSection(String heading, List<DaySheetEntry> rows) {
        public DaySheetSection {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    /**
     * One formatted appointment row in a day sheet section.
     *
     * @param rowNumber           int 1-based global row index ({@code r<N>})
     * @param rowClass            String {@code oscar} or {@code self}
     * @param endTimeTitle        String hover text for end time
     * @param startTimeShort      String HH:mm start time
     * @param patientNamePrefix   String leading dot when raw name was null
     * @param patientDisplayName  String formatted patient name
     * @param phone               String phone number
     * @param sex                 String patient sex
     * @param hin                 String health insurance number
     * @param version             String health card version code
     * @param chartNo             String chart number
     * @param rosterStatus        String roster status
     * @param dob                 String date of birth
     * @param selfBooked          boolean whether self-booked
     * @param doctorTag           String optional {@code [Last, I]} attending tag
     * @param referringDoctorTag  String optional {@code [rd]} referring doctor tag
     * @param reason              String trimmed appointment reason
     */
    public record DaySheetEntry(
            int rowNumber,
            String rowClass,
            String endTimeTitle,
            String startTimeShort,
            String patientNamePrefix,
            String patientDisplayName,
            String phone,
            String sex,
            String hin,
            String version,
            String chartNo,
            String rosterStatus,
            String dob,
            boolean selfBooked,
            String doctorTag,
            String referringDoctorTag,
            String reason) {
    }
}
