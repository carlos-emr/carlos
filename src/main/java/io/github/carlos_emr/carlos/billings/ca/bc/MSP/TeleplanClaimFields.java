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


package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import io.github.carlos_emr.Misc;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanAmount;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.entities.WCB;
import org.apache.commons.lang3.StringUtils;
import java.math.BigDecimal;
import java.util.Objects;
import java.util.regex.Pattern;

/** Teleplan 4.8 claim fields shared by the writer, WorkSafeBC records and validation. */
public final class TeleplanClaimFields {
    /**
     * What twelve characters keep of a number of 8 to 11 digits, or a shorter one, joined with "null".
     * A Northwest Territories number is one letter and seven digits.
     */
    private static final Pattern NULL_VERSION = Pattern.compile(
            "^((?:[A-Za-z]\\d{7}|\\d{1,8})(?=null$)|\\d{9}(?=nul$)|\\d{10}(?=nu$)|\\d{11}(?=n$)).+");

    private static final Pattern CANADIAN_POSTAL_CODE = Pattern.compile("(?:[A-Z][0-9]){3}");

    private TeleplanClaimFields() {
    }

    /**
     * Fold accents before padding so decomposed names occupy the same bytes as composed names. Apostrophes come
     * first, because folding would turn an acute accent sign that stands for one into a blank.
     */
    public static String textField(String value, int width) {
        return Misc.backwardSpace(StringUtils.stripAccents(Misc.plainApostrophes(value)), width);
    }

    /** Every printable ASCII column occupies exactly one byte in the UTF-8 file and transmission log. */
    public static String wireRecord(String record, int width) {
        if (record.length() != width) {
            throw new IllegalArgumentException("Teleplan claim record length is invalid");
        }
        for (int i = 0; i < record.length(); i++) {
            char c = record.charAt(i);
            if (c < ' ' || c > '~') {
                throw new IllegalArgumentException("Teleplan records require printable ASCII characters");
            }
        }
        return record;
    }

    /** Teleplan 4.8 P20 allows 001–999. Check the quantity before left padding can discard digits. */
    static String roundedClaimUnits(String value) {
        BigDecimal units = TeleplanAmount.knownDecimal(value == null ? null : value.strip());
        if (units == null) {
            throw new IllegalArgumentException("A valid Teleplan billing unit is required");
        }
        if (units.signum() <= 0 || units.compareTo(BigDecimal.valueOf(999)) > 0) {
            throw new IllegalArgumentException("Teleplan billing units must be between 1 and 999");
        }
        return units.setScale(0, java.math.RoundingMode.UP).toPlainString();
    }

    /** Validate decimal dollars before fixed-width formatting can truncate or mis-scale them. */
    static BigDecimal claimAmount(String source) {
        String dollars = source == null ? "" : source.strip();
        BigDecimal amount = TeleplanAmount.knownDecimal(dollars);
        // P27 must start with a digit. Stored decimals can also start with a sign or a point.
        if (amount == null || !Character.isDigit(dollars.charAt(0))) {
            throw new IllegalArgumentException("A valid Teleplan claim amount is required");
        }
        try { amount = amount.setScale(2, java.math.RoundingMode.UNNECESSARY); }
        catch (ArithmeticException invalid) { throw new IllegalArgumentException("Teleplan claim amount must use whole cents"); }
        if (amount.compareTo(new BigDecimal("99999.99")) > 0) {
            throw new IllegalArgumentException("Teleplan claim amount exceeds the wire capacity");
        }
        return amount;
    }

    /** Seven decimal digits representing exact cents in a Teleplan claim record. */
    public static String wireClaimAmount(String dollars) {
        return Misc.forwardZero(claimAmount(dollars).movePointRight(2).toBigIntegerExact().toString(), 7);
    }

    /**
     * Whether a patient's health card type names an insurer other than the clinic's own province. A
     * missing or empty type names nobody: a claim without an insurer code (P100) is a BC claim, and
     * that needs the patient's own health number (P14).
     *
     * @param cardType the card type of the chart, may be {@code null}
     * @param billRegion the clinic's own province
     * @return {@code true} when the claim must name the other insurer
     */
    public static boolean namesOtherInsurer(String cardType, String billRegion) {
        return StringUtils.isNotBlank(cardType) && !cardType.trim().equals(StringUtils.defaultIfBlank(billRegion, "BC").trim());
    }

    /**
     * The insurer code (P100) a claim keeps while the chart names no other insurer. The pay patient,
     * institutional and WorkSafeBC codes are for BC patients. A province code would send the claim to a plan
     * the chart no longer names, without a registration number (P102), so the claim becomes a BC claim.
     *
     * @param insurerCode the code of the claim, may be {@code null}
     * @return the code, or an empty string for a BC claim
     */
    public static String insurerForBcPatient(String insurerCode) {
        return StringUtils.equalsAny(insurerCode, "IN", "PP", "WC") ? insurerCode : "";
    }

    /**
     * The card type a claim is billed by: the chart's. A chart without one says nothing against the province the
     * claim names, unless it holds another number by now. A valid BC health number belongs to the BC plan.
     *
     * @param cardType the card type of the chart, may be {@code null}
     * @param healthNumber the health number of the chart, may be {@code null}
     * @param claim the stored claim
     * @return the card type, or an empty string when neither names one
     */
    public static String billedCardType(String cardType, String healthNumber, Billingmaster claim) {
        String billed = claim.getOinInsurerCode();
        if (StringUtils.isNotBlank(cardType) || StringUtils.isBlank(billed) || !insurerForBcPatient(billed).isEmpty()) {
            return Objects.toString(cardType, "");
        }
        String number = StringUtils.trimToEmpty(healthNumber);
        boolean bcNumber = number.matches("9[0-9]{9}") && new CheckBillingData().checkPHN(number);
        // The stored registration can carry the version after the number.
        String registration = claim.getOinRegistrationNo();
        return !bcNumber && holdsNumber(registration) && registration.startsWith(number) ? billed : "";
    }

    /** BC P14 is the PHN alone. Only another insurer's P102 includes a card version. */
    public static String patientNumber(Demographic patient, String billRegion) {
        String hin = StringUtils.trimToEmpty(patient.getHin());
        return !hin.isEmpty() && namesOtherInsurer(patient.getHcType(), billRegion)
                ? hin + StringUtils.trimToEmpty(patient.getVer()) : hin;
    }

    /** The newborn marker belongs in P18. An explicit selection on the billing form takes precedence. */
    public static String defaultDependent(Demographic patient, String billRegion) {
        return !namesOtherInsurer(patient.getHcType(), billRegion) && "66".equals(StringUtils.trimToEmpty(patient.getVer()))
                ? "66" : "00";
    }

    /** Whether a text holds a health number. P102 is padded with zeros, so zeros alone name nobody. */
    public static boolean holdsNumber(String registration) {
        return registration != null && registration.matches(".*[1-9].*");
    }

    /** §2.4.1 P14–P18. Other insurers use the registration in P102 instead. */
    static String patientFields(Billingmaster bm) {
        if (!bm.getOinInsurerCode().isBlank()) {
            return "0".repeat(16);
        }
        // A stored name check can end in a backslash: an apostrophe that was escaped for SQL and then cut to
        // the column's four characters. P16 allows the apostrophe but not the backslash (code AP).
        String nameVerify = bm.getNameVerify().replace("\\'", "'").replace('\\', '\'');
        return Misc.forwardZero(bm.getPhn(), 10) + textField(nameVerify, 4)
                + Misc.forwardSpace(bm.getDependentNum(), 2);
    }

    /** Whether a referral names a practitioner. P42 and P46 hold zeros when there is none. */
    static boolean hasReferral(String practitionerNo) {
        return StringUtils.isNotBlank(practitionerNo) && !practitionerNo.strip().matches("0+");
    }

    /**
     * The "referred to" or "referred by" type of a referral, blank when it names no practitioner. The bill form
     * preselects a type from the billing preferences, so a type alone does not mean that there was a referral.
     */
    public static String referralType(String type, String practitionerNo) {
        return hasReferral(practitionerNo) ? type : "";
    }

    /** P41 and P42, or P44 and P46: the indicator describes the number that follows it, so both or neither are sent. */
    public static String referralFields(String type, String practitionerNo) {
        return hasReferral(practitionerNo)
                ? Misc.forwardZero(type, 1) + Misc.forwardZero(practitionerNo, 5)
                : "0".repeat(6);
    }

    /** P54 is returned to the sender for matching. Never truncate it to another claim's ID. */
    static String officeFolio(int number) {
        if (number < 0 || number > 9999999) {
            throw new IllegalArgumentException("Teleplan office folio must fit seven digits");
        }
        return Misc.forwardZero(Integer.toString(number), 7);
    }

    /** P58 and an accompanying N01 are mutually exclusive. Let the operator choose which to keep. */
    static String shortComment(Billingmaster bm) {
        String correspondence = bm.getCorrespondenceCode();
        if (("N".equals(correspondence) || "B".equals(correspondence)) && !bm.getClaimComment().isBlank()) {
            throw new IllegalArgumentException("Use either a Teleplan short comment or a note");
        }
        return textField(bm.getClaimComment(), 20);
    }

    /** Teleplan 4.8 §2.4.1, p. 61. Keep the full 424-column layout for regular MSP claims. */
    static String otherInsurerFields(Billingmaster bm) {
        if (bm.getOinInsurerCode().isBlank()) {
            return " ".repeat(160);
        }
        return Misc.backwardSpace(bm.getOinInsurerCode(), 2)        //p100  2
                + registrationNumber(bm)                            //p102 12
                + Misc.backwardSpace(bm.getOinBirthdate(), 8)       //p104  8
                + textField(bm.getOinFirstName(), 12)               //p106 12
                + textField(bm.getOinSecondName(), 1)               //p108  1
                + textField(bm.getOinSurname(), 18)                 //p110 18
                + Misc.backwardSpace(bm.getOinSexCode(), 1)         //p112  1
                + textField(bm.getOinAddress(), 25)                 //p114 25
                + textField(bm.getOinAddress2(), 25)                //p116 25
                + textField(bm.getOinAddress3(), 25)                //p118 25
                + textField(bm.getOinAddress4(), 25)                //p120 25
                + postalCode(bm.getOinPostalcode());                //p122  6
    }

    /**
     * §2.4.1 P122 has the format ANANAN: the space or hyphen a chart keeps would push out the last character.
     * The field stays blank when the code is not known or the address is not Canadian.
     */
    private static String postalCode(String stored) {
        String code = StringUtils.toRootUpperCase(stored.replaceAll("[^A-Za-z0-9]", ""));
        return CANADIAN_POSTAL_CODE.matcher(code).matches() ? code : " ".repeat(6);
    }

    /** The claim's registration without the text "null" some bills carry after the number. */
    private static String storedRegistration(Billingmaster bill) {
        return withoutNullVersion(bill.getOinRegistrationNo());
    }

    /**
     * A chart without a version code was joined to the health number as "null", and the columns of the bill
     * and of the WCB form kept the first twelve characters.
     */
    private static String withoutNullVersion(String stored) {
        return NULL_VERSION.matcher(stored).replaceFirst("$1");
    }

    /** Show the same P102 on the report for BC registrations, including the newborn suffix. */
    static String reportHealthNumber(Billingmaster bill) {
        String insurer = bill.getOinInsurerCode().trim();
        if (insurer.isEmpty()) {
            return bill.getPhn();
        }
        if ("PP".equals(insurer) || "WC".equals(insurer)) {
            return registrationNumber(bill);
        }
        return storedRegistration(bill);
    }

    /** §2.4.1 P102. Only a Pay Patient newborn can use the mother's PHN with suffix 66. */
    private static String registrationNumber(Billingmaster bill) {
        String insurer = bill.getOinInsurerCode().trim();
        String registration = storedRegistration(bill).trim();
        if (!"PP".equals(insurer) && !"WC".equals(insurer)) {
            return Misc.forwardZero(storedRegistration(bill), 12);
        }

        return bcRegistration(bill, insurer, registration);
    }

    /** Whether the WorkSafeBC form reports the service that the claim bills, as its first or its extra item. */
    public static boolean isForServiceCode(WCB form, Billingmaster claim) {
        String code = claim.getBillingCode();
        return StringUtils.isNotBlank(code) && (code.equals(form.getW_feeitem()) || code.equals(form.getW_extrafeeitem()));
    }

    /**
     * Whether the WorkSafeBC record can name the worker (P102). It needs a valid BC health number on the chart, no other
     * number on the form or the claim, and no dependent. The writer stops the whole file at a claim without them.
     */
    public static boolean namesWorker(Demographic worker, Billingmaster claim, WCB form) {
        try {
            workSafeRegistration(worker, claim, form);
            return true;
        } catch (IllegalArgumentException conflict) {
            return false;
        }
    }

    /** The WCB writer uses the worker's chart for P102. Never mask an absent or conflicting PHN. */
    static String workSafeRegistration(Demographic worker, Billingmaster bill, WCB form) {
        String phn = worker == null ? "" : StringUtils.trimToEmpty(worker.getHin());
        if (phn.length() != 10) {
            throw new IllegalArgumentException("Teleplan P102 requires a valid ten-digit BC PHN");
        }
        String registration = bcRegistration(bill, "WC", phn);
        String formPhn = withoutNullVersion(StringUtils.trimToEmpty(form.getW_phn()));
        // The correction page stores HIN + chart version. That version never replaces the WC suffix.
        if (!formPhn.isEmpty() && !formPhn.equals(phn)
                && !formPhn.equals(phn + StringUtils.trimToEmpty(worker.getVer()))) {
            throw new IllegalArgumentException("WCB form PHN conflicts with the patient chart");
        }
        String stored = storedRegistration(bill).trim();
        if (!stored.isEmpty() && !stored.equals(phn) && !stored.equals(registration)) {
            throw new IllegalArgumentException("Teleplan P102 conflicts with the claim PHN");
        }
        return registration;
    }

    private static String bcRegistration(Billingmaster bill, String insurer, String registration) {
        // The BC reprocessing form keeps the PHN in P14's source and clears the registration.
        String phn = bill.getPhn().trim();
        String identity = registration.isEmpty() ? phn : registration;
        if (!identity.matches("9[0-9]{9}(00|66)?") || !new CheckBillingData().checkPHN(identity.substring(0, 10))) {
            throw new IllegalArgumentException("Teleplan P102 requires a valid ten-digit BC PHN");
        }
        // The two BC forms store either nine or ten zeroes when P14 is unused.
        if (!registration.isEmpty() && !phn.isEmpty() && !phn.matches("0{9,10}")
                && !phn.equals(identity.substring(0, 10))) {
            throw new IllegalArgumentException("Teleplan P102 conflicts with the claim PHN");
        }
        String suffix = bill.getDependentNum().trim();
        if (suffix.isEmpty()) {
            suffix = identity.length() == 12 ? identity.substring(10) : "00";
        }
        if (!"00".equals(suffix) && !("PP".equals(insurer) && "66".equals(suffix))) {
            throw new IllegalArgumentException("Teleplan P102 has an invalid dependent code");
        }
        if (identity.length() == 12 && !identity.endsWith(suffix)) {
            throw new IllegalArgumentException("Teleplan P102 conflicts with the dependent code");
        }
        return identity.substring(0, 10) + suffix;
    }
}
