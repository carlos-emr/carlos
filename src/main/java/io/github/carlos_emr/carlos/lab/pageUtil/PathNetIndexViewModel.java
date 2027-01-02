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
 * View model for {@code lab/CA/BC/index.jsp} (PathNet patient linking).
 *
 * @param rows List of pending PathNet reports visible to the signed-in provider
 * @param demoSelectBaseUrl String base URL for the patient picker popup
 * @param reportBaseUrl String base URL for the PathNet report popup
 * @since 2027-01-01
 */
public record PathNetIndexViewModel(
        List<Row> rows,
        String demoSelectBaseUrl,
        String reportBaseUrl) {

    /** Creates an immutable view model. */
    public PathNetIndexViewModel {
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One pending PathNet report row.
     *
     * @param pid String PathNet PID record identifier
     * @param revision String optimistic concurrency revision token
     * @param patientName String patient name from the HL7 message
     * @param dateOfBirth String formatted birth date from the HL7 message
     * @param sex String sex from the HL7 message
     * @param orderingProvider String ordering provider text
     * @param resultCopiesTo String copies-to text
     * @param hasDemographic boolean {@code true} when linked/suggested to a demographic record
     * @param demographicNo String demographic number, or empty when unlinked
     * @param demographicName String demographic full name, or empty when unlinked
     * @param demographicDob String demographic birth date, or empty when unlinked
     * @param odd boolean row striping flag
     */
    public record Row(
            String pid,
            String revision,
            String patientName,
            String dateOfBirth,
            String sex,
            String orderingProvider,
            String resultCopiesTo,
            boolean hasDemographic,
            String demographicNo,
            String demographicName,
            String demographicDob,
            boolean odd) {
    }
}
