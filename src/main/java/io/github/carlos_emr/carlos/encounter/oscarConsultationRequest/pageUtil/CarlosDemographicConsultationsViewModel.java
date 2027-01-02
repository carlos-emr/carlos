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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil;

import java.util.List;

/**
 * View model rendered by {@code DisplayDemographicConsultationRequests.jsp}.
 *
 * @param patientLastName  String patient last name
 * @param patientFirstName String patient first name
 * @param patientSex       String patient sex
 * @param patientAge       String patient age
 * @param newConsultUrl    String URL for creating a new consultation request for the patient
 * @param loaded           boolean true when the consultation list loaded successfully
 * @param rows             List&lt;ConsultationRow&gt; consultation request rows for the patient
 * @since 2027-01-02
 */
public record CarlosDemographicConsultationsViewModel(
        String patientLastName,
        String patientFirstName,
        String patientSex,
        String patientAge,
        String newConsultUrl,
        boolean loaded,
        List<ConsultationRow> rows) {

    /** Compact constructor enforcing immutable rows and non-null strings. */
    public CarlosDemographicConsultationsViewModel {
        patientLastName = patientLastName == null ? "" : patientLastName;
        patientFirstName = patientFirstName == null ? "" : patientFirstName;
        patientSex = patientSex == null ? "" : patientSex;
        patientAge = patientAge == null ? "" : patientAge;
        newConsultUrl = newConsultUrl == null ? "" : newConsultUrl;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    /**
     * One row in the patient consultation request table.
     *
     * @param statusCode          String consultation status code
     * @param statusKey           String resource bundle key for status text, or empty
     * @param urgencyKey          String resource bundle key for urgency text, or empty
     * @param patientName         String formatted patient name
     * @param mrpName             String formatted MRP name
     * @param consultProviderName String formatted requesting provider name, or empty
     * @param serviceDesc         String consultation service description
     * @param specialistName      String specialist display name
     * @param referralDate        String ISO-formatted referral date, or empty
     * @param viewRequestUrl      String URL to open the consultation request detail view
     */
    public record ConsultationRow(
            String statusCode,
            String statusKey,
            String urgencyKey,
            String patientName,
            String mrpName,
            String consultProviderName,
            String serviceDesc,
            String specialistName,
            String referralDate,
            String viewRequestUrl) {

        /** Compact constructor coalescing null values to empty strings. */
        public ConsultationRow {
            statusCode = statusCode == null ? "" : statusCode;
            statusKey = statusKey == null ? "" : statusKey;
            urgencyKey = urgencyKey == null ? "" : urgencyKey;
            patientName = patientName == null ? "" : patientName;
            mrpName = mrpName == null ? "" : mrpName;
            consultProviderName = consultProviderName == null ? "" : consultProviderName;
            serviceDesc = serviceDesc == null ? "" : serviceDesc;
            specialistName = specialistName == null ? "" : specialistName;
            referralDate = referralDate == null ? "" : referralDate;
            viewRequestUrl = viewRequestUrl == null ? "" : viewRequestUrl;
        }
    }
}
