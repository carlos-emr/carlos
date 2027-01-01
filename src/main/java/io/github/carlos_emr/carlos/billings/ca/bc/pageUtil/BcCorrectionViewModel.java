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
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * View model for the BC billing correction entry page ({@code billing/CA/BC/billingCorrection.jsp}).
 *
 * @param billNo             String invoice number text displayed in the lookup field
 * @param updateDate         String last update date
 * @param demoName           String patient name stored on the invoice
 * @param hin                String health insurance number (with version for non-BC cards)
 * @param demoSex            String patient sex code
 * @param hcSex              String numeric health card sex code ({@code 1}, {@code 2}, or empty)
 * @param demoDob            String patient date of birth or empty string when missing
 * @param demoAddress        String patient street address
 * @param demoCity           String patient city
 * @param demoProvince       String patient province
 * @param demoPostal         String patient postal code
 * @param referralDoctor     String referring physician name
 * @param referralDoctorOhip String referring physician billing number
 * @param specialty          String billing specialty ({@code flu} or empty)
 * @param hcType             String health card province code
 * @param manualReview       String {@code checked} or empty
 * @param referralStatus     String {@code checked} or empty
 * @param rosterStatus       String patient roster status
 * @param billType           String billing status/type code
 * @param billDate           String billing date string
 * @param location           String clinic location reference code
 * @param provider           String billing provider number
 * @param visitType          String visit type code
 * @param visitDate          String visit/admission date string
 * @param diagCode           String diagnostic code from the last active detail row
 * @param curYear            int current year for calendar popup links
 * @param curMonth           int current 1-based month for calendar popup links
 * @param clinicLocations    List of clinic location dropdown options
 * @param providers          List of active billable provider dropdown options
 * @param existingLines      List of non-deleted billing detail lines
 * @param blankLineIndices   List of zero-based indices for trailing blank service rows up to 5
 * @since 2027-01-01
 */
public record BcCorrectionViewModel(
        String billNo,
        String updateDate,
        String demoName,
        String hin,
        String demoSex,
        String hcSex,
        String demoDob,
        String demoAddress,
        String demoCity,
        String demoProvince,
        String demoPostal,
        String referralDoctor,
        String referralDoctorOhip,
        String specialty,
        String hcType,
        String manualReview,
        String referralStatus,
        String rosterStatus,
        String billType,
        String billDate,
        String location,
        String provider,
        String visitType,
        String visitDate,
        String diagCode,
        int curYear,
        int curMonth,
        List<LocationOption> clinicLocations,
        List<ProviderOption> providers,
        List<ServiceLineRow> existingLines,
        List<Integer> blankLineIndices) {

    /**
     * Copies lists so the view model remains immutable.
     */
    public BcCorrectionViewModel {
        clinicLocations = clinicLocations == null ? List.of() : List.copyOf(clinicLocations);
        providers = providers == null ? List.of() : List.copyOf(providers);
        existingLines = existingLines == null ? List.of() : List.copyOf(existingLines);
        blankLineIndices = blankLineIndices == null ? List.of() : List.copyOf(blankLineIndices);
    }

    /**
     * Clinic visit location dropdown option.
     *
     * @param locationNo   String clinic location code
     * @param locationName String clinic location display name
     */
    public record LocationOption(String locationNo, String locationName) {
    }

    /**
     * Billable provider dropdown option.
     *
     * @param providerNo String provider identifier
     * @param lastName   String provider last name
     * @param firstName  String provider first name
     */
    public record ProviderOption(String providerNo, String lastName, String firstName) {
    }

    /**
     * Existing non-deleted service line row rendered in the correction form.
     *
     * @param rowNumber       int 1-based row number for hidden {@code xml_*} fields
     * @param rowIndex        int 0-based index for editable fields
     * @param serviceCode     String service code
     * @param serviceDesc     String service description
     * @param billingUnit     String billed units
     * @param formattedAmount String dollar-formatted line amount
     */
    public record ServiceLineRow(
            int rowNumber,
            int rowIndex,
            String serviceCode,
            String serviceDesc,
            String billingUnit,
            String formattedAmount) {
    }
}
