/*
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.prevention.web;

import java.util.List;

/**
 * View model for the DHIR submission review screen.
 *
 * @param missingOneIdWarning whether the ONE ID warning banner is shown
 * @param bundleId            session bundle identifier posted to {@code /dhir/submit}
 * @param editPreventionUrl   application-relative URL to reopen the prevention entry form
 * @param submitter           submitting practitioner display fields
 * @param source              source application display fields
 * @param sender              sender display name
 * @param organization        public health unit display fields
 * @param patient             patient display fields
 * @param immunizations       immunization entries in the bundle
 * @param validationErrors    validation error messages preventing submission
 * @param submitDisabled      whether the Submit button is disabled
 */
public record DhirReviewViewModel(
        boolean missingOneIdWarning,
        String bundleId,
        String editPreventionUrl,
        SubmitterInfo submitter,
        SourceInfo source,
        String sender,
        OrganizationInfo organization,
        PatientInfo patient,
        List<ImmunizationRow> immunizations,
        List<String> validationErrors,
        boolean submitDisabled) {

    /** Creates immutable copies of the immunization and error lists. */
    public DhirReviewViewModel {
        immunizations = List.copyOf(immunizations);
        validationErrors = List.copyOf(validationErrors);
    }

    /** Submitter practitioner details. */
    public record SubmitterInfo(String name, String username, String phone) {
    }

    /** MessageHeader source details. */
    public record SourceInfo(String name, String software, String version, String endpoint) {
    }

    /** Public health unit organization details. */
    public record OrganizationInfo(String phuId, String phuName) {
    }

    /** Patient demographic details extracted from the bundle. */
    public record PatientInfo(
            String id,
            String name,
            String hin,
            String phone,
            String gender,
            String dob,
            String address,
            String city,
            String state,
            String postal) {
    }

    /** One immunization and its performing practitioner details. */
    public record ImmunizationRow(
            String vaccineCode,
            String vaccineCodeDisplay,
            String dateGiven,
            String primarySource,
            boolean showReportOrigin,
            String reportOrigin,
            String lotNumber,
            String expirationDate,
            String site,
            String routeDisplay,
            String doseQty,
            String doseUnit,
            String reason,
            String performerProviderNo,
            String performerName,
            String performerIdType,
            String performerId,
            String performerQualification) {
    }
}
