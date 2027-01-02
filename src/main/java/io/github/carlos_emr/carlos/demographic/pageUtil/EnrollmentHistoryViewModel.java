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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Immutable page model for {@code demographic/EnrollmentHistory.jsp}.
 *
 * @param formattedName         String patient formatted name
 * @param formattedDob          String patient formatted date of birth
 * @param hasEnrollmentStatus   boolean true when current roster status is non-empty
 * @param currentRosterStatus   String current roster status code
 * @param currentEnrolledToName String current enrolled-to provider name
 * @param currentRosterDate     String formatted current roster date
 * @param currentTermDate       String formatted current termination date
 * @param currentTermReason     String human-readable current termination reason
 * @param historyRows           List&lt;Row&gt; deduplicated enrollment archive rows
 * @since 2027-01-01
 */
public record EnrollmentHistoryViewModel(
        String formattedName,
        String formattedDob,
        boolean hasEnrollmentStatus,
        String currentRosterStatus,
        String currentEnrolledToName,
        String currentRosterDate,
        String currentTermDate,
        String currentTermReason,
        List<Row> historyRows) {

    /** Copies list fields defensively. */
    public EnrollmentHistoryViewModel {
        historyRows = List.copyOf(historyRows);
    }

    /**
     * One enrollment history archive row.
     *
     * @param dateOfRecord      String formatted archive update date
     * @param rosterStatusCode  String roster status code (RO, TE, FS, or custom)
     * @param enrolledTo        String formatted provider name or "N/A"
     * @param dateRostered      String formatted roster date
     * @param dateTerminated    String formatted termination date
     * @param terminationReason String human-readable termination reason
     */
    public record Row(
            String dateOfRecord,
            String rosterStatusCode,
            String enrolledTo,
            String dateRostered,
            String dateTerminated,
            String terminationReason) {
    }
}
