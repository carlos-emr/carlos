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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/demographicappthistory.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Display state for {@code WEB-INF/jsp/demographic/demographicappthistory.jsp}.
 *
 * @param demographicNo String canonical patient demographic identifier
 * @param patientLastName String patient surname
 * @param patientFirstName String patient given name
 * @param showDeleted boolean whether archived/deleted appointments are included
 * @param multisitesEnabled boolean whether the location column is shown
 * @param hasPrevPage boolean whether a previous page link should render
 * @param hasNextPage boolean whether a next page link should render
 * @param prevPageUrl String relative link for the previous page
 * @param nextPageUrl String relative link for the next page
 * @param toggleDeletedUrl String context-prefixed link to show deleted appointments
 * @param toggleNotDeletedUrl String context-prefixed link to hide deleted appointments
 * @param appointmentsUnavailable boolean whether the appointment manager returned {@code null}
 * @param rows List of rendered appointment rows
 * @since 2027-01-01
 */
public record DemographicApptHistoryViewModel(
        String demographicNo,
        String patientLastName,
        String patientFirstName,
        boolean showDeleted,
        boolean multisitesEnabled,
        boolean hasPrevPage,
        boolean hasNextPage,
        String prevPageUrl,
        String nextPageUrl,
        String toggleDeletedUrl,
        String toggleNotDeletedUrl,
        boolean appointmentsUnavailable,
        List<Row> rows) {

    /** Copies the row list so the view model remains immutable. */
    public DemographicApptHistoryViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One appointment history row.
     *
     * @param appointmentNo String appointment identifier
     * @param providerNo String provider identifier, empty when unresolved
     * @param editUrl String context-prefixed URL to open the appointment editor popup
     * @param appointmentDate String formatted appointment date
     * @param startTime String HH:mm start time
     * @param endTime String HH:mm end time
     * @param statusDescription String localized/configured appointment status description
     * @param appointmentType String appointment type
     * @param reasonText String combined reason code label and reason text
     * @param providerName String {@code Last,First} name or {@code null} when missing
     * @param providerMissing boolean whether no provider record was found
     * @param remarks String appointment remarks
     * @param comments String derived status comment ({@code No Show} / {@code Cancelled})
     * @param deleted boolean whether the row came from {@code AppointmentArchive}
     * @param siteColor String multisite background hex colour
     * @param siteLabel String multisite short label or location name
     */
    public record Row(
            String appointmentNo,
            String providerNo,
            String editUrl,
            String appointmentDate,
            String startTime,
            String endTime,
            String statusDescription,
            String appointmentType,
            String reasonText,
            String providerName,
            boolean providerMissing,
            String remarks,
            String comments,
            boolean deleted,
            String siteColor,
            String siteLabel) {
    }
}
