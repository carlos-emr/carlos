/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.data;

import java.util.regex.Pattern;

/**
 * Parses age bounds shared by demographic and prevention report criteria.
 * SQL INTERVAL quantities use only the parsed whole-month count.
 *
 * @since 2026-12-04
 */
public final class AgeMonthsParser {
    private static final Pattern MONTHS = Pattern.compile("[0-9]{1,4}[mM]");

    private AgeMonthsParser() {
    }

    public static int parseMonths(String value) {
        if (value == null || !MONTHS.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid age criterion");
        }
        return Integer.parseInt(value, 0, value.length() - 1, 10);
    }

    public static void requireAgeBound(String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        try {
            Integer.parseInt(value);
        } catch (NumberFormatException notYears) {
            parseMonths(value);
        }
    }
}
