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
 * Modifications by CARLOS Contributors, 2027: derived from billing/CA/BC/adjustBill.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.util.List;
import java.util.Map;

/**
 * Immutable display view model for BC Adjust Bill ({@code adjustBill.jsp}).
 *
 * @param found                    boolean whether claim field data was available
 * @param billingMasterNo          String claim line number
 * @param invoiceNo                String parent invoice number
 * @param updateDate               String formatted invoice last-update date
 * @param creatorName              String display name or ID of the invoice creator
 * @param rejectionRecords         List<String> C12 and S00 rejection descriptions
 * @param billTypeKey              String optional message key overriding the status label in {@code billType_frag.jsp}
 * @param billType                 String current billing status code
 * @param showViewInvoice          boolean whether the "View Invoice" link should render
 * @param invoiceBillingType       String invoice billing type (MSP, WCB, Pri, ICBC)
 * @param settled                  boolean whether the claim status is {@code S}
 * @param privateBill              boolean whether the invoice billing type is {@code Pri}
 * @param wcbBill                  boolean whether the invoice billing type is {@code WCB}
 * @param wcbId                    String linked WCB form ID
 * @param demoNo                   String patient demographic number
 * @param demoName                 String patient formatted name
 * @param demoSex                  String patient sex code
 * @param hcSex                    String Teleplan numeric sex code
 * @param demoDob                  String patient DOB formatted or empty
 * @param demoAddress              String patient street address
 * @param demoCity                 String patient city
 * @param demoProvince             String patient province
 * @param demoPostal               String patient postal code
 * @param hcType                   String billed health card type
 * @param healthDisplay            String billed PHN or out-of-province registration number
 * @param fields                   Map<String, String> immutable claim field snapshot
 * @param providerNo               String billing physician provider number
 * @param visitDate                String formatted visit/admission date
 * @param visitType                String service location/visit type code
 * @param curYear                  int current calendar year
 * @param curMonth                 int current 1-based calendar month
 * @param physicians               List<OptionItem> selectable billing physicians
 * @param visitTypes               List<OptionItem> visit type choices
 * @param dependentOptions         List<OptionItem> dependent number choices
 * @param afterHoursOptions        List<OptionItem> after-hours choices
 * @param mvaOptions               List<OptionItem> MVA claim choices
 * @param referralCd1Options       List<OptionItem> referral practitioner 1 direction choices
 * @param referralCd2Options       List<OptionItem> referral practitioner 2 direction choices
 * @param paymentModeOptions       List<OptionItem> payment mode choices
 * @param submissionCodeOptions    List<OptionItem> submission code choices
 * @param correspondenceCodeOptions List<OptionItem> correspondence code choices
 * @param insurerCodeOptions       List<OptionItem> insurer code choices
 * @param serviceDesc              String fee code description
 * @param billValue                String schedule fee value for the service date
 * @param gstFlag                  boolean whether GST applies to the service code
 * @param gstNumeric               String numeric GST percent for JS calculation
 * @param gstDisplay               String display label for GST percentage
 * @param gstTotal                 String stored GST amount or {@code "0.00"}
 * @param dx1Desc                  String diagnostic code 1 description
 * @param dx2Desc                  String diagnostic code 2 description
 * @param dx3Desc                  String diagnostic code 3 description
 * @param correspondenceNote       String MSP correspondence note text
 * @param messageNotes             String clinic billing note text
 * @param billRegion               String configured billing region
 * @since 2027-01-01
 */
public record AdjustBillPageViewModel(
        boolean found,
        String billingMasterNo,
        String invoiceNo,
        String updateDate,
        String creatorName,
        List<String> rejectionRecords,
        String billTypeKey,
        String billType,
        boolean showViewInvoice,
        String invoiceBillingType,
        boolean settled,
        boolean privateBill,
        boolean wcbBill,
        String wcbId,
        String demoNo,
        String demoName,
        String demoSex,
        String hcSex,
        String demoDob,
        String demoAddress,
        String demoCity,
        String demoProvince,
        String demoPostal,
        String hcType,
        String healthDisplay,
        Map<String, String> fields,
        String providerNo,
        String visitDate,
        String visitType,
        int curYear,
        int curMonth,
        List<OptionItem> physicians,
        List<OptionItem> visitTypes,
        List<OptionItem> dependentOptions,
        List<OptionItem> afterHoursOptions,
        List<OptionItem> mvaOptions,
        List<OptionItem> referralCd1Options,
        List<OptionItem> referralCd2Options,
        List<OptionItem> paymentModeOptions,
        List<OptionItem> submissionCodeOptions,
        List<OptionItem> correspondenceCodeOptions,
        List<OptionItem> insurerCodeOptions,
        String serviceDesc,
        String billValue,
        boolean gstFlag,
        String gstNumeric,
        String gstDisplay,
        String gstTotal,
        String dx1Desc,
        String dx2Desc,
        String dx3Desc,
        String correspondenceNote,
        String messageNotes,
        String billRegion) {

    /**
     * Option entry for select dropdowns on Adjust Bill.
     *
     * @param code   String option value attribute
     * @param label  String option text
     * @param picked boolean whether this option is selected
     */
    public record OptionItem(String code, String label, boolean picked) {
    }
}
