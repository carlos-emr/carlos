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


package io.github.carlos_emr.carlos.report.oscarMeasurements.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.MeasurementTypeDao;
import io.github.carlos_emr.carlos.commn.dao.ValidationsDao;
import io.github.carlos_emr.carlos.commn.model.MeasurementType;
import io.github.carlos_emr.carlos.commn.model.Validations;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.ConversionUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.function.Predicate;

public class RptCheckGuideline {

    /** Parse the complete value. A textual result must never be coerced to zero. */
    static BigDecimal numericValue(String value) {
        if (value == null) {
            return null;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException _) {
            return null;
        }
    }

    public RptCheckGuideline() {
    }

    /*****************************************************************************************
     * Check the measurementType is a numeric value
     *
     * @return 0 when it is false, 1 otherwise
     ******************************************************************************************/
    public int getValidation(String measurementType) {
        MeasurementTypeDao dao = SpringUtils.getBean(MeasurementTypeDao.class);
        ValidationsDao vDao = SpringUtils.getBean(ValidationsDao.class);
        for (MeasurementType mt : dao.findByType(measurementType)) {
            String validation = mt.getValidation();

            Validations v = vDao.find(ConversionUtils.fromIntString(validation));
            // isNumeric is NULL on non-numeric rules (Yes/No/NA, Provided/Revised/Reviewed); unboxing
            // it threw and aborted the whole CDM report.
            if (v != null && Boolean.TRUE.equals(v.isNumeric())) {
                return 1;
            } else {
                return 0;
            }
        }
        return 0;
    }

    /**
     * A one-sided result establishes a strict comparison only in its own direction.
     * At the threshold itself, e.g. {@code >60} proves above 60, but {@code >=60} does not.
     */
    public static Predicate<String> numericGuideline(String comparator, String guideline) {
        if (!">".equals(comparator) && !"<".equals(comparator)) {
            throw new IllegalArgumentException("Unsupported CDM guideline comparator");
        }
        BigDecimal threshold = numericValue(guideline);
        return reading -> {
            if (reading == null || threshold == null) {
                return false;
            }
            String value = reading.trim();
            boolean bounded = value.startsWith(comparator);
            boolean inclusive = value.startsWith(comparator + "=");
            if (bounded) {
                value = value.substring(inclusive ? 2 : 1);
            }
            BigDecimal number = numericValue(value);
            if (number == null) {
                return false;
            }
            int comparison = number.compareTo(threshold);
            if (comparison == 0) {
                return bounded && !inclusive;
            }
            return ">".equals(comparator) ? comparison > 0 : comparison < 0;
        };
    }

    /** Only an exact result can establish both strict bounds. */
    public static Predicate<String> numericRange(String lower, String upper) {
        BigDecimal low = numericValue(lower);
        BigDecimal high = numericValue(upper);
        return reading -> {
            BigDecimal number = numericValue(reading);
            return number != null && low != null && high != null
                    && number.compareTo(low) > 0 && number.compareTo(high) < 0;
        };
    }

    /** Each value represents one patient, including results that cannot establish a match. */
    static String percentage(List<String> readings, Predicate<String> matches) {
        double total = readings.size();
        double count = readings.stream().filter(matches).count();
        double percent = total == 0 ? 0 : Math.round(count / total * 100);
        return "(" + count + "/" + total + ") " + percent;
    }

    /** Both components must satisfy the existing inclusive blood pressure threshold. */
    public boolean isBloodPressureMetGuideline(String dataEntry, String guideline, String aboveBelow) {
        if (dataEntry == null || guideline == null) {
            return false;
        }
        int slash = dataEntry.indexOf('/');
        int separator = guideline.indexOf('/');
        if (slash < 0 || separator < 0) {
            return false;
        }
        try {
            int systolic = Integer.parseInt(dataEntry.substring(0, slash));
            int diastolic = Integer.parseInt(dataEntry.substring(slash + 1));
            int targetSystolic = Integer.parseInt(guideline.substring(0, separator));
            int targetDiastolic = Integer.parseInt(guideline.substring(separator + 1));
            return switch (aboveBelow) {
                case "<" -> systolic <= targetSystolic && diastolic <= targetDiastolic;
                case ">" -> systolic >= targetSystolic && diastolic >= targetDiastolic;
                default -> false;
            };
        } catch (NumberFormatException _) {
            // Malformed imported results still count in the denominator.
            return false;
        }
    }

    /*****************************************************************************************
     * Check if a non-numeric (yes/no or categorical) reading met guideline.
     *
     * <p>A yes/no guideline keeps its original matching. Any other guideline is a categorical
     * value, such as the Asthma Action Plan's {@code Provided}, {@code Revised} or
     * {@code Reviewed} (issue #3893). A reading meets it when it holds the same value, ignoring
     * surrounding whitespace. Without this branch every categorical reading counted as not
     * meeting the guideline.</p>
     *
     * @return boolean
     ******************************************************************************************/
    public boolean isYesNoMetGuideline(String dataEntry, String guideline) {
        boolean passAllTests;

        MiscUtils.getLogger().debug("this is yes/no question");
        if (isYes(guideline)) {
            passAllTests = isYes(dataEntry);
            MiscUtils.getLogger().debug(passAllTests ? "Pass yesno test" : "fail yesno test");
        } else if (isNo(guideline)) {
            passAllTests = isNo(dataEntry);
            MiscUtils.getLogger().debug(passAllTests ? "Pass yesno test" : "fail yesno test");
        } else if (isNotApplicable(guideline)) {
            // The seeded Yes/No/NA rule accepts both "NA" and "NotApplicable" for the same answer,
            // so a not-applicable guideline matches either spelling, as the yes and no branches do
            // for theirs. Legacy AACP readings recorded under that rule may hold either form.
            passAllTests = isNotApplicable(dataEntry);
            MiscUtils.getLogger().debug(passAllTests ? "Pass NA test" : "fail NA test");
        } else {
            // Categorical guideline: the validation rule that accepted it is case-sensitive, so
            // an exact match is the same comparison the reading itself was validated with.
            // A blank guideline names no category, so it must not "match" blank readings.
            passAllTests = !guideline.isBlank() && dataEntry != null && guideline.trim().equals(dataEntry.trim());
        }
        return passAllTests;
    }

    /** The exact yes spellings the seeded Yes/No rules accept ({@code YES|yes|Yes|Y}). */
    private static boolean isYes(String value) {
        return value != null && ("YES".equals(value) || "yes".equals(value) || "Y".equals(value) || "Yes".equals(value));
    }

    /** The exact no spellings the seeded Yes/No rules accept ({@code NO|no|No|N}). */
    private static boolean isNo(String value) {
        return value != null && ("NO".equals(value) || "No".equals(value) || "N".equals(value) || "no".equals(value));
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
