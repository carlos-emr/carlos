/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * Derived from WEB-INF/jsp/demographic/displayHealthCareTeam.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Immutable display model for {@code WEB-INF/jsp/demographic/displayHealthCareTeam.jsp}.
 *
 * @param patientLastName  String patient last name for the detached header
 * @param patientFirstName String patient first name for the detached header
 * @param patientAge       String formatted patient age for the detached header
 * @param members          List of {@link Member} rows on the patient's professional health care team
 * @since 2027-01-01
 */
public record HealthCareTeamDisplayViewModel(
        String patientLastName,
        String patientFirstName,
        String patientAge,
        List<Member> members) {

    /** Copies the member list defensively. */
    public HealthCareTeamDisplayViewModel {
        members = members == null ? List.of() : List.copyOf(members);
    }

    /**
     * One professional member row in the Health Care Team display module.
     *
     * @param id            String link record identifier
     * @param role          String display role label
     * @param contactName   String display contact name
     * @param internalPhone boolean {@code true} when {@code workPhone} equals {@code "internal"}
     * @param address       String street address
     * @param city          String city name
     * @param province      String province code or name
     * @param workPhone     String formatted work phone value
     * @param fax           String fax number
     * @param cpso          String college, MSP, or billing number, or empty when unavailable
     */
    public record Member(
            String id,
            String role,
            String contactName,
            boolean internalPhone,
            String address,
            String city,
            String province,
            String workPhone,
            String fax,
            String cpso) {
    }
}
