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
package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.math.BigDecimal;
import java.util.stream.Stream;

/** Compares a stored reading with the guideline of a chronic disease report. */
public final class MeasurementGuideline {

    private MeasurementGuideline() {
    }

    /**
     * Reads a number.
     *
     * @return the number, or {@code null} if the text is none
     */
    public static BigDecimal number(String value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    /**
     * Whether a reading is above or below the number of the guideline.
     *
     * <p>Laboratories also report a bound: {@code >90}, {@code >=60}, {@code <0.05}. It counts where it settles the
     * question for every value that it stands for, so {@code >90} is above 60, and neither above nor below 100. A text
     * that is neither a number nor such a bound, for example {@code negative}, meets nothing.</p>
     *
     * @param comparator {@code >} or {@code <}
     */
    static boolean isNumberMet(String reading, String guideline, String comparator) {
        MeasuredNumber measured = MeasuredNumber.of(reading);
        BigDecimal asked = number(guideline);
        if (measured == null || asked == null) {
            return false;
        }
        int compared = measured.value().compareTo(asked);
        return switch (comparator) {
            case CdmReportRow.Guideline.ABOVE -> (compared > 0 && !measured.isUpperBound())
                    || (compared == 0 && ">".equals(measured.sign()));
            case CdmReportRow.Guideline.BELOW -> (compared < 0 && !measured.isLowerBound())
                    || (compared == 0 && "<".equals(measured.sign()));
            default -> false;
        };
    }

    /** @param sign the comparison before the number, empty if there is none */
    private record MeasuredNumber(String sign, BigDecimal value) {

        private static MeasuredNumber of(String text) {
            String reading = text == null ? "" : text.trim();
            String sign = Stream.of(">=", "<=", ">", "<").filter(reading::startsWith).findFirst().orElse("");
            BigDecimal value = number(reading.substring(sign.length()));
            return value == null ? null : new MeasuredNumber(sign, value);
        }

        private boolean isLowerBound() {
            return sign.startsWith(">");
        }

        private boolean isUpperBound() {
            return sign.startsWith("<");
        }
    }

    /**
     * Whether both numbers of a blood pressure are above or below those of the guideline, or equal to them. A text
     * that does not hold two numbers meets nothing: imported readings are any text.
     *
     * @param reading    such as {@code 120/80}
     * @param comparator {@code >} or {@code <}
     */
    static boolean isBloodPressureMet(String reading, String guideline, String comparator) {
        BloodPressure measured = BloodPressure.of(reading);
        BloodPressure asked = BloodPressure.of(guideline);
        if (measured == null || asked == null) {
            return false;
        }
        int systolic = measured.systolic().compareTo(asked.systolic());
        int diastolic = measured.diastolic().compareTo(asked.diastolic());
        return switch (comparator) {
            case CdmReportRow.Guideline.BELOW -> systolic <= 0 && diastolic <= 0;
            case CdmReportRow.Guideline.ABOVE -> systolic >= 0 && diastolic >= 0;
            default -> false;
        };
    }

    private record BloodPressure(BigDecimal systolic, BigDecimal diastolic) {

        private static BloodPressure of(String text) {
            int slash = text == null ? -1 : text.indexOf('/');
            if (slash < 0) {
                return null;
            }
            BigDecimal systolic = number(text.substring(0, slash));
            BigDecimal diastolic = number(text.substring(slash + 1));
            return systolic == null || diastolic == null ? null : new BloodPressure(systolic, diastolic);
        }
    }

    /**
     * Whether a reading that is not a number (yes/no or categorical) is the answer of the guideline.
     *
     * <p>Yes and no have several spellings. Any other guideline is a categorical
     * value, such as the Asthma Action Plan's {@code Provided}, {@code Revised} or
     * {@code Reviewed} (issue #3893). A reading meets it when it holds the same value, ignoring
     * surrounding whitespace.</p>
     */
    static boolean isAnswerMet(String reading, String guideline) {
        if (isYes(guideline)) {
            return isYes(reading);
        }
        if (isNo(guideline)) {
            return isNo(reading);
        }
        if (isNotApplicable(guideline)) {
            // The seeded Yes/No/NA rule accepts both "NA" and "NotApplicable" for the same answer,
            // so a not-applicable guideline matches either spelling, as the yes and no branches do
            // for theirs. Legacy AACP readings recorded under that rule may hold either form.
            return isNotApplicable(reading);
        }
        // Categorical guideline: the validation rule that accepted it is case-sensitive, so
        // an exact match is the same comparison the reading itself was validated with.
        // A blank guideline names no category, so it must not "match" blank readings.
        return !guideline.isBlank() && reading != null && guideline.trim().equals(reading.trim());
    }

    /** The exact yes spellings the seeded Yes/No rules accept ({@code YES|yes|Yes|Y}). */
    private static boolean isYes(String value) {
        return "YES".equals(value) || "yes".equals(value) || "Y".equals(value) || "Yes".equals(value);
    }

    /** The exact no spellings the seeded Yes/No rules accept ({@code NO|no|No|N}). */
    private static boolean isNo(String value) {
        return "NO".equals(value) || "No".equals(value) || "N".equals(value) || "no".equals(value);
    }

    /**
     * Whether a guideline or reading is one of the not-applicable spellings the seeded
     * {@code Yes/No/NA} validation rule accepts ({@code NA} or {@code NotApplicable}).
     */
    private static boolean isNotApplicable(String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.trim();
        return trimmed.equals("NA") || trimmed.equals("NotApplicable");
    }
}
