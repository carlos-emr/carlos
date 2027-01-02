/**
 * Copyright (c) 2001-2002. Andromedia. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Andromedia, to be provided as
 * part of the OSCAR McMaster
 * EMR System
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from TeleplanCorrectionWcbController.java and TeleplanCorrectionWcbForm.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.wcb;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Objects;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.apache.commons.lang3.StringUtils;
import org.springframework.web.bind.annotation.BindParam;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingHistoryDAO;

/**
 * What the page that corrects a claim to WorkSafeBC sends. No text is longer than its column, which the database would cut
 * off without a word. The columns of the texts are the lines of the claim, so a line break in them becomes a blank.
 *
 * @param claimNumber       the {@code billingmaster} row
 * @param invoiceNumber     the {@code billing} row it belongs to
 * @param openedReport      the report that the page showed
 * @param correctionVersion snapshot of the claim and report that the page showed
 * @param adjustmentType    {@code 1} for a debit
 * @param feeItem           {@code null} if the page did not send it: it sends the code of the claim, which is one of the two
 */
public record WcbCorrectionForm(
        @NotNull(message = CHECK) @Pattern(regexp = "\\d{1,9}", message = CHECK) @BindParam("id") String claimNumber,
        @NotNull(message = CHECK) @Pattern(regexp = "\\d{1,9}", message = CHECK) @BindParam("billingNo") String invoiceNumber,
        @BindParam("correctionFormId") String openedReport,
        String correctionVersion,
        @Size(max = 1, message = CHECK) String status,
        @BindParam("adjAmount") String adjustmentAmount,
        @BindParam("adjType") String adjustmentType,
        @Size(max = 3, message = CHECK) String billingUnit,
        @BindParam("providerNo") String physician,
        @Size(max = 1, message = CHECK) String serviceLocation,
        @Size(max = 1, message = CHECK) @BindParam("w_reporttype") String reportType,
        @Size(max = 1, message = CHECK) @BindParam("w_mname") String middleInitial,
        @Size(max = 25, message = CHECK) @BindParam("w_empname") String employerName,
        @Size(max = 3, message = CHECK) @BindParam("w_emparea") String employerArea,
        @Size(max = 7, message = CHECK) @BindParam("w_empphone") String employerPhone,
        @Size(max = 25, message = CHECK) @BindParam("w_wcbno") String wcbClaimNumber,
        @Size(max = 25, message = CHECK) @BindParam("w_opaddress") String operationAddress,
        @Size(max = 25, message = CHECK) @BindParam("w_opcity") String operationCity,
        @Size(max = 1, message = CHECK) @BindParam("w_rphysician") String regularPhysician,
        @BindParam("w_duration") Integer duration,
        @Size(max = 25, message = CHECK) @BindParam("w_ftreatment") String firstTreatment,
        @Size(max = 160, message = CHECK) @BindParam("w_problem") String problem,
        @BindParam("w_servicedate") String serviceDate,
        @Size(max = 120, message = CHECK) @BindParam("w_diagnosis") String diagnosis,
        @Size(max = 5, message = CHECK) @BindParam("w_icd9") String diagnosisCode,
        @Size(max = 5, message = CHECK) @BindParam("w_bp") String bodyPart,
        @Size(max = 2, message = CHECK) @BindParam("w_side") String side,
        @Size(max = 5, message = CHECK) @BindParam("w_noi") String natureOfInjury,
        @Size(max = 1, message = CHECK) @BindParam("w_work") String disabled,
        @BindParam("w_workdate") String disabledSince,
        @BindParam("w_doi") String dateOfInjury,
        @BindParam("w_clinicinfo") String clinicalInformation,
        @Size(max = 1, message = CHECK) @BindParam("w_capability") String capable,
        @Size(max = 240, message = CHECK) @BindParam("w_capreason") String restrictions,
        @Size(max = 1, message = CHECK) @BindParam("w_estimate") String estimate,
        @BindParam("w_estimatedate") String estimateDate,
        @Size(max = 1, message = CHECK) @BindParam("w_rehab") String rehabilitation,
        @Size(max = 1, message = CHECK) @BindParam("w_rehabtype") String rehabilitationType,
        @Size(max = 1, message = CHECK) @BindParam("w_tofollow") String followUp,
        @Size(max = 1, message = CHECK) @BindParam("w_wcbadvisor") String advisor,
        @Pattern(regexp = FEE, message = CHECK) @BindParam("w_feeitem") String feeItem,
        @Pattern(regexp = FEE, message = CHECK) @BindParam("w_extrafeeitem") String extraFeeItem) {

    static final String CHECK = "oscar.billing.CA.BC.billingBC.wcb.correction.check";
    private static final String FEE = "[0-9]{5}";
    private static final String YES = "Y";

    public WcbCorrectionForm {
        billingUnit = Objects.requireNonNullElse(billingUnit, "");
        physician = StringUtils.stripToEmpty(physician);
        serviceLocation = StringUtils.stripToNull(serviceLocation);
        middleInitial = Objects.requireNonNullElse(middleInitial, "");
        employerName = Objects.requireNonNullElse(employerName, "");
        employerArea = Objects.requireNonNullElse(employerArea, "");
        employerPhone = Objects.requireNonNullElse(employerPhone, "");
        wcbClaimNumber = Objects.requireNonNullElse(wcbClaimNumber, "");
        operationAddress = Objects.requireNonNullElse(operationAddress, "");
        operationCity = Objects.requireNonNullElse(operationCity, "");
        regularPhysician = answer(regularPhysician);
        firstTreatment = oneLine(firstTreatment);
        problem = oneLine(problem);
        diagnosis = oneLine(diagnosis);
        diagnosisCode = StringUtils.stripToNull(diagnosisCode);
        side = answer(side);
        disabled = answer(disabled);
        clinicalInformation = oneLine(clinicalInformation);
        capable = answer(capable);
        restrictions = oneLine(restrictions);
        estimate = answer(estimate);
        rehabilitation = answer(rehabilitation);
        rehabilitationType = answer(rehabilitationType);
        followUp = answer(followUp);
        advisor = answer(advisor);
        feeItem = StringUtils.strip(feeItem);
        extraFeeItem = StringUtils.strip(extraFeeItem);
    }

    /** {@code null} for the blank choice of a list: the columns hold null for "not answered". */
    private static String answer(String choice) {
        return StringUtils.isBlank(choice) ? null : choice;
    }

    private static String oneLine(String text) {
        return Misc.stripLineBreaks(Objects.requireNonNullElse(text, ""));
    }

    @AssertTrue(message = CHECK)
    public boolean isServiceDateReal() {
        try {
            serviceDay();
            return true;
        } catch (DateTimeParseException _) {
            return false;
        }
    }

    @AssertTrue(message = CHECK)
    public boolean isAdjustmentStorable() {
        try {
            Double amount = adjustment();
            if (amount != null) {
                BillingHistoryDAO.amountReceivedText(amount);
            }
            return true;
        } catch (IllegalArgumentException _) {
            return false;
        }
    }

    /** {@code null} if the page sent none. */
    LocalDate serviceDay() {
        return StringUtils.isEmpty(serviceDate) ? null : LocalDate.parse(serviceDate);
    }

    /** The amount with its sign, a debit below zero; {@code null} if none was entered. */
    Double adjustment() {
        if (StringUtils.isBlank(adjustmentAmount)) {
            return null;
        }
        double amount = Math.abs(Double.parseDouble(adjustmentAmount.strip()));
        return "1".equals(adjustmentType) ? -amount : amount;
    }

    boolean hasRegularPhysician() {
        return YES.equals(regularPhysician);
    }

    boolean needsRehabilitation() {
        return YES.equals(rehabilitation);
    }
}
