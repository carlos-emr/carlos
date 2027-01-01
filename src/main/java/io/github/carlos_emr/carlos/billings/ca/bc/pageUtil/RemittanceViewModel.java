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
 * Modifications by CARLOS Contributors, 2027: derived from viewReconcileReports.jsp, genTAS00.jsp,
 * genTAS01.jsp, genTAS22.jsp, and genTAS00ByOfficeNo.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.List;

/**
 * Immutable view models for the BC MSP Teleplan remittance pages.
 *
 * @since 2027-01-01
 */
public final class RemittanceViewModel {

    private RemittanceViewModel() {
    }

    /**
     * Row for {@code viewReconcileReports.jsp}.
     *
     * @param raNo           String remittance header ID
     * @param paymentDate    String payment date text
     * @param payable        String payee name
     * @param amountBilled   String formatted billed amount
     * @param payeeNo        String payee number
     * @param amountPaid     String formatted paid amount
     * @param balanceForward String formatted balance forward
     * @param chequeAmount   String formatted cheque amount
     * @param newBalance     String formatted new balance
     * @param status         String remittance status code
     */
    public record ReconcileReportRow(String raNo, String paymentDate, String payable, String amountBilled,
                                     String payeeNo, String amountPaid, String balanceForward, String chequeAmount,
                                     String newBalance, String status) {
    }

    /**
     * View model for {@code viewReconcileReports.jsp}.
     *
     * @param rows List<ReconcileReportRow> reconciliation header rows
     */
    public record ReconcileReportListView(List<ReconcileReportRow> rows) {
    }

    /**
     * Practitioner filter option shared across remittance detail and summary pages.
     *
     * @param practitionerNo String practitioner billing number
     * @param lastName       String provider last name
     * @param firstName      String provider first name
     * @param picked         boolean whether this option is currently selected
     */
    public record ProviderOption(String practitionerNo, String lastName, String firstName, boolean picked) {
    }

    /**
     * Remittance claim detail row shared by {@code genTAS00.jsp}, {@code genTAS01.jsp}, and
     * {@code genTAS00ByOfficeNo.jsp}.
     *
     * @param officeNo        String office folio number
     * @param officeNoLinked  boolean whether {@code officeNo} safely links to a local claim
     * @param practitionerNo  String practitioner number
     * @param billFeeSchedule String billed fee schedule code
     * @param payment         String payment date text
     * @param billAmount      String formatted billed amount
     * @param paidAmount      String formatted paid amount
     * @param exp1            String explanation code 1
     * @param exp2            String explanation code 2
     * @param exp3            String explanation code 3
     * @param ajc1            String adjustment code 1
     * @param aja1            String formatted adjustment amount 1
     * @param ajc2            String adjustment code 2
     * @param aja2            String formatted adjustment amount 2
     * @param ajc3            String adjustment code 3
     * @param aja3            String formatted adjustment amount 3
     * @param ajc4            String adjustment code 4
     * @param aja4            String formatted adjustment amount 4
     * @param ajc5            String adjustment code 5
     * @param aja5            String formatted adjustment amount 5
     * @param ajc6            String adjustment code 6
     * @param aja6            String formatted adjustment amount 6
     * @param ajc7            String adjustment code 7
     * @param aja7            String formatted adjustment amount 7
     * @param s00Type         String Teleplan record type (e.g. {@code S00}, {@code S01})
     * @param lineStatusLabel String human-readable line status label
     */
    public record ClaimDetailRow(String officeNo, boolean officeNoLinked, String practitionerNo,
                                 String billFeeSchedule, String payment, String billAmount, String paidAmount,
                                 String exp1, String exp2, String exp3,
                                 String ajc1, String aja1, String ajc2, String aja2,
                                 String ajc3, String aja3, String ajc4, String aja4,
                                 String ajc5, String aja5, String ajc6, String aja6,
                                 String ajc7, String aja7, String s00Type, String lineStatusLabel) {
    }

    /**
     * View model for {@code genTAS00.jsp} and {@code genTAS01.jsp}.
     *
     * @param raNo        String remittance header ID
     * @param proNo       String selected practitioner filter
     * @param allPicked   boolean whether the "All Providers" option is selected
     * @param providers   List<ProviderOption> selectable practitioners on this remittance
     * @param rows        List<ClaimDetailRow> claim detail lines
     */
    public record ClaimListView(String raNo, String proNo, boolean allPicked,
                                List<ProviderOption> providers, List<ClaimDetailRow> rows) {
    }

    /**
     * View model for {@code genTAS00ByOfficeNo.jsp}.
     *
     * @param officeNo    String requested office folio number
     * @param rows        List<ClaimDetailRow> matching remittance lines
     * @param recordCount int total number of matching rows
     */
    public record ClaimHistoryView(String officeNo, List<ClaimDetailRow> rows, int recordCount) {
    }

    /**
     * Practitioner total row (S22) for {@code genTAS22.jsp}.
     *
     * @param payment          String payment date text
     * @param practitionerNo   String practitioner number
     * @param practitionerName String practitioner name
     * @param amountBilled     String formatted billed amount
     * @param amountPaid       String formatted paid amount
     * @param statusLabel      String line-code status description
     */
    public record PractitionerTotalRow(String payment, String practitionerNo, String practitionerName,
                                       String amountBilled, String amountPaid, String statusLabel) {
    }

    /**
     * Payee adjustment row (S23) for {@code genTAS22.jsp}.
     *
     * @param payment         String payment date text
     * @param payeeNo         String payee number
     * @param ajc             String adjustment code
     * @param aji             String practitioner identifier
     * @param ajm             String practitioner name/reference
     * @param calcMethod      String calculation method
     * @param regularPercent  String formatted regular percentage
     * @param oneTimePercent  String formatted one-time percentage
     * @param netAmount       String formatted net amount
     * @param regularAmount   String formatted regular amount
     * @param oneTimeAmount   String formatted one-time amount
     * @param balanceForward  String formatted balance forward
     * @param adjMade         String formatted adjustment made
     * @param adjOutstanding  String formatted adjustment outstanding
     */
    public record AdjustmentRow(String payment, String payeeNo, String ajc, String aji, String ajm,
                                String calcMethod, String regularPercent, String oneTimePercent,
                                String netAmount, String regularAmount, String oneTimeAmount,
                                String balanceForward, String adjMade, String adjOutstanding) {
    }

    /**
     * Remittance message row (S25) for {@code genTAS22.jsp}.
     *
     * @param payment        String payment date text
     * @param payeeNo        String payee number
     * @param practitionerNo String practitioner number
     * @param message        String message body
     */
    public record MessageRow(String payment, String payeeNo, String practitionerNo, String message) {
    }

    /**
     * View model for {@code genTAS22.jsp}.
     *
     * @param raNo               String remittance header ID
     * @param proNo              String selected practitioner filter
     * @param allPicked          boolean whether the "All Providers" option is selected
     * @param providers          List<ProviderOption> selectable practitioners on this remittance
     * @param practitionerTotals List<PractitionerTotalRow> S22 rows
     * @param adjustments        List<AdjustmentRow> S23 rows
     * @param messages           List<MessageRow> S25 rows
     */
    public record SummaryView(String raNo, String proNo, boolean allPicked,
                              List<ProviderOption> providers,
                              List<PractitionerTotalRow> practitionerTotals,
                              List<AdjustmentRow> adjustments,
                              List<MessageRow> messages) {
    }
}
