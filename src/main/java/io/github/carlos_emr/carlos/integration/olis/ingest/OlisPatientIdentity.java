/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.ingest;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.demographic.cds.contract.CdsHealthCardAuthority;
import io.github.carlos_emr.carlos.integration.cms.support.OntarioHealthCards;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;

/**
 * Compares the patient that an OLIS report names with a chart, by the four elements of OntarioMD OLIS04.09:
 * health number, sex, birth date and last name.
 *
 * <p>One comparison for the result list of a search, for the import into an open chart and for the automatic
 * filing of a polled report, so that a report listed as the chart's own is also the one that is filed there.</p>
 *
 * @since 2026-12-25
 */
public final class OlisPatientIdentity {

    /** What OntarioMD OLIS04.09 compares. */
    public enum Element { HEALTH_NUMBER, SEX, BIRTH_DATE, LAST_NAME }

    /**
     * How a report and a chart compare.
     *
     * @param different Set&lt;Element&gt; elements that both state, but not alike
     * @param unstated  Set&lt;Element&gt; elements that one of the two does not state, or not completely
     */
    public record Comparison(Set<Element> different, Set<Element> unstated) {

        /** @return boolean {@code true} only when both state all four elements alike */
        public boolean matched() {
            return different.isEmpty() && unstated.isEmpty();
        }

        /** @return Set&lt;Element&gt; the elements that do not confirm the patient, whether they differ or are missing */
        public Set<Element> open() {
            Set<Element> open = EnumSet.noneOf(Element.class);
            open.addAll(different);
            open.addAll(unstated);
            return open;
        }

        /**
         * @return boolean {@code true} when health number, sex or birth date speak against this chart. A last
         *         name alone does not: it changes, and OLIS itself only warns about it.
         */
        public boolean namesAnotherPatient() {
            return different.stream().anyMatch(element -> element != Element.LAST_NAME);
        }
    }

    private OlisPatientIdentity() {
    }

    /**
     * Compares a chart with the patient of a report.
     *
     * @param chart    Demographic the chart, or {@code null} for none
     * @param reported PatientSnapshot the patient as the report states it
     * @return Comparison what differs and what is not stated
     */
    public static Comparison compare(Demographic chart, PatientSnapshot reported) {
        Set<Element> different = EnumSet.noneOf(Element.class);
        Set<Element> unstated = EnumSet.noneOf(Element.class);
        if (chart == null || reported == null) {
            unstated.addAll(EnumSet.allOf(Element.class));
        } else {
            Boolean sameNumber = isSame(chartHealthNumber(chart), healthNumber(reported.hin()));
            // A chart can retain its card type even when the number is only on an older, merged chart.
            // Older charts can omit the issuer or say "OT".
            if (!isNoConflict(issuer(chart.getHcType()), issuer(reported.hinProvince()))) {
                sameNumber = false;
            }
            put(Element.HEALTH_NUMBER, sameNumber, different, unstated);
            put(Element.SEX, isSameSex(chart.getSex(), reported.sex()), different, unstated);
            put(Element.BIRTH_DATE, isSameDay(birthDate(chart), reported.dob()), different, unstated);
            put(Element.LAST_NAME, isSame(plainLetters(chart.getLastName()), plainLetters(reported.lastName())),
                    different, unstated);
        }
        return new Comparison(Collections.unmodifiableSet(different), Collections.unmodifiableSet(unstated));
    }

    /** Compare the complete identifiers in the reports, including letters and any digits beyond the tenth. */
    public static boolean sameReportedPatient(PatientSnapshot stored, PatientSnapshot incoming) {
        String storedHin = healthNumber(stored.hin());
        String incomingHin = healthNumber(incoming.hin());
        if (!isNoConflict(storedHin, incomingHin) || !isNoConflict(stored.hinProvince(), incoming.hinProvince())
                || !isNoConflict(stored.mrn(), incoming.mrn())
                || !isNoConflict(stored.mrnAssigningAuthority(), incoming.mrnAssigningAuthority())) {
            return false;
        }
        String last = plainLetters(stored.lastName());
        // Newborns may have no health number yet. Do not count two empty patient records as a match.
        boolean identified = !storedHin.isEmpty() && storedHin.equals(incomingHin)
                || !stored.mrn().isEmpty() && stored.mrn().equals(incoming.mrn())
                || !last.isEmpty() && !stored.dob().isEmpty() && !stored.sex().isEmpty();
        return identified && last.equals(plainLetters(incoming.lastName()))
                && isNoConflict(plainLetters(stored.firstName()),
                        plainLetters(incoming.firstName()))
                && stored.dob().equals(incoming.dob()) && stored.sex().equals(incoming.sex());
    }

    /** Two issuers for one number make an issuerless copy ambiguous even after routing to separate charts. */
    public static boolean competingCardIssuers(PatientSnapshot stored, PatientSnapshot incoming) {
        if (isNoConflict(stored.hinProvince(), incoming.hinProvince())) return false;
        String number = healthNumber(stored.hin());
        return !number.isEmpty() && number.equals(healthNumber(incoming.hin()));
    }

    private static boolean isNoConflict(String stored, String incoming) {
        return stored.isEmpty() || incoming.isEmpty() || stored.equals(incoming);
    }

    /** Use the same known card types as OntarioHealthCards, including the older code for Newfoundland. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Only known ASCII card issuer codes are compared")
    private static String issuer(String value) {
        String type = StringUtils.trimToEmpty(value).toUpperCase(Locale.ROOT);
        return StringUtils.defaultString(CdsHealthCardAuthority.known("NF".equals(type) ? "NL" : type));
    }

    private static void put(Element element, Boolean same, Set<Element> different, Set<Element> unstated) {
        if (same == null) {
            unstated.add(element);
        } else if (!same) {
            different.add(element);
        }
    }

    /** {@code null} when one of the two is not stated. */
    private static Boolean isSame(String inChart, String reported) {
        return inChart.isEmpty() || reported.isEmpty() ? null : (Boolean) inChart.equals(reported);
    }

    /**
     * OLIS knows male, female and unknown only. A chart with another code (X, O, U) says nothing that OLIS could
     * agree with, so it does not speak against the patient. Other laboratories are filed in the same way
     * ({@code LabRoutingLookupDao.findHl7Patients}).
     */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Folds one-letter sex codes only; any other letter compares as not stated")
    // Locale.ROOT folding of one-letter codes: any other letter compares as not stated.
    private static Boolean isSameSex(String inChart, String reported) {
        String chart = StringUtils.trimToEmpty(inChart).toUpperCase(Locale.ROOT);
        String sex = StringUtils.trimToEmpty(reported).toUpperCase(Locale.ROOT);
        if (chart.isEmpty() || sex.isEmpty()) {
            return null;
        }
        if (!isMaleOrFemale(chart)) {
            return true;
        }
        return isMaleOrFemale(sex) ? (Boolean) chart.equals(sex) : null;
    }

    private static boolean isMaleOrFemale(String sex) {
        return "M".equals(sex) || "F".equals(sex);
    }

    /** A date without its day or month cannot confirm the birth date, but it can contradict it. */
    private static Boolean isSameDay(String inChart, String reported) {
        String chart = digits(inChart);
        String day = digits(reported);
        if (chart.isEmpty() || day.isEmpty()) {
            return null;
        }
        if (day.length() < chart.length()) {
            return chart.startsWith(day) ? null : Boolean.FALSE;
        }
        return day.startsWith(chart);
    }

    private static String digits(String date) {
        return StringUtils.defaultString(date).replaceAll("\\D", "");
    }

    /**
     * The birth date of a chart.
     *
     * @param chart Demographic the chart (nullable)
     * @return String {@code YYYY-MM-DD}, or {@code null} when the chart does not state it completely
     */
    public static String birthDate(Demographic chart) {
        if (chart == null || chart.getYearOfBirth() == null
                || chart.getMonthOfBirth() == null || chart.getDateOfBirth() == null) {
            return null;
        }
        String y = chart.getYearOfBirth().trim();
        String m = chart.getMonthOfBirth().trim();
        String d = chart.getDateOfBirth().trim();
        if (y.length() != 4 || m.isEmpty() || d.isEmpty()) {
            return null;
        }
        return y + "-" + (m.length() == 1 ? "0" + m : m) + "-" + (d.length() == 1 ? "0" + d : d);
    }

    /**
     * A health number without the spaces and hyphens it is written with.
     *
     * @param raw String the number (nullable)
     * @return String the number in upper case, empty when there is none
     */
    public static String healthNumber(String raw) {
        return PatientSnapshot.canonicalHin(raw);
    }

    /** An Ontario chart can store a version with the number. Keep all characters for other issuers. */
    static String chartHealthNumber(Demographic chart) {
        if ("ON".equals(issuer(chart.getHcType()))) {
            String number = OntarioHealthCards.digits(chart.getHin());
            if (number != null) return number;
        }
        return healthNumber(chart.getHin());
    }

    /** Laboratories write names without accents, apostrophes and hyphens, or with other ones than the chart. */
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "Locale.ROOT folding of a name that never matches without birth date, sex and a health or order number")
    // Locale.ROOT folding: a name counts only together with birth date, sex and a health number or order number.
    static String plainLetters(String name) {
        return StringUtils.stripAccents(StringUtils.defaultString(name)).replaceAll("[^\\p{L}\\p{N}]+", "")
                .toUpperCase(Locale.ROOT);
    }
}
