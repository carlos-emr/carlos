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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/billStatus.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.util.List;

/**
 * Immutable view model for the BC Bill Status page ({@code billStatus.jsp}).
 *
 * @param todayDisplay      String today's date in {@code yyyy-M-d} format
 * @param endDateMinus30    String ISO date 30 days ago
 * @param endDateMinus60    String ISO date 60 days ago
 * @param endDateMinus90    String ISO date 90 days ago
 * @param filterPatient     boolean whether patient-scoped invoice list mode is active
 * @param filterPatientRaw  String raw {@code filterPatient} parameter value
 * @param patientLastName   String resolved patient last name (empty if unavailable)
 * @param patientFirstName  String resolved patient first name (empty if unavailable)
 * @param demographicNo     String demographic filter input value
 * @param showMsp           boolean whether MSP bills are included
 * @param showWcb           boolean whether WCB bills are included
 * @param showPriv          boolean whether Private bills are included
 * @param showIcbc          boolean whether ICBC bills are included
 * @param providerView      String selected provider filter code
 * @param providers         List<ProviderOption> selectable billing report providers
 * @param serviceStartDate  String service start date filter value
 * @param serviceEndDate    String service end date filter value
 * @param billTypes         String effective bill status filter code
 * @param hiddenFilterType  String raw {@code billTypes} parameter value preserved for batch submit
 * @param billTypeOptions   List<BillTypeOption> status radio choices
 * @param adminAccess       boolean whether the user holds {@code _admin} or {@code _admin.billing} read access
 * @param listsUnsentClaims boolean whether any displayed row has status {@code I} (unsent ICBC claim)
 * @param rows              List<BillRow> bill status rows
 * @param rowCount          int number of rows
 * @param incompleteTotals  boolean whether any row had an unreadable amount, paid, or owed value
 * @param totalDisplay      String formatted CAD total of billed amounts
 * @param paidTotalDisplay  String formatted CAD total of paid amounts
 * @param owedTotalDisplay  String formatted CAD total of owed amounts
 * @since 2027-01-01
 */
public record BillStatusViewModel(
        String todayDisplay,
        String endDateMinus30,
        String endDateMinus60,
        String endDateMinus90,
        boolean filterPatient,
        String filterPatientRaw,
        String patientLastName,
        String patientFirstName,
        String demographicNo,
        boolean showMsp,
        boolean showWcb,
        boolean showPriv,
        boolean showIcbc,
        String providerView,
        List<ProviderOption> providers,
        String serviceStartDate,
        String serviceEndDate,
        String billTypes,
        String hiddenFilterType,
        List<BillTypeOption> billTypeOptions,
        boolean adminAccess,
        boolean listsUnsentClaims,
        List<BillRow> rows,
        int rowCount,
        boolean incompleteTotals,
        String totalDisplay,
        String paidTotalDisplay,
        String owedTotalDisplay) {

    /**
     * Billing report provider dropdown option.
     *
     * @param providerNo String provider identifier
     * @param lastName   String provider last name
     * @param firstName  String provider first name
     * @param picked     boolean whether this provider is currently selected
     */
    public record ProviderOption(String providerNo, String lastName, String firstName, boolean picked) {
    }

    /**
     * Status filter radio option.
     *
     * @param code   String status code posted as {@code billTypes}
     * @param label  String visible label text
     * @param title  String optional tooltip title attribute
     * @param picked boolean whether this radio button is checked
     */
    public record BillTypeOption(String code, String label, String title, boolean picked) {
    }

    /**
     * Rejection code popup link rendered inside the MSGS column.
     *
     * @param label           String rejection code/message text
     * @param billingMasterNo String target claim number
     */
    public record RejectionLink(String label, String billingMasterNo) {
    }

    /**
     * Single bill row displayed in {@code #resultsTable}.
     *
     * @param billingNo         String invoice number
     * @param billMasterNo      String claim line number
     * @param checkboxValue     String {@code billingNo_billMasterNo} batch action value
     * @param unknownBalance    boolean whether the checkbox must stay disabled due to unreadable money values
     * @param seqNum            String Teleplan sequence number
     * @param apptDate          String service date text
     * @param apptDateSortValue String numeric sort value for {@code apptDate}
     * @param billingType       String billing type (MSP, WCB, Pri, ICBC)
     * @param demoNo            String patient demographic number
     * @param demoName          String patient display name
     * @param providerLastName  String provider last name
     * @param providerFirstName String provider first name
     * @param statusDesc        String billing status description (may be null)
     * @param code              String fee code
     * @param quantity          String billed units/quantity
     * @param amountDisplay     String formatted billed amount or {@code "Unknown"}
     * @param amountSortValue   String plain numeric sort value or empty when unreadable
     * @param badAmount         boolean whether billed amount was unreadable
     * @param paidDisplay       String formatted paid amount or {@code "Unknown"}
     * @param paidSortValue     String plain numeric sort value or empty when unreadable
     * @param badPaid           boolean whether paid amount was unreadable
     * @param owedDisplay       String formatted owed amount or {@code "Unknown"}
     * @param owedSortValue     String plain numeric sort value or empty when unreadable
     * @param badOwed           boolean whether owed amount was unreadable
     * @param dx1               String primary diagnostic code
     * @param privateBill       boolean whether the invoice is a private bill
     * @param rejectionLinks    List<RejectionLink> C12 and current error rejection links
     */
    public record BillRow(
            String billingNo,
            String billMasterNo,
            String checkboxValue,
            boolean unknownBalance,
            String seqNum,
            String apptDate,
            String apptDateSortValue,
            String billingType,
            String demoNo,
            String demoName,
            String providerLastName,
            String providerFirstName,
            String statusDesc,
            String code,
            String quantity,
            String amountDisplay,
            String amountSortValue,
            boolean badAmount,
            String paidDisplay,
            String paidSortValue,
            boolean badPaid,
            String owedDisplay,
            String owedSortValue,
            boolean badOwed,
            String dx1,
            boolean privateBill,
            List<RejectionLink> rejectionLinks) {
    }
}
