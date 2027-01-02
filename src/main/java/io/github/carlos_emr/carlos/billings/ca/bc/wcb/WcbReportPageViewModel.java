/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/formwcb.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.util.List;
import java.util.Map;

/**
 * Immutable view model for the BC WorkSafeBC physician report page ({@code formwcb.jsp}).
 *
 * @param readonly          boolean whether the report is opened read-only (saved report)
 * @param hideToBill        boolean whether the "Save and Bill" action should be hidden
 * @param formNeededChecked boolean whether the "Form Needed" checkbox is checked
 * @param demographicNo     String patient demographic number
 * @param providerNo        String billing provider number
 * @param wcbFormId         String WCB report ID ({@code "0"} for a new report)
 * @param pracName          String practitioner display name
 * @param fields            Map<String, String> immutable map of all WCB form field values
 * @param claims            List<ClaimOption> prior non-blank WCB claims for quick fill
 * @param employers         List<EmployerOption> prior employers for quick fill
 * @param injuryLocations   List<InjuryLocationOption> side-of-injury dropdown choices
 * @since 2027-01-01
 */
public record WcbReportPageViewModel(
        boolean readonly,
        boolean hideToBill,
        boolean formNeededChecked,
        String demographicNo,
        String providerNo,
        String wcbFormId,
        String pracName,
        Map<String, String> fields,
        List<ClaimOption> claims,
        List<EmployerOption> employers,
        List<InjuryLocationOption> injuryLocations) {

    /**
     * Prior WCB claim entry for the quick-fill claim picker layer.
     *
     * @param claimNumber String WCB claim number
     * @param empName     String employer name
     * @param opAddress   String employer operating address
     * @param opCity      String employer operating city
     * @param empArea     String employer telephone area code
     * @param empPhone    String employer telephone number
     * @param icd9        String ICD-9 code
     * @param bp          String body part code
     * @param side        String side-of-injury code
     * @param noi         String nature-of-injury code
     * @param doi         String date of injury text
     */
    public record ClaimOption(String claimNumber, String empName, String opAddress, String opCity,
                              String empArea, String empPhone, String icd9, String bp,
                              String side, String noi, String doi) {
    }

    /**
     * Prior employer entry for the quick-fill employer picker layer.
     *
     * @param empName   String employer name
     * @param opAddress String employer operating address
     * @param opCity    String employer operating city
     * @param empArea   String employer telephone area code
     * @param empPhone  String employer telephone number
     */
    public record EmployerOption(String empName, String opAddress, String opCity, String empArea, String empPhone) {
    }

    /**
     * Side-of-injury select option.
     *
     * @param sideType String option value code
     * @param sideDesc String option label text
     * @param picked   boolean whether this side is currently selected
     */
    public record InjuryLocationOption(String sideType, String sideDesc, boolean picked) {
    }
}
