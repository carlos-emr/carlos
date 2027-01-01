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
 * Modifications by CARLOS Contributors, 2026: derived from billingCorrectionValid.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.BillingBean;
import io.github.carlos_emr.BillingDataBean;
import io.github.carlos_emr.BillingItemBean;
import io.github.carlos_emr.BillingPatientDataBean;
import io.github.carlos_emr.carlos.billings.ca.bc.service.BcFeeResolver;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Validates posted BC billing correction fields, calculates service line totals and premiums
 * for the fee schedule effective on the service day, and builds a
 * {@link BcCorrectionStaging.StagedCorrection}.
 *
 * @since 2027-01-01
 */
@Service
public class BcCorrectionValidationService {

    private static final Set<String> PREMIUM_BASE_CODES = Set.of(
            "P009A", "P006A", "P011A", "P018A", "P038A", "P020A", "P041A");

    private static final Pattern XML_PARAM_NAME = Pattern.compile("^xml_[A-Za-z0-9_]+$");

    private final BillingServiceDao billingServiceDao;

    /**
     * Constructs the service backed by the BC billing fee schedule DAO.
     *
     * @param billingServiceDao BillingServiceDao for looking up fee values effective on the service day
     */
    public BcCorrectionValidationService(BillingServiceDao billingServiceDao) {
        this.billingServiceDao = Objects.requireNonNull(billingServiceDao);
    }

    /**
     * Computes totals and constructs the staged correction payload from the posted correction form.
     *
     * @param parameters  Map of request parameter names to submitted value arrays
     * @param privateBill boolean true when the stored bill is a private bill
     * @param rowState    String digest of the stored invoice row when correction began
     * @return BcCorrectionStaging.StagedCorrection ready to be staged under a window-scoped key
     */
    @Transactional(readOnly = true)
    public BcCorrectionStaging.StagedCorrection validate(
            Map<String, String[]> parameters,
            boolean privateBill,
            String rowState) {
        String rDoctor = param(parameters, "rd");
        String rosterStatus = param(parameters, "roster") == null ? "" : param(parameters, "roster");
        String mReview = param(parameters, "m_review") == null ? "" : "checked";
        String rDoctorOhip = param(parameters, "rdohip");
        String rStatus = param(parameters, "referral") == null ? "" : "checked";
        String hcType = param(parameters, "hc_type");
        String hcSex = param(parameters, "hc_sex");
        String specialty = param(parameters, "specialty");

        StringBuilder content = new StringBuilder();
        content.append("<rdohip>").append(SafeEncode.forXmlContent(rDoctorOhip)).append("</rdohip>")
                .append("<rd>").append(SafeEncode.forXmlContent(rDoctor)).append("</rd>")
                .append("<xml_referral>").append(SafeEncode.forXmlContent(rStatus)).append("</xml_referral>")
                .append("<mreview>").append(SafeEncode.forXmlContent(mReview)).append("</mreview>")
                .append("<hctype>").append(SafeEncode.forXmlContent(hcType)).append("</hctype>")
                .append("<demosex>").append(SafeEncode.forXmlContent(hcSex)).append("</demosex>")
                .append("<specialty>").append(SafeEncode.forXmlContent(specialty)).append("</specialty>")
                .append("<xml_roster>").append(SafeEncode.forXmlContent(rosterStatus)).append("</xml_roster>");

        String diagCode = resolveDiagnosticCode(param(parameters, "xml_diagnostic_detail"));

        for (String name : parameters.keySet()) {
            if (name != null && XML_PARAM_NAME.matcher(name).matches()) {
                content.append('<').append(name).append('>')
                        .append(SafeEncode.forXmlContent(param(parameters, name)))
                        .append("</").append(name).append('>');
            }
        }

        BigDecimal billingUnit = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal percentPremium = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal bigTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal pValue1 = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

        String pValue = "";
        String eCode = "";
        String eDesc = "";
        String ePerc = "";
        String eUnit = "";
        String xCode = "";
        String xDesc = "";
        String xPerc = "";
        String xUnit = "";
        boolean eFlag = false;
        boolean xFlag = false;

        BillingBean billing = new BillingBean();
        LocalDate serviceDay = BcFeeResolver.dayOf(param(parameters, "xml_appointment_date"));
        BcFeeResolver feeResolver = new BcFeeResolver(billingServiceDao);

        for (String tempBill : parameters.keySet()) {
            if (tempBill == null || !tempBill.startsWith("servicecode")) {
                continue;
            }
            String suffix = tempBill.substring(11);
            String billUnit = param(parameters, "billingunit" + suffix);
            String billingAmount = param(parameters, "billingamount" + suffix);
            String requestedCode = param(parameters, tempBill);

            Optional<BillingService> resolved = feeResolver.feeOfBill(requestedCode, privateBill, serviceDay)
                    // The database also matches codes written in lower case.
                    .filter(fee -> requestedCode != null && fee.getServiceCode().endsWith(requestedCode));
            if (resolved.isEmpty()) {
                continue;
            }

            BillingService fee = resolved.get();
            String scode = requestedCode;
            String desc = fee.getDescription();
            String value = (billingAmount == null || billingAmount.isEmpty()) ? fee.getValue() : billingAmount;
            String percentage = fee.getPercentage();

            BigDecimal unitAmount = BigDecimal.valueOf(Double.parseDouble(value)).setScale(2, RoundingMode.HALF_UP);
            billingUnit = BigDecimal.valueOf(Double.parseDouble(billUnit)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineAmount = billingUnit.multiply(unitAmount).setScale(2, RoundingMode.HALF_UP);

            if (PREMIUM_BASE_CODES.contains(scode)) {
                pValue1 = pValue1.add(lineAmount);
                pValue = pValue1.toString();
                if (!eCode.isEmpty()) {
                    eFlag = true;
                }
            }

            if (".00".equals(value)) {
                if ("E411A".equals(scode)) {
                    eCode = scode;
                    eDesc = desc;
                    ePerc = percentage;
                    eUnit = billUnit;
                    eFlag = true;
                } else {
                    xCode = scode;
                    xDesc = desc;
                    xPerc = percentage;
                    xUnit = billUnit;
                    xFlag = true;
                }
            } else {
                bigTotal = bigTotal.add(lineAmount);
                billing.addBillingItem(item(scode, desc, toCents(lineAmount), percentage, diagCode, billUnit));
            }
        }

        if (eFlag && !pValue.isEmpty() && ePerc != null && !ePerc.isEmpty()) {
            BigDecimal ecodeUnit = BigDecimal.valueOf(Double.parseDouble(pValue)).setScale(2, RoundingMode.HALF_UP);
            BigDecimal percent = new BigDecimal(ePerc).setScale(4, RoundingMode.HALF_UP);
            percentPremium = ecodeUnit.multiply(percent).setScale(2, RoundingMode.HALF_UP);
            bigTotal = bigTotal.add(percentPremium);
            billing.addBillingItem(item(eCode, eDesc, toCents(percentPremium), ePerc, diagCode, eUnit));
        }

        if (xFlag && !pValue.isEmpty() && xPerc != null && !xPerc.isEmpty()) {
            BigDecimal xcodeUnit = BigDecimal.valueOf(Double.parseDouble(pValue)).setScale(4, RoundingMode.HALF_UP);
            bigTotal = bigTotal.subtract(percentPremium);
            BigDecimal xpercent = new BigDecimal(xPerc).setScale(4, RoundingMode.HALF_UP);
            BigDecimal xpercentPremium = xpercent.multiply(xcodeUnit).setScale(2, RoundingMode.HALF_UP);
            xpercentPremium = billingUnit.multiply(xpercentPremium).setScale(2, RoundingMode.HALF_UP);
            bigTotal = bigTotal.add(percentPremium).add(xpercentPremium);
            billing.addBillingItem(item(xCode, xDesc, toCents(xpercentPremium), xPerc, diagCode, xUnit));
        }

        BillingDataBean billingDataBean = new BillingDataBean();
        billingDataBean.setContent(content.toString());
        billingDataBean.setBilling_no(param(parameters, "xml_billing_no"));
        billingDataBean.setHin(param(parameters, "hin"));
        billingDataBean.setDob(param(parameters, "dob"));
        billingDataBean.setVisittype(param(parameters, "visittype"));
        billingDataBean.setVisitdate(param(parameters, "xml_vdate"));
        billingDataBean.setStatus(param(parameters, "status"));
        billingDataBean.setClinic_ref_code(param(parameters, "clinic_ref_code"));
        billingDataBean.setProviderNo(param(parameters, "provider_no"));
        billingDataBean.setBilling_date(param(parameters, "xml_appointment_date"));
        billingDataBean.setUpdate_date(param(parameters, "update_date"));
        billingDataBean.setTotal(toCents(bigTotal));

        BillingPatientDataBean billingPatientDataBean = new BillingPatientDataBean();
        billingPatientDataBean.setDemoname(param(parameters, "demo_name"));
        billingPatientDataBean.setAddress(param(parameters, "demo_address"));
        billingPatientDataBean.setProvince(param(parameters, "demo_province"));
        billingPatientDataBean.setCity(param(parameters, "demo_city"));
        billingPatientDataBean.setPostal(param(parameters, "demo_postal"));
        billingPatientDataBean.setSex(param(parameters, "demo_sex"));

        return new BcCorrectionStaging.StagedCorrection(billing, billingDataBean, billingPatientDataBean, rowState);
    }

    private static BillingItemBean item(String code, String desc, String serviceValue, String percentage,
                                        String diagCode, String quantity) {
        BillingItemBean billingItem = new BillingItemBean();
        billingItem.setService_code(code);
        billingItem.setDesc(desc);
        billingItem.setService_value(serviceValue);
        billingItem.setPercentage(percentage);
        billingItem.setDiag_code(diagCode);
        billingItem.setQuantity(quantity);
        return billingItem;
    }

    private static String resolveDiagnosticCode(String diagnosticCode) {
        if (diagnosticCode == null || diagnosticCode.isEmpty() || diagnosticCode.length() < 3) {
            return "000";
        }
        String candidate = diagnosticCode.substring(0, 3);
        StringBuilder numeric = new StringBuilder();
        for (int i = 0; i < candidate.length(); i++) {
            char ch = candidate.charAt(i);
            if (ch >= '0' && ch <= '9') {
                numeric.append(ch);
            }
        }
        return numeric.length() < 3 ? "000" : candidate;
    }

    private static String toCents(BigDecimal amount) {
        String text = amount.setScale(2, RoundingMode.HALF_UP).toString();
        int dot = text.indexOf('.');
        return dot < 0 ? text : text.substring(0, dot) + text.substring(dot + 1);
    }

    private static String param(Map<String, String[]> parameters, String name) {
        String[] values = parameters.get(name);
        return (values == null || values.length == 0) ? null : values[0];
    }
}
