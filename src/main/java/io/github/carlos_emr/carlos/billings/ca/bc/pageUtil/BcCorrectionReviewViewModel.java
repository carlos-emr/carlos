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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingItemBean;
import io.github.carlos_emr.BillingPatientDataBean;
import io.github.carlos_emr.SxmlMisc;

/**
 * View model for the BC billing correction review page ({@code billing/CA/BC/billingCorrectionReview.jsp}).
 *
 * @param updateDate          String last update date
 * @param demoName            String patient name
 * @param hin                 String health insurance number
 * @param sex                 String patient sex
 * @param dob                 String patient date of birth
 * @param address             String patient street address
 * @param city                String patient city
 * @param province            String patient province
 * @param postal              String patient postal code
 * @param referralDoctor      String referring physician name
 * @param referralDoctorOhip  String referring physician billing number
 * @param hcType              String health card province code
 * @param manualReviewDisplay String {@code "Yes"} or {@code "N/A"}
 * @param referralDisplay     String {@code "Yes"} or {@code "N/A"}
 * @param rosterStatus        String patient roster status
 * @param status              String billing type/status code
 * @param billingDate         String billing date
 * @param clinicRefCode       String visit location code
 * @param providerNo          String billing physician number
 * @param visitType           String visit type code
 * @param visitDate           String visit date
 * @param diagCode            String diagnostic code from the last reviewed line
 * @param formattedTotal      String dollar-formatted invoice total
 * @param lines               List of reviewed billing line rows
 * @since 2027-01-01
 */
public record BcCorrectionReviewViewModel(
        String updateDate,
        String demoName,
        String hin,
        String sex,
        String dob,
        String address,
        String city,
        String province,
        String postal,
        String referralDoctor,
        String referralDoctorOhip,
        String hcType,
        String manualReviewDisplay,
        String referralDisplay,
        String rosterStatus,
        String status,
        String billingDate,
        String clinicRefCode,
        String providerNo,
        String visitType,
        String visitDate,
        String diagCode,
        String formattedTotal,
        List<ReviewLine> lines) {

    /**
     * Copies line list so the view model remains immutable.
     */
    public BcCorrectionReviewViewModel {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /**
     * Single service line displayed on the correction review page.
     *
     * @param serviceCode  String service code
     * @param desc         String service description
     * @param quantity     String unit quantity
     * @param formattedFee String dollar-formatted fee
     */
    public record ReviewLine(String serviceCode, String desc, String quantity, String formattedFee) {
    }

    /**
     * Builds the review view model from a staged correction.
     *
     * @param correction BcCorrectionStaging.StagedCorrection staged by {@code BcCorrectionValidationService}
     * @return BcCorrectionReviewViewModel ready for display
     */
    public static BcCorrectionReviewViewModel from(BcCorrectionStaging.StagedCorrection correction) {
        BillingDataBean data = correction == null ? null : correction.data();
        BillingPatientDataBean patient = correction == null ? null : correction.patient();
        BillingBean billing = correction == null ? null : correction.billing();
        String content = data == null ? null : data.getContent();

        String diagCode = "";
        List<ReviewLine> lines = new ArrayList<>();
        if (billing != null && billing.getBillingItems() != null) {
            for (Object entry : billing.getBillingItems()) {
                if (entry instanceof BillingItemBean item) {
                    diagCode = Objects.toString(item.getDiag_code(), "");
                    lines.add(new ReviewLine(
                            Objects.toString(item.getService_code(), ""),
                            Objects.toString(item.getDesc(), ""),
                            Objects.toString(item.getQuantity(), ""),
                            BcCorrectionViewModelAssembler.formatCents(item.getService_value())));
                }
            }
        }

        return new BcCorrectionReviewViewModel(
                data == null ? "" : Objects.toString(data.getUpdate_date(), ""),
                patient == null ? "" : Objects.toString(patient.getDemoname(), ""),
                data == null ? "" : Objects.toString(data.getHin(), ""),
                patient == null ? "" : Objects.toString(patient.getSex(), ""),
                data == null ? "" : Objects.toString(data.getDob(), ""),
                patient == null ? "" : Objects.toString(patient.getAddress(), ""),
                patient == null ? "" : Objects.toString(patient.getCity(), ""),
                patient == null ? "" : Objects.toString(patient.getProvince(), ""),
                patient == null ? "" : Objects.toString(patient.getPostal(), ""),
                Objects.toString(SxmlMisc.getXmlContent(content, "<rd>", "</rd>"), ""),
                Objects.toString(SxmlMisc.getXmlContent(content, "<rdohip>", "</rdohip>"), ""),
                Objects.toString(SxmlMisc.getXmlContent(content, "<hctype>", "</hctype>"), ""),
                "checked".equals(SxmlMisc.getXmlContent(content, "<mreview>", "</mreview>")) ? "Yes" : "N/A",
                "checked".equals(SxmlMisc.getXmlContent(content, "<xml_referral>", "</xml_referral>")) ? "Yes" : "N/A",
                Objects.toString(SxmlMisc.getXmlContent(content, "<xml_roster>", "</xml_roster>"), ""),
                data == null ? "" : Objects.toString(data.getStatus(), ""),
                data == null ? "" : Objects.toString(data.getBilling_date(), ""),
                data == null ? "" : Objects.toString(data.getClinic_ref_code(), ""),
                data == null ? "" : Objects.toString(data.getProviderNo(), ""),
                data == null ? "" : Objects.toString(data.getVisittype(), ""),
                data == null ? "" : Objects.toString(data.getVisitdate(), ""),
                diagCode,
                BcCorrectionViewModelAssembler.formatCents(data == null ? null : data.getTotal()),
                lines);
    }
}
