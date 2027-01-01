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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

/*
 * Created on Apr 3, 2004
 */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.util.LegacyReadResult;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

public class CheckBillingData {

    private final BillingServiceDao billingServiceDao;

    /**
     * Creates a validator that uses the standard BC service locations when checking P40.
     */
    public CheckBillingData() {
        this(null);
    }

    /**
     * Creates a validator backed by the supplied billing service DAO.
     *
     * @param billingServiceDao BillingServiceDao used to load clinic visit types for P40 validation
     */
    public CheckBillingData(BillingServiceDao billingServiceDao) {
        this.billingServiceDao = billingServiceDao;
    }

    // check batchHeader VS1
    public String checkVS1(String recordCode, String dataCentreNum,
                           String dataCentreSeq, String vendorMSPDCNum, String softName,
                           String softVer, String softInsDate, String vendorName,
                           String vendorContact, String vendorConName, String filler) {
        String ret = checkVS1DataCenterNum(dataCentreNum);
        ret = printWarningMsg(ret);
        return ret;
    }

    public String checkVS1DataCenterNum(String dataCenterNum) {
        String ret = checkLength(dataCenterNum, 5,
                "VS1:P02 Data Centre Number Wrong! ");
        return ret;
    }

    public String checkLength(String str, int len, String msg) {
        String ret = "";
        if (str == null || str.length() != len) ret = msg;
        return ret;
    }

    public String checkVS1DataCenterSeq(String dataCenterSeq) {
        String ret = checkLength(dataCenterSeq, 7,
                "VS1:P03 Data Centre Sequence Wrong! ");
        return ret;
    }

    public String checkVS1VendorsMSPDCNum(String vendorNum) {
        String ret = checkLength(vendorNum, 5,
                "VS1:P04 Vendors MSP DC Num Wrong! ");
        return ret;
    }

    public String printWarningMsg(String m) {
        String ret = "<tr bgcolor='orange'><td colspan='11'>" + SafeEncode.forHtmlContent(m)
                + "</td></tr>";
        return ret;
    }

    public String printErrorMsg(String billingNo, String m) {
        String billingNoForJsUrl = SafeEncode.forJavaScriptAttribute(SafeEncode.forUriComponent(billingNo));
        String ret = "<tr bgcolor='red'><td colspan='11'>"
                + "<a href='#' onClick=\"openBrWindow('reprocessBill?billingmaster_no="
                + billingNoForJsUrl
                + "','','resizable=yes, scrollbars=yes, top=0, left=0, width=900, height=600'); return false;\">"
                + SafeEncode.forHtmlContent(m) + "</a>" + "</td></tr>";
        return ret;
    }

    public String checkMSPPHN(String m, String ins) {
        String ret = "C02:P14 MSP PHN Wrong! ";
        if (m != null && (m.length() == 9 || m.length() == 10)) {
            if (m.length() == 10) {
                if (checkPHN(m)) ret = "";
            } else if (m.length() == 9) {
                if (checkOldPHN(m)) ret = "";
            }
        }
        // Other insurers use P102. The form saves ten zeros and the formatter pads an empty P14.
        if (ins != null && !ins.isBlank() && ("".equals(m) || "0000000000".equals(m))) {
            ret = "";
        }
        return ret;
    }

    public boolean checkOldPHN(String m) {
        boolean ret = false;
        if (m.matches("\\d+")) {
            int sumA = 0;
            int sumB = 0;
            int temp = 0;

            // calculate weight result
            for (int i = 0; i < m.length() - 1; i++) {
                if (i % 2 == 0) {
                    sumA += Integer.parseInt("" + m.charAt(i));
                } else {
                    temp = Integer.parseInt("" + m.charAt(i)) * 2;
                    temp = temp > 9 ? (temp / 10 + (temp - 10)) : temp;
                    sumB += temp;
                }
            }

            // calculate
            temp = sumA + sumB;
            temp = temp % 10;
            temp = 10 - temp;

            // compare to the check digit
            if (("" + temp).equals("" + m.charAt(8))) ret = true;
        }
        return ret;
    }

    public boolean checkPHN(String m) {
        boolean ret = false;
        if (m.matches("\\d+") && m.startsWith("9")) {
            int[] consWeight = {0, 2, 4, 8, 5, 10, 9, 7, 3, 0};
            int temp = 0;

            // calculate weight result
            for (int i = 0; i < m.length(); i++) {
                temp += Integer.parseInt("" + m.charAt(i)) * consWeight[i];
            }

            // calculate
            int weight = temp;
            temp = temp / 11;
            temp = temp * 11;
            temp = weight - temp;
            temp = 11 - temp;

            // compare to the check digit
            if (("" + temp).equals("" + m.charAt(9))) ret = true;
        }
        return ret;
    }

    public String checkDependentNum(String m) {
        String ret = "C02:P18 Dependent Num Wrong! ";
        if (m != null && (m.matches("00|66"))) {
            ret = "";
        }

        return ret;
    }

    public String checkSrvUnits(String m) {
        try {
            TeleplanClaimFields.roundedClaimUnits(m);
            return "";
        } catch (IllegalArgumentException invalid) {
            return "C02:P20 Billed Srv Units Wrong! ";
        }
    }

    public String checkAfterHourIndicator(String m) {
        return m != null && m.matches("[0ENW ]?") ? "" : "C02:P24 After Hours Service Indicator Wrong! ";
    }

    public String checkFeeCode(String m) {
        String ret = "C02:P26 Billed Fee Code Wrong! ";
        if (m != null) ret = "";
        return ret;
    }

    public String checkBilledAmount(String m) {
        try {
            TeleplanClaimFields.claimAmount(m);
            return "";
        } catch (IllegalArgumentException invalid) {
            return "C02:P27 Billed Amount Wrong! ";
        }
    }

    public String checkSubmissionCode(String m) {
        String ret = "C02:P34 Submission Code Wrong! ";
        if (m != null && m.matches("[0DERWCIAX]")) ret = "";
        return ret;
    }

    public String checkDxCode1(String m) {
        return m != null && m.length() <= 5 && m.matches("[A-Za-z0-9]{3,5} *")
                ? "" : "C02:P36 Diagnostic Code 1 Wrong! ";
    }

    public String checkSrvLocation(String m) {
        String ret = "C02:P40 Service Location CD Wrong! ";
        String pattern = "ROCHIEPDSZ";
        if (billingServiceDao != null) {
            List<String> rows = LegacyReadResult.listOrNull(billingServiceDao::findVisitTypes);
            if (rows != null) pattern = String.join("", rows);
        }
        if (m != null && m.matches("[" + pattern + "]")) {
            ret = "";
        }
        return ret;
    }


    public String checkReferral(String m1, String m2, String m3) {
        String ret = "C02:[P41P42|P44P46] " + m3 + " Wrong! ";
        if (m1 != null) {
            if ((m1.equals("") && m2.equals("")) || (m1.matches("0") && (m2.matches("0{5}") || m2.equals(""))) || (m1.matches("[BT]") && m2.matches("\\w+"))) {
                ret = "";
            }
        }
        return ret;
    }

    public String checkBirthDate(String m) {
        String ret = "C02:P52 Birth Date Wrong! ";
        if (m != null
                && (m.equals("") || m
                .matches("0{8}|[12][90][0-9][0-9][01][0-9][0-3][0-9]"))) {
            ret = "";
        }
        return ret;
    }

    public String checkOfficeFolioNum(String m) {
        return m != null && m.matches("[0-9]{1,7}") ? "" : "C02:P54 Office Folio Num Wrong! ";
    }

    public String checkCorrespondenceCode(String m) {
        String ret = "C02:P56 Correspondence Code Wrong! ";
        if (m != null && m.matches("[0CNB]")) {
            ret = "";
        }
        return ret;
    }

    public String checkMVACode(String m) {
        String ret = "C02:P60 MVA Claim Code Wrong! ";
        if (m != null && m.matches("[YN0]")) {
            ret = "";
        }
        return ret;
    }

    /** Teleplan 4.8 §§1.14.4–1.14.5 and C02 edit Y9. Zero is the unused P62 default. */
    static String checkIcbcClaimNumber(String number) {
        if (number == null || number.isBlank() || number.matches("0{1,8}")) {
            return "";
        }
        String error = "C02:P62 ICBC Claim Number Wrong! ";
        if (!number.matches("[A-Z][A-Z0-9][0-9]{6}")) {
            return error;
        }
        int remainder = 0;
        for (int i = 0; i < 7; i++) {
            char c = number.charAt(i);
            // A through I map to 1 through 9, J to 0, then the cycle repeats.
            int digit = c >= 'A' ? (c - 'A' + 1) % 10 : c - '0';
            remainder = (10 * remainder + digit) % 7;
        }
        return remainder == number.charAt(7) - '0' ? "" : error;
    }

    public String checkOinInsCode(String m) {
        String ret = "C02:P100 OIN Insurer Code Wrong! ";
        if (m != null
                && (m.equals("") || m
                .matches("AB|SK|MB|ON|NS|PE|NF|NL|NT|NB|YT|NU|IN|PP|WC"))) {
            ret = "";
        }
        return ret;
    }

    /**
     * P102 is the only number that names the patient when another insurer is billed. Pay patient and WorkSafeBC
     * claims are left out: their number is the PHN, and the writer refuses them without a valid one.
     */
    private static String checkOinRegistration(String insurer, String registration) {
        if (insurer == null || insurer.isBlank() || insurer.matches("PP|WC")
                || TeleplanClaimFields.holdsNumber(registration)) {
            return "";
        }
        return "C02:P102 OIN Registration Num Wrong! ";
    }

    public String checkOinBirthDate(String m) {
        String ret = "C02:P104 OIN Birth Date Wrong! ";
        if (m != null
                && (m.equals("") || m
                .matches("[12][90][0-9][0-9][01][0-9][0-3][0-9]"))) {
            ret = "";
        }
        return ret;
    }

    public String checkOinSexCode(String m) {
        String ret = "C02:P112 OIN Sex Code Wrong! ";
        if (m != null && (m.equals("") || m.matches("[MF]"))) {
            ret = "";
        }
        return ret;
    }

    /** Validate P14 and P18 as transmitted. Other insurers carry the identity in P102. */
    private String checkPatientFields(String phn, String dependent, String insurer) {
        if (insurer != null && !insurer.isBlank()) {
            return checkMSPPHN("0000000000", insurer) + checkDependentNum("00");
        }
        return checkMSPPHN(phn, insurer) + checkDependentNum(dependent);
    }

    public String checkC02(String billingNo, ResultSet rs2) throws SQLException {
        String ret = checkLength(rs2.getString("claimcode"), 3,
                "C02:P00 Rec Code In Wrong! "); //P00
        // 3
        ret += checkLength(rs2.getString("datacenter"), 5,
                "C02:P02 Data Center Number Wrong! "); //P02
        // 5
        // + forwardZero(logNo, 7) //P04 7
        ret += checkLength(rs2.getString("payee_no"), 5,
                "C02:P06 Payee Num Wrong! "); //P06
        // 5
        ret += checkLength(rs2.getString("practitioner_no"), 5,
                "C02:P08 Practitioner Num Wrong! "); //P08
        // 5
        ret += checkPatientFields(rs2.getString("phn"), rs2.getString("dependent_num"),
                rs2.getString("oin_insurer_code"));
        ret += checkSrvUnits(rs2.getString("billing_unit")); //P20 3 +

        /*
         * forwardZero(rs2.getString("clarification_code"), 2) //P22 2 +
         * forwardSpace(rs2.getString("anatomical_area"), 2) //P23 2 +
         */

        ret += checkAfterHourIndicator(rs2.getString("after_hour")); //P24 1 +

        // forwardZero(rs2.getString("new_program"), 2) //P25 2 +
        ret += checkFeeCode(rs2.getString("billing_code")); //P26 5 +
        ret += checkBilledAmount(rs2.getString("bill_amount")); //P27 7 +

        // forwardZero(rs2.getString("payment_mode"), 1) //P28 1 +
        ret += checkLength(rs2.getString("service_date"), 8,
                "C02:P30 Service Date Wrong! "); //P30 8 +
        // forwardZero(rs2.getString("service_to_day"), 2) //P32 2 +
        ret += checkSubmissionCode(rs2.getString("submission_code")); //P34 1 +
        // space(1) //P35 1 +
        ret += checkDxCode1(rs2.getString("dx_code1")); //P36 5 +
        /*
         * backwardSpace(rs2.getString("dx_code2"), 5) //P37 5 +
         * backwardSpace(rs2.getString("dx_code3"), 5) //P38 5 + space(15) //
         * //P39 15 +
         */

        ret += checkSrvLocation(rs2.getString("service_location")); //P40 1 +
        ret += checkReferral(rs2.getString("referral_flag1"), rs2.getString("referral_no1"), "Referral 1"); //P41 1 + P42 5 +
        ret += checkReferral(rs2.getString("referral_flag2"), rs2.getString("referral_no2"), "Referral 2"); //P44 1 + P46 5 +
        /*
         * forwardZero(rs2.getString("time_call"), 4) //P47 4 + zero(4) //P48 4 // +
         * zero(4) //P50 4 +
         */

        ret += checkBirthDate(rs2.getString("birth_date")); //P52 8 +
        ret += checkOfficeFolioNum(rs2.getString("billingmaster_no")); //P54 7
        // +
        ret += checkCorrespondenceCode(rs2.getString("correspondence_code")); //P56
        // 1 +

        ret += checkMVACode(rs2.getString("mva_claim_code")); //P60 1
        ret += checkIcbcClaimNumber(rs2.getString("icbc_claim_no"));
        /*
         * space(20) //P58 20 + forwardSpace(rs2.getString("mva_claim_code"), 1)
         * //P60 1 + forwardZero(rs2.getString("icbc_claim_no"), 8) //P62 8 +
         * forwardZero(rs2.getString("original_claim"), 20 ) //P64 20 +
         * forwardZero(rs2.getString("facility_no"), 5) //P70 5 +
         * forwardZero(rs2.getString("facility_sub_no"), 5) //P72 5 + space(58)
         * //p80 58 +
         */

        ret += checkOinInsCode(rs2.getString("oin_insurer_code")); //P100 2

        ret += checkOinRegistration(rs2.getString("oin_insurer_code"), rs2.getString("oin_registration_no")); //P102 12 +
        ret += checkOinBirthDate(rs2.getString("oin_birthdate")); //P104 8 +
        /*
         * backwardSpace(rs2.getString("oin_first_name"), 12) //P106 12 +
         * backwardSpace(rs2.getString("oin_second_name"), 1) //P108 1 +
         * backwardSpace(rs2.getString("oin_surname"), 18) //P110 18 +
         */
        ret += checkOinSexCode(rs2.getString("oin_sex_code")); //P112 1 +
        /*
         * backwardSpace(rs2.getString("oin_address"), 25) //P114 25 +
         * backwardSpace(rs2.getString("oin_address2"), 25) //P116 25 +
         * backwardSpace(rs2.getString("oin_address3"), 25) //P118 25 +
         * backwardSpace(rs2.getString("oin_address4"), 25) //P120 25 +
         * backwardSpace(rs2.getString("oin_postalcode"), 6); //P122 6
         */
        ret = printErrorMsg(billingNo, ret);
        return ret;
    }


    public String checkC02(String billingNo, Billingmaster bm) {
        StringBuilder ret = new StringBuilder();
        ret.append(checkLength(bm.getClaimcode(), 3,
                "C02:P00 Rec Code In Wrong! ")); //P00
        // 3
        ret.append(checkLength(bm.getDatacenter(), 5,
                "C02:P02 Data Center Number Wrong! ")); //P02
        // 5
        // + forwardZero(logNo, 7) //P04 7
        ret.append(checkLength(bm.getPayeeNo(), 5,
                "C02:P06 Payee Num Wrong! ")); //P06
        // 5
        ret.append(checkLength(bm.getPractitionerNo(), 5,
                "C02:P08 Practitioner Num Wrong! ")); //P08
        // 5
        ret.append(checkPatientFields(bm.getPhn(), bm.getDependentNum(), bm.getOinInsurerCode()));
        ret.append(checkSrvUnits(bm.getBillingUnit())); //P20 3 +

        /*
         * forwardZero(rs2.getString("clarification_code"), 2) //P22 2 +
         * forwardSpace(rs2.getString("anatomical_area"), 2) //P23 2 +
         */

        ret.append(checkAfterHourIndicator(bm.getAfterHour())); //P24 1 +

        // forwardZero(rs2.getString("new_program"), 2) //P25 2 +
        ret.append(checkFeeCode(bm.getBillingCode())); //P26 5 +
        ret.append(checkBilledAmount(bm.getBillAmount())); //P27 7 +

        // forwardZero(rs2.getString("payment_mode"), 1) //P28 1 +
        ret.append(checkLength(bm.getServiceDate(), 8,
                "C02:P30 Service Date Wrong! ")); //P30 8 +
        // forwardZero(rs2.getString("service_to_day"), 2) //P32 2 +
        ret.append(checkSubmissionCode(bm.getSubmissionCode())); //P34 1 +
        // space(1) //P35 1 +
        ret.append(checkDxCode1(bm.getDxCode1())); //P36 5 +
        /*
         * backwardSpace(rs2.getString("dx_code2"), 5) //P37 5 +
         * backwardSpace(rs2.getString("dx_code3"), 5) //P38 5 + space(15) //
         * //P39 15 +
         */

        ret.append(checkSrvLocation(bm.getServiceLocation())); //P40 1 +
        // The record carries zeros for a referral without a practitioner, whatever type the claim was stored with.
        if (TeleplanClaimFields.hasReferral(bm.getReferralNo1())) {
            ret.append(checkReferral(bm.getReferralFlag1(), bm.getReferralNo1(), "Referral 1")); //P41 1 + P42 5 +
        }
        if (TeleplanClaimFields.hasReferral(bm.getReferralNo2())) {
            ret.append(checkReferral(bm.getReferralFlag2(), bm.getReferralNo2(), "Referral 2")); //P44 1 + P46 5 +
        }
        /*
         * forwardZero(rs2.getString("time_call"), 4) //P47 4 + zero(4) //P48 4 // +
         * zero(4) //P50 4 +
         */

        ret.append(checkBirthDate(bm.getBirthDate())); //P52 8 +
        ret.append(checkOfficeFolioNum("" + bm.getBillingmasterNo())); //P54 7
        // +
        ret.append(checkCorrespondenceCode(bm.getCorrespondenceCode())); //P56
        // 1 +

        ret.append(checkMVACode(bm.getMvaClaimCode())); //P60 1
        ret.append(checkIcbcClaimNumber(bm.getIcbcClaimNo()));
        /*
         * space(20) //P58 20 + forwardSpace(rs2.getString("mva_claim_code"), 1)
         * //P60 1 + forwardZero(rs2.getString("icbc_claim_no"), 8) //P62 8 +
         * forwardZero(rs2.getString("original_claim"), 20 ) //P64 20 +
         * forwardZero(rs2.getString("facility_no"), 5) //P70 5 +
         * forwardZero(rs2.getString("facility_sub_no"), 5) //P72 5 + space(58)
         * //p80 58 +
         */

        ret.append(checkOinInsCode(bm.getOinInsurerCode())); //P100 2

        ret.append(checkOinRegistration(bm.getOinInsurerCode(), bm.getOinRegistrationNo())); //P102 12 +
        ret.append(checkOinBirthDate(bm.getOinBirthdate())); //P104 8 +
        /*
         * backwardSpace(rs2.getString("oin_first_name"), 12) //P106 12 +
         * backwardSpace(rs2.getString("oin_second_name"), 1) //P108 1 +
         * backwardSpace(rs2.getString("oin_surname"), 18) //P110 18 +
         */
        ret.append(checkOinSexCode(bm.getOinSexCode())); //P112 1 +
        /*
         * backwardSpace(rs2.getString("oin_address"), 25) //P114 25 +
         * backwardSpace(rs2.getString("oin_address2"), 25) //P116 25 +
         * backwardSpace(rs2.getString("oin_address3"), 25) //P118 25 +
         * backwardSpace(rs2.getString("oin_address4"), 25) //P120 25 +
         * backwardSpace(rs2.getString("oin_postalcode"), 6); //P122 6
         */

        return printErrorMsg(billingNo, ret.toString());
    }

}
