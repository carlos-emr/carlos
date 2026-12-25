/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.data;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Date bounds shared by the BC billing and reconciliation queries.
 * MSP stores service dates and Teleplan payment dates as compact yyyyMMdd strings.
 *
 * @since 2026-12-25
 */
public final class BcBillingDates {
    /** Exclude invalid stored dates when the query filters billingmaster (alias bm) by service date. */
    public static final String VALID_SERVICE_DATE = " and to_days(bm.service_date) is not null ";

    private BcBillingDates() {
    }

    /**
     * @param raw an ISO or compact date from a report filter
     * @return the MSP yyyyMMdd bound, or null to retain MariaDB's legacy TO_DAYS comparison
     */
    public static String compactOrNull(String raw) {
        LocalDate date = parseOrNull(raw);
        return date == null ? null : date.format(DateTimeFormatter.BASIC_ISO_DATE);
    }

    static LocalDate parseOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        try {
            LocalDate date = switch (value.length()) {
                case 8 -> LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
                case 10 -> LocalDate.parse(value);
                default -> null;
            };
            return date != null && date.getYear() > 0 ? date : null;
        } catch (DateTimeParseException invalid) {
            return null;
        }
    }
}
