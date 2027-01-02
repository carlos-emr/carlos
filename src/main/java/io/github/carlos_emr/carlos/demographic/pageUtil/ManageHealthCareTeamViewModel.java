/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026: derived from
 * WEB-INF/jsp/demographic/manageHealthCareTeam.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code WEB-INF/jsp/demographic/manageHealthCareTeam.jsp}.
 *
 * @param demographicNo           String canonical patient identifier, or empty when absent
 * @param patientLastName         String patient last name for the detached header
 * @param patientFirstName        String patient first name for the detached header
 * @param patientAge              String formatted patient age for the detached header
 * @param members                 List of {@link Member} rows currently on the health care team
 * @param providers               List of {@link ProviderOption} active internal providers
 * @param specialties             List of {@link SpecialtyOption} contact specialties
 * @param providerType            int type constant for internal providers
 * @param professionalContactType int type constant for external professional contacts
 * @since 2027-01-01
 */
public record ManageHealthCareTeamViewModel(
        String demographicNo,
        String patientLastName,
        String patientFirstName,
        String patientAge,
        List<Member> members,
        List<ProviderOption> providers,
        List<SpecialtyOption> specialties,
        int providerType,
        int professionalContactType) {

    /** Creates immutable copies of all list fields. */
    public ManageHealthCareTeamViewModel {
        members = members == null ? List.of() : List.copyOf(members);
        providers = providers == null ? List.of() : List.copyOf(providers);
        specialties = specialties == null ? List.of() : List.copyOf(specialties);
    }

    /**
     * One row in the current health care team table.
     *
     * @param id            int link record identifier
     * @param type          int contact type code
     * @param contactId     String target contact or provider identifier
     * @param role          String display role label
     * @param contactName   String display contact name
     * @param workPhone     String formatted work phone value
     * @param fax           String fax number
     * @param internalPhone boolean {@code true} when {@code workPhone} equals {@code "internal"}
     * @param editable      boolean {@code true} when the member type supports editing
     */
    public record Member(
            int id,
            int type,
            String contactId,
            String role,
            String contactName,
            String workPhone,
            String fax,
            boolean internalPhone,
            boolean editable) {
    }

    /**
     * Option in the internal provider selector.
     *
     * @param providerNo    String provider number
     * @param formattedName String provider display name
     * @param specialty     String provider specialty
     */
    public record ProviderOption(String providerNo, String formattedName, String specialty) {
    }

    /**
     * Option in the external specialty role selector.
     *
     * @param id        int specialty identifier
     * @param specialty String specialty label
     * @param selected  boolean {@code true} when this option is selected by default
     */
    public record SpecialtyOption(int id, String specialty, boolean selected) {
    }
}
