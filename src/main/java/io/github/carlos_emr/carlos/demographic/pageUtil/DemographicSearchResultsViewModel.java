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
 * Derived from WEB-INF/jsp/demographic/demographicsearchresults.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Display state for {@code WEB-INF/jsp/demographic/demographicsearchresults.jsp}.
 *
 * @param keyword String current search keyword
 * @param searchMode String selected search mode
 * @param ptStatus String patient status filter ({@code active}, {@code inactive}, or empty for all)
 * @param orderBy String current sort column
 * @param fromMessenger boolean whether opened from Messenger
 * @param outOfDomain String out-of-domain parameter to carry across sort/page forms
 * @param openEncounterInTab boolean user preference to open encounters in tabs
 * @param limit int page size
 * @param offset int current row offset
 * @param prevOffset int offset for the previous page
 * @param nextOffset int offset for the next page
 * @param hasPrevPage boolean whether a previous page link should render
 * @param hasNextPage boolean whether a next page link should render
 * @param canReadEChart boolean whether the user holds {@code _eChart} read privilege
 * @param canReadRx boolean whether the user holds {@code _rx} read privilege
 * @param canReadTickler boolean whether the user holds {@code _tickler} read privilege
 * @param canReadConsult boolean whether the user holds {@code _con} read privilege
 * @param hasNoResults boolean whether the DAO returned {@code null}
 * @param rows List of rendered patient result rows
 * @since 2027-01-01
 */
public record DemographicSearchResultsViewModel(
        String keyword,
        String searchMode,
        String ptStatus,
        String orderBy,
        boolean fromMessenger,
        String outOfDomain,
        boolean openEncounterInTab,
        int limit,
        int offset,
        int prevOffset,
        int nextOffset,
        boolean hasPrevPage,
        boolean hasNextPage,
        boolean canReadEChart,
        boolean canReadRx,
        boolean canReadTickler,
        boolean canReadConsult,
        boolean hasNoResults,
        List<Row> rows) {

    /** Creates an immutable snapshot of result rows. */
    public DemographicSearchResultsViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One visible patient row in the search results table.
     *
     * @param demographicNo String patient demographic identifier
     * @param messengerPatientName String formatted {@code Last, First} name for Messenger selection
     * @param fullName String display name including optional middle names
     * @param chartNo String chart number or blank space placeholder
     * @param sex String patient sex code
     * @param formattedDob String formatted date of birth
     * @param doctorShortName String shortened MRP name with optional inactive suffix
     * @param rosterStatus String roster status or blank space placeholder
     * @param patientStatus String patient status or blank space placeholder
     * @param phone String primary phone number or blank space placeholder
     * @param editUrl String relative URL to open the Master Record
     * @param encounterUrl String context-prefixed URL to open the encounter chart
     * @param rxUrl String context-prefixed URL to open prescriptions
     * @param ticklerUrl String context-prefixed URL to open ticklers
     * @param consultUrl String context-prefixed URL to open consultations
     * @param odd boolean whether this row uses the {@code odd} stripe class
     */
    public record Row(
            String demographicNo,
            String messengerPatientName,
            String fullName,
            String chartNo,
            String sex,
            String formattedDob,
            String doctorShortName,
            String rosterStatus,
            String patientStatus,
            String phone,
            String editUrl,
            String encounterUrl,
            String rxUrl,
            String ticklerUrl,
            String consultUrl,
            boolean odd) {
    }
}
