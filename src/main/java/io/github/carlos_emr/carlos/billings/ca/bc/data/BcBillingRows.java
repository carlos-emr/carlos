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
 */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

/**
 * Detached BC billing projections with no live persistence resources.
 *
 * <p>Strings retain JDBC nulls, blanks and legacy column formats. Claimed fees and private
 * payments are decimal dollar strings; Teleplan amounts retain implied cents and negative
 * overpunch suffixes. No rounding, trimming or date parsing happens in these carriers.
 * Diagnostic descriptions redact all field values.</p>
 *
 * @since 2026-11-02
 */
public final class BcBillingRows {
    private BcBillingRows() {}
    /**
     * Invoice/report columns joined to the billing provider. {@code billAmount} is a decimal
     * dollar string and {@code serviceDate} comes from {@link BcBillingDates#reportDay}. {@code serviceToDay}
     * is the legacy two-digit end-day field. {@code updateDate} and {@code dob} retain their source
     * JDBC/legacy representations.
     *
     * @since 2026-11-02
     */
    public record BillRow(
            String billingtype,
            String billingNo,
            String demographicNo,
            String billingUnit,
            String demographicName,
            String updateDate,
            String billingstatus,
            String serviceEndTime,
            String serviceStartTime,
            String serviceToDay,
            String billingmasterNo,
            String billAmount,
            String billingCode,
            String dxCode1,
            String serviceDate,
            String mvaClaimCode,
            String phn,
            String serviceLocation,
            String dob,
            String oinSexCode,
            String apptProviderNo,
            String providerNo,
            String firstName,
            String lastName) {
        @Override
        public String toString() {
            return "BillRow[redacted]";
        }
    }

    /**
     * MSP payment/refund columns. {@code tPaidamt} and {@code tAja1} through {@code tAja7}
     * retain Teleplan implied-cent strings, including negative overpunch suffixes.
     * Payment dates retain compact {@code yyyyMMdd} values; {@code serviceDate} comes from
     * {@link BcBillingDates#reportDay}.
     *
     * @since 2026-11-02
     */
    public record PaymentRow(
            String billingtype,
            String tPayment,
            String paymentMethod,
            String demographicNo,
            String demographicName,
            String tPaidamt,
            String billingmasterNo,
            String serviceDate,
            String tDataseq,
            String tExp1,
            String tExp2,
            String tPractitionerno,
            String providerNo,
            String payeeNo,
            String tAjc1,
            String tAja1,
            String tAja2,
            String tAja3,
            String tAja4,
            String tAja5,
            String tAja6,
            String tAja7) {
        @Override
        public String toString() {
            return "PaymentRow[redacted]";
        }
    }

    /**
     * Private payment-history columns, excluding internal adjustments in the report query.
     * {@code amountReceived} is a signed decimal dollar string; {@code serviceDate} comes from
     * {@link BcBillingDates#reportDay}. {@code creationDate} is an immutable SQL-calendar date ({@code yyyy-MM-dd}),
     * or null when the database value is null.
     *
     * @since 2026-11-02
     */
    public record PrivatePaymentRow(
            String billingmasterNo,
            String billingtype,
            String demographicNo,
            String demographicName,
            String serviceDate,
            String apptProviderNo,
            String providerNo,
            String payeeNo,
            String amountReceived,
            java.time.LocalDate creationDate,
            String paymentTypeId) {
        @Override
        public String toString() {
            return "PrivatePaymentRow[redacted]";
        }
    }

    /**
     * The fee, fee item and diagnosis used by WCB billing reports. {@code amount} retains
     * the stored decimal dollar string; optional source values remain null or blank.
     *
     * @since 2026-11-02
     */
    public record WcbRow(
            String amount,
            String feeItem,
            String diagnosis) {
        @Override
        public String toString() {
            return "WcbRow[redacted]";
        }
    }

    /**
     * The unchanged 18-field Jasper remittance contract. Snake-case component names match
     * template fields. {@code t_paidamt} retains implied cents and Teleplan overpunch encoding;
     * {@code t_servicedate} comes from {@link BcBillingDates#reportDay} and {@code t_payment} retains
     * the compact {@code yyyyMMdd} string.
     * Nullable identifiers and explanation fields remain null.
     *
     * @since 2026-11-02
     */
    public record RemittanceRow(
            String billing_code,
            String first_name,
            String last_name,
            String t_practitionerno,
            String t_s00type,
            String t_servicedate,
            String t_payment,
            String t_datacenter,
            String demographic_name,
            Integer demographic_no,
            String t_paidamt,
            String t_exp1,
            String t_exp2,
            String t_exp3,
            String t_exp4,
            String t_exp5,
            String t_exp6,
            String t_dataseq) {
        @Override
        public String toString() {
            return "RemittanceRow[redacted]";
        }
    }
}
