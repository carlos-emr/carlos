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


package io.github.carlos_emr.carlos.billings.ca.bc.Teleplan;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.Misc;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.HtmlTeleplanHelper;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanFileWriter;
import io.github.carlos_emr.carlos.billings.ca.bc.MSP.TeleplanClaimFields;

import java.text.Format;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;

/**
 * @author jaygallagher
 */
public class WCBTeleplanSubmission {
    private static Logger log = MiscUtils.getLogger();
    /** An upper or lower case letter with its separate accent marks, but not an ordinal sign or a raised letter. */
    private static final Pattern LETTER = Pattern.compile("[\\p{Lu}\\p{Ll}]\\p{InCombiningDiacriticalMarks}*");

    private final Demographic worker;
    private final String registration;

    /** Use one validated chart and P102 for the report and all four claim records. */
    public WCBTeleplanSubmission(Demographic worker, String registration) {
        this.worker = worker;
        this.registration = registration;
    }

    public String getHtmlLine(WCB wcb, Billingmaster bm) {
        return getHtmlLine(String.valueOf(bm.getBillingmasterNo()), String.valueOf(bm.getBillingNo()),
                worker.getLastName() + "," + worker.getFirstName(), registration, bm.getServiceDate(),
                bm.getBillingCode(), bm.getBillAmount(), bm.getDxCode1(), "", "");
    }

    /**
     * Builds one encoded WCB claim row for the Teleplan submission report; delegates to
     * {@link HtmlTeleplanHelper#wcbHtmlLine} so worker name, PHN and codes are HTML-encoded.
     */
    public String getHtmlLine(String billingMasterNo, String invNo, String demoName, String phn, String serviceDate, String billingCode, String billAmount, String dx1, String dx2, String dx3) {
        return HtmlTeleplanHelper.wcbHtmlLine(billingMasterNo, invNo, demoName, phn, dateFormat(serviceDate), billingCode, billAmount, dx1, dx2, dx3);
    }


    public static boolean isFormNeeded(Billingmaster bm) {
        return WCBCodes.getInstance().isFormNeeded(bm.getBillingCode());
    }

    public String dateFormat(String date) {
        return Misc.forwardZero(Misc.cleanNumber(date), 8);
    }


    public String validate(WCB wcb, Billingmaster bm) {
        StringBuilder m = new StringBuilder();

        try {
            Integer.parseInt(bm.getDxCode1());
        } catch (Exception e) {
            m.append(": ICD9 may only contain Numbers ");
        }


        if (wcb.getW_wcbno() != null && !wcb.getW_wcbno().trim().equals("")) {
            try {
                Integer.parseInt(wcb.getW_wcbno());
            } catch (Exception e) {
                m.append(": WCB claim # may only contain Numbers ");
            }
        }

        if (wcb.getW_reporttype() != null && wcb.getW_reporttype().equals("F")) {
            if (wcb.getW_empname() != null && wcb.getW_empname().trim().length() == 0) {
                m.append(": Employer's name can not be empty ");
            }

            if (wcb.getW_opaddress() != null && wcb.getW_opaddress().trim().length() == 0) {
                m.append(": Employer's Operation Address can not be empty ");
            }

            if (wcb.getW_opcity() != null && wcb.getW_opcity().trim().length() == 0) {
                m.append(": Employer's Operation City can not be empty ");
            }

            if (wcb.getW_empphone() != null && wcb.getW_empphone().trim().length() == 0) {
                m.append(": Employer's Phone # can not be empty ");
            }
        }


        return HtmlTeleplanHelper.wcbCorrectionErrorRow("" + bm.getBillingmasterNo(), m.toString());
    }


    public String Line1(String dsn, Billingmaster bm, WCB wcb) {
        return this.Claim1(dsn, bm, wcb);
    }

    public String Line2(String dsn, Billingmaster bm, WCB wcb) {
        return this.Note1(dsn, bm, wcb);
    }

    public String Line3(String dsn, Billingmaster bm, WCB wcb) {
        return this.Claim2(dsn, bm, wcb);
    }

    public String Line4(String dsn, Billingmaster bm, WCB wcb) {
        return this.Note2(dsn, bm, wcb);
    }

    public String Line5(String dsn, Billingmaster bm, WCB wcb) {
        return this.Claim3(dsn, bm, wcb);
    }

    public String Line6(String dsn, Billingmaster bm, WCB wcb) {
        return this.Note3(dsn, bm, wcb);
    }

    public String Line7(String dsn, Billingmaster bm, WCB wcb) {
        return this.Claim4(dsn, bm, wcb);
    }

    public String Line8(String dsn, Billingmaster bm, WCB wcb) {
        return this.Note4(dsn, bm, wcb);
    }

    public String Line9(String dsn, Billingmaster bm, WCB wcb) {
        return this.Claim5(dsn, bm, wcb);
    }

    private String Claim1(String logNo, Billingmaster bm, WCB wcb) {
        return this.Claim(logNo, bm.getBillAmount(), bm.getBillingCode(), TeleplanFileWriter.roundUp(bm.getBillingUnit()), "N", bm, wcb);
    }


    /**
     * Report text as a note can carry it: line breaks and tabs become one space each, typographic apostrophes
     * become the plain one, and accented letters become plain ones. Do this before measuring or cutting the text.
     * A stored line end (CR LF) or a separate accent mark takes more characters than it sends.
     */
    public static String noteText(String text) {
        String line = Misc.plainApostrophes(Misc.safeString(text).replaceAll("\\R|\\t", " "));
        // stripAccents also takes other characters apart: a raised 9 would become a plain 9 and "not equal" an
        // equals sign. Only letters may change here; Note marks everything else as lost.
        return LETTER.matcher(line).replaceAll(letter -> StringUtils.stripAccents(letter.group()));
    }

    private static String noteField(String text, int width) {
        return Misc.backwardSpace(noteText(text), width);
    }

    private String replaceExtendedAskiiValues(String s) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int j = c;
            if (j < 32 || j > 126) {
                c = '?';
            }
            sb.append(c);

        }
        return sb.toString();
    }


    /** The program is part of the report only when the worker is ready for one. Older forms can hold one after a No. */
    private static String rehabType(WCB wcb) {
        return "Y".equals(wcb.getW_rehab()) ? wcb.getW_rehabtype() : "";
    }

    /** 1, 2 or 9, or nothing when none was chosen: 0 is no WorkSafeBC duration. */
    private static String duration(WCB wcb) {
        return wcb.getW_duration() == 0 ? "" : String.valueOf(wcb.getW_duration());
    }

    private String Note1(String logNo, Billingmaster bm, WCB wcb) {

        return this.Note(
                logNo,
                (Misc.forwardZero("D1", 4)
                        + Misc.backwardSpace(wcb.getW_rphysician(), 1)
                        + Misc.space(8)
                        + Misc.backwardSpace(wcb.getW_capability(), 1)
                        + Misc.backwardSpace(rehabType(wcb), 1)
                        + Misc.backwardSpace(wcb.getW_estimate(), 1)
                        + Misc.backwardSpace(wcb.getW_work(), 1)
                        + Misc.backwardSpace(wcb.getW_tofollow(), 1)
                        + dateFormat(wcb.getW_estimatedate())
                        + dateFormat(wcb.getW_workdate())
                        + Misc.backwardSpace(duration(wcb), 1)
                        + noteField(wcb.getW_ftreatment(), 25)
                        + noteField(wcb.getW_diagnosis(), 120)
                        + Misc.backwardSpace(wcb.getW_wcbadvisor(), 1)
                        + Misc.backwardSpace(wcb.getW_rehab(), 1)
                        + Misc.forwardZero(Misc.cleanNumber(wcb.getW_area()), 3)
                        + Misc.forwardZero(Misc.cleanNumber(wcb.getW_phone()), 7)
                        + noteField(wcb.getW_address(), 25)
                        + noteField(wcb.getW_city(), 20)
                        + Misc.backwardSpace(wcb.getW_postal() == null ? "" : wcb.getW_postal().replaceAll("\\s+", ""), 6)
                        + Misc.forwardZero(Misc.cleanNumber(wcb.getW_emparea()), 3)
                        + Misc.forwardZero(Misc.cleanNumber(wcb.getW_empphone()), 7)
                        + noteField(wcb.getW_empname(), 25)
                        + noteField(wcb.getW_opaddress(), 25)
                        + noteField(wcb.getW_opcity(), 25)
                        + ((wcb.getW_reporttype().compareTo("F") == 0) ? Misc.backwardSpace("Y", 2) : Misc.forwardSpace("Y", 2)) + Misc.space(70)), bm, wcb);
    }

    private String Claim2(String logNo, Billingmaster bm, WCB wcb) {
        return this.Claim(logNo, "0", "19333", "N", bm, wcb);
    }

    // A report that CARLOS saved with line breaks would send "??" in the place of each one, so a blank stands there (COR-207).
    private String Note2(String logNo, Billingmaster bm, WCB wcb) {
        return this.Note(logNo,
                noteField(((wcb.getW_problem().compareTo("") == 0) ? "Intentionally left blank" : wcb.getW_problem()), 160), noteField(wcb.getW_capreason(), 240), bm, wcb);
    }

    private String Claim3(String logNo, Billingmaster bm, WCB wcb) {
        return this.Claim(logNo, "0", "19334", "N", bm, wcb);
    }

    private String Note3(String logNo, Billingmaster bm, WCB wcb) {
        return this.Note(logNo, noteField(wcb.getW_clinicinfo(), 400), bm, wcb);
    }

    private String Claim4(String logNo, Billingmaster bm, WCB wcb) {
        return this.Claim(logNo, "0", "19335", "N", bm, wcb);
    }

    private String Note4(String logNo, Billingmaster bm, WCB wcb) {
        String clinical = noteText(wcb.getW_clinicinfo());
        int length = clinical.length();
        return this.Note(logNo, Misc.backwardSpace(((length >= 400) ? clinical.substring(400, length) : "Clinical Information Complete"), 400), bm, wcb);
    }

    private String Claim5(String logNo, Billingmaster bm, WCB wcb) {
        return this.Claim(logNo, bm.getBillAmount(), bm.getBillingCode(), TeleplanFileWriter.roundUp(bm.getBillingUnit()), "0", bm, wcb);
    }

    private String Note(String logNo, String a, Billingmaster bm, WCB wcb) {
        return this.Note(logNo, a, "", bm, wcb);
    }

    private String Note(String logNo, String a, String b, Billingmaster bm, WCB wcb) {
        String note = "N01" + this.ClaimNote1Head(logNo, bm.getPayeeNo(), bm.getPractitionerNo())
                + "W" + replaceExtendedAskiiValues(a) + replaceExtendedAskiiValues(b);
        return TeleplanClaimFields.wireRecord(note, 426);
    }


    String dateFormat(Date date) {
        Format formatterDate = new SimpleDateFormat("yyyyMMdd");
        if (date == null) {
            log.error("DATE CAN NOT BE NULL FOR WCB CLAIM");
            return "00000000";
        }
        return formatterDate.format(date);
    }


    private String Claim(String logNo, String billedAmount, String feeitem, String correspondenceCode, Billingmaster bm, WCB wcb) {
        String billingUnit = "1";
        return Claim(logNo, billedAmount, feeitem, billingUnit, correspondenceCode, bm, wcb);
    }

    private String Claim(String logNo, String billedAmount, String feeitem, String billingUnit, String correspondenceCode, Billingmaster bm, WCB wcb) {
        StringBuilder dLine = new StringBuilder();

        dLine.append("C02");
        dLine.append(this.ClaimNote1Head(logNo, bm.getPayeeNo(), bm.getPractitionerNo()));
        dLine.append(Misc.forwardZero("", 10));
        //+ Misc.zero(10)      //phn
        dLine.append("0"); //Misc.backwardSpace("", 1).toUpperCase()
        dLine.append("0"); //Misc.space(1)
        dLine.append("00"); //Misc.backwardSpace("", 2).toUpperCase()
        dLine.append(Misc.zero(2));
        dLine.append(Misc.forwardZero(billingUnit, 3)); // SR#: 7153 v1.9 Section 6.1.1 SEQ P20
        dLine.append(Misc.zero(2 + 2 + 1 + 2)); //clarification
        dLine.append(Misc.forwardZero(feeitem, 5));
        dLine.append(TeleplanClaimFields.wireClaimAmount(billedAmount));
        dLine.append(Misc.zero(1));
        dLine.append(dateFormat(bm.getServiceDate()));
        dLine.append(Misc.zero(2));
        dLine.append("W"); //Misc.zero(1) //Submission Code
        dLine.append(Misc.space(1));
        dLine.append(Misc.backwardSpace(bm.getDxCode1(), 5));
        dLine.append(Misc.space(5 + 5 + 15));
        dLine.append(Misc.backwardSpace(bm.getServiceLocation(), 1)); // wcb.getW_servicelocation(), 1)

        dLine.append(TeleplanClaimFields.referralFields(bm.getReferralFlag1(), bm.getReferralNo1())); // P41–P42
        dLine.append(TeleplanClaimFields.referralFields(bm.getReferralFlag2(), bm.getReferralNo2())); // P44–P46
        dLine.append(Misc.forwardZero(bm.getTimeCall(), 4));                         //p47   4
        dLine.append(Misc.forwardZero(bm.getServiceStartTime(), 4));                 //p48   4
        dLine.append(Misc.forwardZero(bm.getServiceEndTime(), 4));


        dLine.append(Misc.zero(8));  //
        dLine.append(Misc.forwardZero("" + bm.getBillingmasterNo(), 7));
        dLine.append(Misc.forwardZero(correspondenceCode, 1)); //correspondence code//+ Misc.zero(1)
        dLine.append(Misc.space(20));
        dLine.append("N");
        dLine.append(Misc.zero(8 + 20 + 5 + 5));
        dLine.append(Misc.space(58)); //Part II of Claim 1
        dLine.append("WC");
        dLine.append(registration);
        dLine.append(Misc.forwardZero(bm.getBirthDate(), 8));
        dLine.append(TeleplanClaimFields.textField(worker.getFirstName(), 12));
        dLine.append(' '); // Middle initial
        dLine.append(TeleplanClaimFields.textField(worker.getLastName(), 18));
        dLine.append(Misc.backwardSpace(worker.getSex(), 1));
        dLine.append(Misc.backwardSpace(dateFormat(wcb.getW_doi()), 25));
        dLine.append(Misc.backwardSpace(Misc.backwardSpace(wcb.getW_bp(), 5) + Misc.backwardSpace(wcb.getW_side(), 2), 25));
        dLine.append(Misc.backwardSpace(wcb.getW_noi(), 25));
        dLine.append(Misc.backwardSpace(wcb.getW_wcbno(), 25));
        dLine.append(Misc.space(6));
        return TeleplanClaimFields.wireRecord(dLine.toString(), 424);
    }

    private String ClaimNote1Head(String logNo, String w_payeeno, String w_pracno) {
        return Misc.forwardZero(CarlosProperties.getInstance().getProperty("dataCenterId"), 5)
                + Misc.forwardZero(String.valueOf(logNo), 7)
                + Misc.forwardZero(w_payeeno, 5)
                + Misc.forwardZero(w_pracno, 5);
    }
}
