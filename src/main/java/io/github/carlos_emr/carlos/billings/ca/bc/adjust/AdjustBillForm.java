/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java and BillingReProcessBillForm.java.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.BindParam;

/**
 * What Adjust Bill sends. The patient and the invoice are those of the stored claim, so the page does not send them.
 *
 * @param claimNumber       the {@code billingmaster} row
 * @param correctionVersion what the page showed; see {@code LegacyBillingCorrectionVersion}
 * @param status            the type of bill that the user picked; empty if none
 * @param clarificationCode the first two characters are stored
 * @param billingAmount     the total, with the units and the tax
 * @param adjustmentType    {@code 1} for a debit
 * @param workSafeForm      the report of a WorkSafeBC claim, if the user chose one
 * @since 2003-03-14
 */
public record AdjustBillForm(
        @NotNull @Pattern(regexp = "\\d{1,9}") @BindParam("billingmasterNo") String claimNumber,
        String correctionVersion,
        String insurerCode,
        @BindParam("providerNo") String physician,
        String dependentNo,
        String afterHours,
        String status,
        @NotNull @Size(min = 2) @BindParam("locationVisit") String clarificationCode,
        String anatomicalArea,
        String newProgram,
        @BindParam("service_code") String serviceCode,
        String billingUnit,
        @Pattern(regexp = LineAmount.DECIMAL) String billingAmount,
        String dx1,
        String dx2,
        String dx3,
        String paymentMode,
        String submissionCode,
        String serviceDate,
        String serviceToDay,
        String serviceLocation,
        @BindParam("referalPracCD1") String referralType1,
        @BindParam("referalPrac1") String referralNumber1,
        @BindParam("referalPracCD2") String referralType2,
        @BindParam("referalPrac2") String referralNumber2,
        @BindParam("timeCallRec") String timeCalled,
        String startTime,
        String finishTime,
        String correspondenceCode,
        String mvaClaim,
        @BindParam("shortComment") String claimComment,
        String icbcClaim,
        @BindParam("facilityNum") String facilityNumber,
        @BindParam("facilitySubNum") String facilitySubNumber,
        @BindParam("notes") String correspondenceNote,
        String messageNotes,
        String debitRequestSeqNum,
        String debitRequestDate,
        @Pattern(regexp = LineAmount.DECIMAL) @BindParam("adjAmount") String adjustmentAmount,
        @BindParam("adjType") String adjustmentType,
        @BindParam("WCBid") String workSafeForm) {

    private static final String DEBIT = "1";

    @AssertTrue
    public boolean isDebitDayThere() {
        return !DebitReference.isNeededFor(submissionCode) || debit().hasDay();
    }

    int claim() {
        return Integer.parseInt(claimNumber);
    }

    DebitReference debit() {
        return new DebitReference(debitRequestSeqNum, debitRequestDate);
    }

    /** The internal adjustment, below zero for a debit; {@code null} for none. */
    Double adjustment() {
        if (adjustmentAmount == null || adjustmentAmount.isEmpty()) {
            return null;
        }
        double amount = Math.abs(Double.parseDouble(adjustmentAmount));
        return Double.valueOf(DEBIT.equals(adjustmentType) ? -amount : amount);
    }
}
