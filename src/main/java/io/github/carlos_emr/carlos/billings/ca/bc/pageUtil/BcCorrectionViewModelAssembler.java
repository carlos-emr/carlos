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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Modifications by CARLOS Contributors, 2026: derived from billingCorrection.jsp and billingDataRetrieve.jspf.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.SxmlMisc;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billing.CA.model.BillingDetail;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.ClinicLocation;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Assembles {@link BcCorrectionViewModel} for {@code billing/CA/BC/billingCorrection.jsp},
 * replacing the scriptlets formerly in {@code billingCorrection.jsp} and
 * {@code billingDataRetrieve.jspf}.
 *
 * @since 2027-01-01
 */
@Service
public class BcCorrectionViewModelAssembler {

    private static final int MIN_SERVICE_ROWS = 5;

    private final BillingDao billingDao;
    private final DemographicDao demographicDao;
    private final BillingDetailDao billingDetailDao;
    private final ClinicLocationDao clinicLocationDao;
    private final ProviderDao providerDao;

    /**
     * Constructs the assembler with its required DAOs.
     *
     * @param billingDao        BillingDao for invoice header lookup
     * @param demographicDao    DemographicDao for patient lookup
     * @param billingDetailDao  BillingDetailDao for invoice line lookup
     * @param clinicLocationDao ClinicLocationDao for visit location options
     * @param providerDao       ProviderDao for billable provider options
     */
    public BcCorrectionViewModelAssembler(
            BillingDao billingDao,
            DemographicDao demographicDao,
            BillingDetailDao billingDetailDao,
            ClinicLocationDao clinicLocationDao,
            ProviderDao providerDao) {
        this.billingDao = Objects.requireNonNull(billingDao);
        this.demographicDao = Objects.requireNonNull(demographicDao);
        this.billingDetailDao = Objects.requireNonNull(billingDetailDao);
        this.clinicLocationDao = Objects.requireNonNull(clinicLocationDao);
        this.providerDao = Objects.requireNonNull(providerDao);
    }

    /**
     * Builds the view model for the correction entry screen.
     *
     * @param invoiceNo   Integer parsed invoice number, or null when no valid number was entered
     * @param loadInvoice boolean true only after authorization succeeded for an existing invoice
     * @return BcCorrectionViewModel containing invoice, patient, lines, and lookup options
     */
    @Transactional(readOnly = true)
    public BcCorrectionViewModel assemble(Integer invoiceNo, boolean loadInvoice) {
        String billNo = invoiceNo == null ? "" : String.valueOf(invoiceNo);
        String updateDate = "";
        String demoNo = "";
        String demoName = "";
        String demoAddress = "";
        String demoCity = "";
        String demoProvince = "";
        String demoPostal = "";
        String demoDob = "";
        String demoSex = "";
        String hin = "";
        String location = "";
        String billDate = "";
        String provider = "";
        String billType = "";
        String visitDate = "";
        String visitType = "";
        String hcType = "";
        String hcSex = "";
        String referralDoctorOhip = "";
        String referralDoctor = "";
        String manualReview = "";
        String specialty = "";
        String referralStatus = "";
        String rosterStatus = "";
        String diagCode = "";

        List<BcCorrectionViewModel.ServiceLineRow> existingLines = new ArrayList<>();

        if (loadInvoice && invoiceNo != null) {
            Billing billing = billingDao.find(invoiceNo);
            if (billing != null) {
                demoNo = String.valueOf(billing.getDemographicNo());
                demoName = Objects.toString(billing.getDemographicName(), "");
                updateDate = Objects.toString(ConversionUtils.toDateString(billing.getUpdateDate()), "");
                location = Objects.toString(billing.getClinicRefCode(), "");
                billDate = Objects.toString(ConversionUtils.toDateString(billing.getBillingDate()), "");
                // The page compares these with its options; a bill saved without them shows none selected.
                billType = billing.getStatus() == null ? "" : billing.getStatus();
                provider = Objects.toString(billing.getProviderNo(), "");
                visitDate = Objects.toString(ConversionUtils.toDateString(billing.getVisitDate()), "");
                visitType = billing.getVisitType() == null ? "" : billing.getVisitType();
                String content = billing.getContent();
                referralStatus = Objects.toString(SxmlMisc.getXmlContent(content, "<xml_referral>", "</xml_referral>"), "");
                manualReview = Objects.toString(SxmlMisc.getXmlContent(content, "<mreview>", "</mreview>"), "");
                specialty = Objects.toString(SxmlMisc.getXmlContent(content, "<specialty>", "</specialty>"), "");
            }

            Demographic demographic = demographicDao.getDemographic(demoNo);
            if (demographic != null) {
                demoSex = Objects.toString(demographic.getSex(), "");
                demoAddress = Objects.toString(demographic.getAddress(), "");
                demoCity = Objects.toString(demographic.getCity(), "");
                demoProvince = Objects.toString(demographic.getProvince(), "");
                demoPostal = Objects.toString(demographic.getPostal(), "");
                // A patient with no date of birth on record shows none instead of failing with HTTP 500.
                demoDob = Objects.toString(MyDateFormat.getStandardDateOrEmpty(
                        demographic.getYearOfBirth(),
                        demographic.getMonthOfBirth(),
                        demographic.getDateOfBirth()), "");
                hin = Objects.toString(TeleplanClaimFields.patientNumber(demographic, "BC"), "");
                if (demographic.getFamilyDoctor() == null) {
                    referralDoctor = "N/A";
                    referralDoctorOhip = "000000";
                } else {
                    referralDoctor = Objects.toString(SxmlMisc.getXmlContent(demographic.getFamilyDoctor(), "rd"), "");
                    referralDoctorOhip = Objects.toString(SxmlMisc.getXmlContent(demographic.getFamilyDoctor(), "rdohip"), "");
                }
                hcType = demographic.getHcType() == null ? "ON" : demographic.getHcType();
                if ("M".equals(demoSex)) {
                    hcSex = "1";
                } else if ("F".equals(demoSex)) {
                    hcSex = "2";
                }
                rosterStatus = Objects.toString(demographic.getRosterStatus(), "");
            }

            List<BillingDetail> details = billingDetailDao.findByBillingNo(invoiceNo);
            if (details != null) {
                int rowCount = 0;
                for (BillingDetail detail : details) {
                    if (detail == null || "D".equals(detail.getStatus())) {
                        continue;
                    }
                    rowCount++;
                    diagCode = Objects.toString(detail.getDiagnosticCode(), "");
                    existingLines.add(new BcCorrectionViewModel.ServiceLineRow(
                            rowCount,
                            rowCount - 1,
                            Objects.toString(detail.getServiceCode(), ""),
                            Objects.toString(detail.getServiceDesc(), ""),
                            Objects.toString(detail.getBillingUnit(), ""),
                            formatCents(detail.getBillingAmount())));
                }
            }
        }

        List<Integer> blankLineIndices = new ArrayList<>();
        for (int i = existingLines.size(); i < MIN_SERVICE_ROWS; i++) {
            blankLineIndices.add(i);
        }

        List<BcCorrectionViewModel.LocationOption> clinicLocations = new ArrayList<>();
        List<ClinicLocation> storedLocations = clinicLocationDao.findByClinicNo(1);
        if (storedLocations != null) {
            for (ClinicLocation loc : storedLocations) {
                if (loc != null) {
                    clinicLocations.add(new BcCorrectionViewModel.LocationOption(
                            Objects.toString(loc.getClinicLocationNo(), ""),
                            Objects.toString(loc.getClinicLocationName(), "")));
                }
            }
        }

        List<BcCorrectionViewModel.ProviderOption> providers = new ArrayList<>();
        List<Provider> activeProviders = providerDao.getActiveProviders();
        if (activeProviders != null) {
            for (Provider active : activeProviders) {
                if (active != null && active.getOhipNo() != null && !active.getOhipNo().isEmpty()) {
                    providers.add(new BcCorrectionViewModel.ProviderOption(
                            Objects.toString(active.getProviderNo(), ""),
                            Objects.toString(active.getLastName(), ""),
                            Objects.toString(active.getFirstName(), "")));
                }
            }
        }

        GregorianCalendar now = new GregorianCalendar();
        return new BcCorrectionViewModel(
                billNo,
                updateDate,
                demoName,
                hin,
                demoSex,
                hcSex,
                demoDob,
                demoAddress,
                demoCity,
                demoProvince,
                demoPostal,
                referralDoctor,
                referralDoctorOhip,
                specialty,
                hcType,
                manualReview,
                referralStatus,
                rosterStatus,
                billType,
                billDate,
                location,
                provider,
                visitType,
                visitDate,
                diagCode,
                now.get(Calendar.YEAR),
                now.get(Calendar.MONTH) + 1,
                clinicLocations,
                providers,
                existingLines,
                blankLineIndices);
    }

    /**
     * Converts a cent-string such as {@code "1250"} to {@code "12.50"} without throwing on short input.
     *
     * @param cents String raw billing amount in cents
     * @return String decimal amount with two fractional digits
     */
    static String formatCents(String cents) {
        if (cents == null || cents.isEmpty()) {
            return "";
        }
        if (cents.length() == 1) {
            return "0.0" + cents;
        }
        if (cents.length() == 2) {
            return "0." + cents;
        }
        return cents.substring(0, cents.length() - 2) + "." + cents.substring(cents.length() - 2);
    }
}
