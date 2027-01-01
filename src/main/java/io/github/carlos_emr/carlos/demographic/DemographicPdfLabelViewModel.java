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
 * Derived from WEB-INF/jsp/demographic/demographicpdflabel.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import java.util.List;

/**
 * Display state for {@code WEB-INF/jsp/demographic/demographicpdflabel.jsp} (also rendered to PDF).
 *
 * @param found boolean whether a valid patient record was loaded
 * @param demographicNo String patient demographic number
 * @param lastName String surname
 * @param firstName String given name
 * @param sex String sex code
 * @param ageText String age number or empty when DOB is incomplete
 * @param ageBanner String {@code "<age> years"} or empty when DOB is incomplete
 * @param address String street address
 * @param city String city
 * @param province String province
 * @param postal String postal code
 * @param phone String home phone
 * @param phone2 String work phone
 * @param email String email address
 * @param yearOfBirth String birth year
 * @param monthOfBirth String birth month
 * @param dateOfBirth String birth day
 * @param hin String health insurance number
 * @param ver String health insurance version
 * @param effDateFormatted String formatted effective date
 * @param hcType String health card province/type
 * @param doctorName String shortened MRP name
 * @param nurseName String shortened nurse name
 * @param midwifeName String shortened midwife name
 * @param residentName String shortened resident name
 * @param useRefDocSelectList boolean whether referral doctor renders as a dropdown list
 * @param refDoc String referral doctor name
 * @param refDocNo String referral doctor billing number
 * @param refDocOptions List of referral doctor options when {@code useRefDocSelectList} is true
 * @param rosterStatus String roster status
 * @param enrolmentDate String formatted roster date or empty when missing
 * @param patientStatus String patient status
 * @param chartNo String chart number
 * @param waitingListFound boolean whether waiting list module is enabled
 * @param waitingListName String patient waiting list name
 * @param waitingListNote String patient waiting list note
 * @param dateJoinedFormatted String formatted date joined
 * @param endDateFormatted String formatted end date
 * @param alert String patient alert text
 * @param notes String patient notes text
 * @since 2027-01-01
 */
public record DemographicPdfLabelViewModel(
        boolean found,
        String demographicNo,
        String lastName,
        String firstName,
        String sex,
        String ageText,
        String ageBanner,
        String address,
        String city,
        String province,
        String postal,
        String phone,
        String phone2,
        String email,
        String yearOfBirth,
        String monthOfBirth,
        String dateOfBirth,
        String hin,
        String ver,
        String effDateFormatted,
        String hcType,
        String doctorName,
        String nurseName,
        String midwifeName,
        String residentName,
        boolean useRefDocSelectList,
        String refDoc,
        String refDocNo,
        List<RefDocOption> refDocOptions,
        String rosterStatus,
        String enrolmentDate,
        String patientStatus,
        String chartNo,
        boolean waitingListFound,
        String waitingListName,
        String waitingListNote,
        String dateJoinedFormatted,
        String endDateFormatted,
        String alert,
        String notes) {

    /** Copies the referral doctor options list so the view model remains immutable. */
    public DemographicPdfLabelViewModel {
        refDocOptions = List.copyOf(refDocOptions);
    }

    /**
     * One referral doctor dropdown option.
     *
     * @param value String {@code last_name,first_name}
     * @param label String shortened display label
     * @param referralNo String specialist referral number
     * @param selected boolean whether this option matches the patient's referral doctor number
     */
    public record RefDocOption(String value, String label, String referralNo, boolean selected) {
    }
}
