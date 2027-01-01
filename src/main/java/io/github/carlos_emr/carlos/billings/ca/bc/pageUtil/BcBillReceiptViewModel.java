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
 * View model for the BC private bill receipt page ({@code billing/CA/BC/billReceipt.jsp}).
 *
 * @param formattedDate            String rendered invoice print timestamp
 * @param clinicName               String header clinic name
 * @param clinicAddress            String header clinic street address
 * @param clinicCity               String header clinic city
 * @param clinicProvince           String header clinic province
 * @param clinicPostal             String header clinic postal code
 * @param clinicPhone              String header clinic phone (first delimited entry or fallback)
 * @param clinicFax                String header clinic fax (first delimited entry or fallback)
 * @param patientAddress           String patient street address
 * @param patientCity              String patient city
 * @param patientProvince          String patient province display code
 * @param patientPostal            String patient postal code
 * @param patientSex               String patient gender/sex code
 * @param patientDob               String patient formatted date of birth
 * @param lines                    List of receipt line items with their payment/adjustment transactions
 * @param shownSubtotal            String Canada-formatted subtotal amount
 * @param shownTotal               String Canada-formatted total amount
 * @param shownPayments            String Canada-formatted payments total
 * @param shownRefunds             String Canada-formatted refunds total
 * @param shownAdjustments         String Canada-formatted adjustments total
 * @param hasAdjustments           boolean whether any internal adjustment rows exist
 * @param shownBalance             String Canada-formatted balance owing
 * @param summaryRowSpan           int row span for the "Please Make Cheque Payable To" cell
 * @param showClinicInfo           boolean whether clinic contact info displays under payee
 * @param useCustomClinic          boolean whether custom clinic text is active
 * @param clinicCustomText         String custom clinic text when {@code useCustomClinic} is true
 * @param payeeClinicName          String clinic name inside payee block
 * @param payeeClinicAddressLine   String formatted address inside payee block
 * @param payeeClinicPhone         String phone inside payee block
 * @param payeeClinicFax           String fax inside payee block
 * @param billingMasterNo          String primary claim billingmaster number for Edit Invoice
 * @since 2027-01-01
 */
public record BcBillReceiptViewModel(
        String formattedDate,
        String clinicName,
        String clinicAddress,
        String clinicCity,
        String clinicProvince,
        String clinicPostal,
        String clinicPhone,
        String clinicFax,
        String patientAddress,
        String patientCity,
        String patientProvince,
        String patientPostal,
        String patientSex,
        String patientDob,
        List<ReceiptLine> lines,
        String shownSubtotal,
        String shownTotal,
        String shownPayments,
        String shownRefunds,
        String shownAdjustments,
        boolean hasAdjustments,
        String shownBalance,
        int summaryRowSpan,
        boolean showClinicInfo,
        boolean useCustomClinic,
        String clinicCustomText,
        String payeeClinicName,
        String payeeClinicAddressLine,
        String payeeClinicPhone,
        String payeeClinicFax,
        String billingMasterNo) {

    /**
     * Copies line list to keep the view model immutable.
     */
    public BcBillReceiptViewModel {
        lines = lines == null ? List.of() : List.copyOf(lines);
    }

    /**
     * One service line shown on a BC private receipt.
     *
     * @param claimNo      int billingmaster claim number
     * @param invoiceNo    int invoice number owning this line
     * @param description  String service description
     * @param serviceCode  String service code
     * @param units        double billed units
     * @param shownPrice   String Canada-formatted unit fee
     * @param shownAmount  String Canada-formatted line total
     * @param transactions List of non-zero payment, refund, and adjustment history rows
     */
    public record ReceiptLine(
            int claimNo,
            int invoiceNo,
            String description,
            String serviceCode,
            double units,
            String shownPrice,
            String shownAmount,
            List<ReceiptTransaction> transactions) {

        /**
         * Copies transaction list to keep the line immutable.
         */
        public ReceiptLine {
            transactions = transactions == null ? List.of() : List.copyOf(transactions);
        }
    }

    /**
     * One payment, refund, or adjustment transaction displayed beneath a receipt line.
     *
     * @param adjustment      boolean true for internal adjustments ({@code PAYTYPE_IA})
     * @param label           String {@code "Payment"} or {@code "Refund"} when not an adjustment
     * @param paymentTypeDesc String payment type description
     * @param archiveDate     String creation/archive timestamp text
     * @param shownAmount     String Canada-formatted negated amount
     */
    public record ReceiptTransaction(
            boolean adjustment,
            String label,
            String paymentTypeDesc,
            String archiveDate,
            String shownAmount) {
    }
}
