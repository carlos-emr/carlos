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
 * Modifications by CARLOS Contributors, 2026: rewritten from BillingReProcessBillController.java and adjustBill.jsp.
 * Modifications by CARLOS Contributors, 2027: assemble AdjustBillPageViewModel to eliminate JSP scriptlets.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.adjust;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPBillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.MSPReconcile;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillPageViewModel.OptionItem;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingCodeData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingFormData;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingNote;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.StringUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;

/**
 * Reads a claim and builds its display model for Adjust Bill.
 *
 * @since 2003-03-14
 */
@Service
public class AdjustBillLoader {

    private static final String[] STATUS_CODES = {"W", "O", "P", "N", "X", "T", "D"};

    private final BillingDao invoices;
    private final BillingmasterDAO claims;
    private final BillingNoteDao notes;
    private final SecurityInfoManager rights;
    private final BillingStatusTypesDao statusTypes;
    private final BillTransactionsViewModelAssembler billTransactions;
    private final DemographicDao demographics;
    private final ProviderDao providers;
    private final GstSettingsService gstSettings;

    /**
     * Constructs the loader with billing, patient, provider, and GST collaborators.
     *
     * @param invoices         BillingDao BC billing invoice DAO
     * @param claims           BillingmasterDAO billing master DAO
     * @param notes            BillingNoteDao billing note DAO
     * @param rights           SecurityInfoManager privilege checker
     * @param statusTypes      BillingStatusTypesDao status description DAO
     * @param billTransactions BillTransactionsViewModelAssembler transaction history assembler
     * @param demographics     DemographicDao patient DAO
     * @param providers        ProviderDao provider DAO
     * @param gstSettings      GstSettingsService GST rate service
     */
    public AdjustBillLoader(@Qualifier("billingBCDaoImpl") BillingDao invoices,
                            @Qualifier("billingmasterDAO") BillingmasterDAO claims,
                            BillingNoteDao notes, SecurityInfoManager rights, BillingStatusTypesDao statusTypes,
                            BillTransactionsViewModelAssembler billTransactions,
                            DemographicDao demographics, ProviderDao providers, GstSettingsService gstSettings) {
        this.invoices = invoices;
        this.claims = claims;
        this.notes = notes;
        this.rights = rights;
        this.statusTypes = statusTypes;
        this.billTransactions = billTransactions;
        this.demographics = demographics;
        this.providers = providers;
        this.gstSettings = gstSettings;
    }

    /**
     * @return nothing if there is no such claim
     * @throws SecurityException if the user may not bill for the patient
     */
    @Transactional(readOnly = true)
    public Optional<AdjustBillViewModel> open(int number, LoggedInInfo user) {
        Integer invoiceNumber = claims.invoiceNumberForClaim(number);
        Billing invoice = invoiceNumber == null ? null : invoices.find(invoiceNumber.intValue());
        if (invoice == null) {
            return Optional.empty();
        }
        PatientRecordAccess.require(rights, user, String.valueOf(invoice.getDemographicNo()), "_billing", "w");
        Billingmaster claim = claims.findClaim(number);
        if (claim == null) {
            return Optional.empty();
        }
        String claimNumber = Integer.toString(number);
        BillTransactionsViewModel transactions = billTransactions.forBillMasterNo(claimNumber, user);
        BillTypeFragmentViewModel billTypeFragment = BillTypeFragmentViewModel.from(
                statusTypes, claim.getBillingstatus(), STATUS_CODES);
        return Optional.of(new AdjustBillViewModel(claim, invoice,
                new MSPBillingNote(notes).getNote(claimNumber), new BillingNote(notes, claims).getNote(claimNumber),
                transactions, billTypeFragment));
    }

    /**
     * Assembles all display fields for {@code adjustBill.jsp} from an already-authorized {@link AdjustBillViewModel}.
     *
     * @param adjust       AdjustBillViewModel authorized claim and invoice model
     * @param providerBean Properties optional session provider-name lookup map
     * @return AdjustBillPageViewModel immutable display model for the JSP
     */
    @Transactional(readOnly = true)
    public AdjustBillPageViewModel details(AdjustBillViewModel adjust, Properties providerBean) {
        Billingmaster claim = adjust.claim();
        Billing invoice = adjust.invoice();
        String billingMasterNo = String.valueOf(claim.getBillingmasterNo());
        String invoiceNo = String.valueOf(claim.getBillingNo());
        Properties allFields = MSPReconcile.claimFields(claim);
        String billRegion = CarlosProperties.getInstance().getProperty("billRegion", "BC");

        if (allFields == null) {
            return missingRecord(billingMasterNo, invoiceNo, billRegion);
        }

        MSPReconcile msp = new MSPReconcile();
        List<String> rejectionRecords = new ArrayList<>();
        rejectionRecords.addAll(msp.getAllC12Records(billingMasterNo));
        rejectionRecords.addAll(msp.getAllS00Records(billingMasterNo));

        String billType = StringUtils.noNull(allFields.getProperty("billingstatus"));
        String invoiceBillingType = StringUtils.noNull(invoice.getBillingtype());
        String billTypeKey = "";
        // The status list calls every waiting claim "Bill MSP" and has no text for the ICBC claims that are not sent.
        if (MSPReconcile.ICBCUNSENT.equals(billType)) {
            billTypeKey = "billing.billingCorrection.msgIcbcUnsent";
        } else if (MSPReconcile.NOTSUBMITTED.equals(billType) && MSPReconcile.BILLTYPE_ICBC.equals(invoiceBillingType)) {
            billTypeKey = "billing.billingCorrection.msgIcbcNotSubmitted";
        } else if (MSPReconcile.NOTSUBMITTED.equals(billType) && MSPReconcile.BILLTYPE_WCB.equals(invoiceBillingType)) {
            billTypeKey = "billing.billingCorrection.msgWcbNotSubmitted";
        }

        String demoNo = String.valueOf(invoice.getDemographicNo());
        String demoName = "";
        String demoSex = "";
        String hcSex = "";
        String demoDob = "";
        String demoAddress = "";
        String demoCity = "";
        String demoProvince = "";
        String demoPostal = "";
        String hcType = "";
        Demographic patient = demographics.getDemographic(demoNo);
        if (patient != null) {
            demoName = StringUtils.noNull(patient.getFormattedName());
            demoSex = StringUtils.noNull(patient.getSex());
            demoAddress = StringUtils.noNull(patient.getAddress());
            demoCity = StringUtils.noNull(patient.getCity());
            demoProvince = StringUtils.noNull(patient.getProvince());
            demoPostal = StringUtils.noNull(patient.getPostal());
            // A patient with no date of birth on record shows none; this failed with HTTP 500 before.
            demoDob = StringUtils.noNull(MyDateFormat.getStandardDateOrEmpty(
                    patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth()));
            hcType = StringUtils.noNull(TeleplanClaimFields.billedCardType(patient.getHcType(), patient.getHin(), claim));
            if ("M".equals(demoSex)) {
                hcSex = "1";
            } else if ("F".equals(demoSex)) {
                hcSex = "2";
            }
        }

        String healthDisplay = !TeleplanClaimFields.namesOtherInsurer(hcType, billRegion)
                ? StringUtils.noNull(allFields.getProperty("phn", ""))
                : StringUtils.noNull(allFields.getProperty("oinRegistrationNo", ""));

        Map<String, String> fields = new LinkedHashMap<>();
        for (String name : allFields.stringPropertyNames()) {
            fields.put(name, StringUtils.noNull(allFields.getProperty(name, "")));
        }

        String providerNo = StringUtils.noNull(invoice.getProviderNo());
        String creator = StringUtils.noNull(invoice.getCreator());
        String creatorName = providerBean != null ? providerBean.getProperty(creator, creator) : creator;

        List<OptionItem> physicians = physicianOptions(providerNo);

        BillingFormData billForm = new BillingFormData();
        String serviceLocation = StringUtils.noNull(allFields.getProperty("serviceLocation"));
        List<OptionItem> visitTypes = new ArrayList<>();
        for (BillingFormData.BillingVisit visit : billForm.getVisitType(billRegion)) {
            visitTypes.add(new OptionItem(
                    StringUtils.noNull(visit.getVisitType()),
                    StringUtils.noNull(visit.getDisplayName()),
                    serviceLocation.equals(visit.getVisitType())));
        }

        String billingCode = allFields.getProperty("billingCode");
        BillingCodeData codeData = new BillingCodeData();
        BillingService billService = codeData.feeOfBill(
                billingCode, MSPReconcile.BILLTYPE_PRI.equals(invoiceBillingType), claim.getServiceDateAsDate());
        String billValue = "0.00";
        boolean gstFlag = false;
        if (billService != null) {
            billValue = billService.getValue() != null ? billService.getValue() : "0.00";
            gstFlag = billService.getGstFlag();
        }
        BigDecimal gstBd = gstSettings.getCurrentPercent();
        String gstPercent = gstBd == null ? "" : gstBd.toPlainString();
        String gstNumeric = gstPercent.isEmpty() ? "0" : gstPercent;
        String gstDisplay = "+ " + gstPercent + "% GST";
        String gstTotal = StringUtils.noNull(allFields.getProperty("gst", "0.00"));

        String refCd1 = normalizeReferralFlag(allFields.getProperty("referralFlag1"));
        String refCd2 = normalizeReferralFlag(allFields.getProperty("referralFlag2"));
        String dependentNum = StringUtils.noNull(allFields.getProperty("dependentNum"));
        String afterHour = StringUtils.noNull(allFields.getProperty("afterHour"));
        String mvaClaimCode = StringUtils.noNull(allFields.getProperty("mvaClaimCode"));
        String paymentMode = StringUtils.noNull(allFields.getProperty("paymentMode"));
        String submissionCode = StringUtils.noNull(allFields.getProperty("submissionCode"));
        String correspondenceCode = StringUtils.noNull(allFields.getProperty("correspondenceCode"));
        String oinInsurerCode = StringUtils.noNull(allFields.getProperty("oinInsurerCode"));

        GregorianCalendar now = new GregorianCalendar();
        return new AdjustBillPageViewModel(
                true,
                billingMasterNo,
                invoiceNo,
                StringUtils.noNull(MyDateFormat.getMyStandardDate(invoice.getUpdateDate())),
                creatorName,
                List.copyOf(rejectionRecords),
                billTypeKey,
                billType,
                "A".equals(billType) || "P".equals(billType),
                invoiceBillingType,
                "S".equals(billType),
                "Pri".equals(invoiceBillingType),
                "WCB".equals(invoiceBillingType),
                String.valueOf(claim.getWcbId()),
                demoNo,
                demoName,
                demoSex,
                hcSex,
                demoDob,
                demoAddress,
                demoCity,
                demoProvince,
                demoPostal,
                hcType,
                healthDisplay,
                Map.copyOf(fields),
                providerNo,
                StringUtils.noNull(MyDateFormat.getMyStandardDate(invoice.getVisitDate())),
                serviceLocation,
                now.get(Calendar.YEAR),
                now.get(Calendar.MONTH) + 1,
                physicians,
                List.copyOf(visitTypes),
                List.of(option("00", "00", dependentNum), option("66", "66", dependentNum)),
                List.of(
                        option("0", "NO", afterHour),
                        option("E", "Evening Call", afterHour),
                        option("N", "Night Call", afterHour),
                        option("W", "Weekend Call", afterHour)),
                List.of(option("N", "No", mvaClaimCode), option("Y", "Yes", mvaClaimCode)),
                referralOptions(refCd1),
                referralOptions(refCd2),
                List.of(
                        option("0", "Fee For Service", paymentMode),
                        option("E", "Alternate Funding", paymentMode)),
                List.of(
                        option("0", "0|Normal Submission", submissionCode),
                        option("D", "D|Duplicate", submissionCode),
                        option("E", "E|Debit Request", submissionCode),
                        option("I", "I|ICBC Claim", submissionCode),
                        option("W", "W|Claim not accepted by WCB", submissionCode),
                        option("C", "C|Subscriber Coverage Problem", submissionCode),
                        option("R", "R|Resubmit Claim", submissionCode),
                        option("A", "A|Pre-approved claim", submissionCode),
                        option("X", "X|Resubmitting refused or part paid", submissionCode)),
                List.of(
                        option("0", "None", correspondenceCode),
                        option("C", "Paper Note", correspondenceCode),
                        option("N", "Elec Note", correspondenceCode),
                        option("B", "Both", correspondenceCode)),
                List.of(
                        new OptionItem("", "None", "0".equals(oinInsurerCode)),
                        option("IN", "Institutional Claim", oinInsurerCode),
                        option("PP", "Pay Patient", oinInsurerCode),
                        option("WC", "WCB", oinInsurerCode)),
                StringUtils.noNull(billForm.getServiceDesc(billingCode, billRegion)),
                billValue,
                gstFlag,
                gstNumeric,
                gstDisplay,
                gstTotal,
                StringUtils.noNull(billForm.getDiagDesc(allFields.getProperty("dxCode1"), billRegion)),
                StringUtils.noNull(billForm.getDiagDesc(allFields.getProperty("dxCode2"), billRegion)),
                StringUtils.noNull(billForm.getDiagDesc(allFields.getProperty("dxCode3"), billRegion)),
                StringUtils.noNull(adjust.correspondenceNote()),
                StringUtils.noNull(adjust.messageNote()),
                billRegion);
    }

    private List<OptionItem> physicianOptions(String currentProviderNo) {
        List<Provider> candidates = new ArrayList<>();
        List<Provider> active = providers.getActiveProviders();
        if (active != null) {
            candidates.addAll(active);
        }
        boolean listed = false;
        for (Provider candidate : candidates) {
            if (currentProviderNo.equals(candidate.getProviderNo())) {
                listed = true;
                break;
            }
        }
        if (!listed && !currentProviderNo.isEmpty()) {
            Provider stored = providers.getProvider(currentProviderNo);
            if (stored != null) {
                candidates.add(stored);
            }
        }
        List<OptionItem> options = new ArrayList<>();
        for (Provider provider : candidates) {
            String providerNo = StringUtils.noNull(provider.getProviderNo());
            boolean isCurrent = currentProviderNo.equals(providerNo);
            if (isCurrent || (provider.getOhipNo() != null && !provider.getOhipNo().isEmpty())) {
                String label = providerNo + " | " + StringUtils.noNull(provider.getLastName())
                        + ", " + StringUtils.noNull(provider.getFirstName());
                options.add(new OptionItem(providerNo, label, isCurrent));
            }
        }
        return List.copyOf(options);
    }

    private static String normalizeReferralFlag(String flag) {
        return (flag == null || "null".equals(flag)) ? "0" : flag;
    }

    private static List<OptionItem> referralOptions(String selected) {
        return List.of(
                option("0", "None", selected),
                option("T", "TO", selected),
                option("B", "BY", selected));
    }

    private static OptionItem option(String code, String label, String selected) {
        return new OptionItem(code, label, code.equals(selected));
    }

    private static AdjustBillPageViewModel missingRecord(String billingMasterNo, String invoiceNo, String billRegion) {
        GregorianCalendar now = new GregorianCalendar();
        return new AdjustBillPageViewModel(
                false, billingMasterNo, invoiceNo, "", "", List.of(), "", "", false, "", false, false, false, "",
                "", "", "", "", "", "", "", "", "", "", "", Map.of(), "", "", "",
                now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), List.of(), List.of(),
                "", "0.00", false, "0", "", "0.00", "", "", "", "", "", billRegion);
    }
}
