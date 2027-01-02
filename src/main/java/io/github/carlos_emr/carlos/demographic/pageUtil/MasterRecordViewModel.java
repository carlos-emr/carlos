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
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Authorized display values only. Keep the form's original values and version separate.
 *
 * @param lastName String patient surname
 * @param firstName String patient given name
 * @param sexLabel String localized sex description
 * @param age String localized age at the time of the request
 * @param birthDate String formatted date of birth
 * @param hin String health insurance number
 * @param version String health insurance version code
 * @param nextAppointment String next appointment date, empty for none and null on lookup failure
 * @param appointmentUnavailable boolean indicating a failed appointment lookup
 * @param head boolean indicating the actual primary chart, independent of link visibility
 * @param documentBrowser boolean indicating whether to offer the optional browser link
 * @param programConsent boolean indicating whether the provider can see the program-specific fields
 * @param cdsExportVisible boolean indicating whether this operator and clinic can submit an export
 * @param charts List of visible charts in navigation order
 * @since 2026-12-12
 */
public record MasterRecordViewModel(String lastName, String firstName, String sexLabel, String age,
                                    String birthDate, String hin, String version, String nextAppointment,
                                    boolean appointmentUnavailable, boolean head, boolean documentBrowser,
                                    boolean programConsent, boolean cdsExportVisible, List<Chart> charts) {
    /** Snapshots the authorized links so subsequent list changes cannot alter the page. */
    public MasterRecordViewModel {
        charts = List.copyOf(charts);
    }

    /**
     * A linked source is plain text when the user is already viewing it.
     *
     * @param number int demographic number of a visible chart
     * @param link boolean indicating whether to offer a navigation link
     * @since 2026-12-12
     */
    public record Chart(int number, boolean link) {
    }
}
