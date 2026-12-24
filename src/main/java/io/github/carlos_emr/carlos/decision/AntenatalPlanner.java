/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Properties;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.dao.AntenatalReportDao;

/** Shared lookup and BMI calculation for the screen and print checklist. */
public final class AntenatalPlanner {
    private static final Pattern DECIMAL = Pattern.compile("\\d{1,3}(?:[.]\\d{1,12})?");

    private AntenatalPlanner() {
    }

    /** Rounded BMI for display and the risk flag calculated from the unrounded measurements. */
    public record Bmi(BigDecimal display, String flag) { }

    /** Returns the requested patient's matching form, or null for an absent or invalid pair. */
    public static AntenatalReportDao.PlannerRow find(AntenatalReportDao dao, int formId, int patientId) {
        return formId > 0 && patientId > 0 ? dao.findPlanner(formId, patientId) : null;
    }

    /** Do not generate a schedule from today's date if the legacy date is invalid. */
    public static String deliveryDate(AntenatalReportDao.PlannerRow row) {
        if (row == null || row.edb() == null || row.edb().isBlank()) {
            return null;
        }
        try {
            return java.time.LocalDate.parse(row.edb()).toString();
        } catch (java.time.format.DateTimeParseException _) {
            return null;
        }
    }

    /** A missing measurement must never activate a calculated risk from an earlier form. */
    public static void apply(AntenatalReportDao.PlannerRow row, Properties risks) {
        if (row != null) {
            for (String flag : row.checked()) {
                risks.setProperty(flag, "checked");
            }
        }
        risks.remove("97");
        risks.remove("98");
        risks.remove("99");
        if (row == null) {
            return;
        }
        Bmi bmi = calculate(row.weight(), row.height());
        if (bmi != null) {
            risks.setProperty(bmi.flag(), "checked");
        }
    }

    /** Legacy pg1_wt is in kilograms and pg1_ht is in metres. Preserve the planner's supported ranges. */
    static Bmi calculate(String kilograms, String metres) {
        if (kilograms == null || metres == null || !DECIMAL.matcher(kilograms).matches()
                || !DECIMAL.matcher(metres).matches()) {
            return null;
        }
        BigDecimal weight = new BigDecimal(kilograms);
        BigDecimal height = new BigDecimal(metres);
        if (weight.compareTo(BigDecimal.valueOf(40)) < 0 || weight.compareTo(BigDecimal.valueOf(150)) > 0
                || height.compareTo(BigDecimal.ONE) < 0 || height.compareTo(BigDecimal.valueOf(3)) > 0) {
            return null;
        }
        BigDecimal squared = height.multiply(height);
        String flag = "98";
        if (weight.compareTo(squared.multiply(BigDecimal.valueOf(20))) < 0) {
            flag = "97";
        } else if (weight.compareTo(squared.multiply(BigDecimal.valueOf(25))) > 0) {
            flag = "99";
        }
        return new Bmi(weight.divide(squared, 1, RoundingMode.HALF_UP), flag);
    }
}
