/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.validator;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.billing.CA.model.BillingInr;

/**
 * Finds the INR rows that an INR batch would bill a second time on one service date (#7154 A8).
 *
 * <p>Generating INR billing marks each row it bills {@code A} and stores the service date in
 * {@code createdatetime}, which the INR Batch Billing page shows as "Last Bill Date". A row in that
 * state for the very service date being generated was already billed for it, by an earlier run or
 * by another window. The batch service also checks durable receipts for earlier service dates.</p>
 *
 * @since 2026-12-10
 */
public final class InrBillingServiceDateValidator {

    private static final DateTimeFormatter SERVICE_DATE = DateTimeFormatter.ofPattern("uuuu-M-d", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    /** Parses the INR form's padded or unpadded date. A null result is a visible batch refusal. */
    public static LocalDate parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value.trim(), SERVICE_DATE);
            return date.getYear() >= 1 && date.getYear() <= 9999 ? date : null;
        } catch (DateTimeParseException invalidDate) {
            return null;
        }
    }

    private InrBillingServiceDateValidator() {
    }

    /**
     * Lists the rows already billed on {@code serviceDate}: status {@code A} with a Last Bill Date
     * on the same local day.
     *
     * @param rows the locked rows the batch would bill; null reads as none
     * @param serviceDate the service date being generated; null flags nothing
     * @return the ids of those rows, in the order of {@code rows}; empty when none
     */
    public static List<Integer> alreadyBilled(List<BillingInr> rows, Date serviceDate) {
        List<Integer> billed = new ArrayList<>();
        if (rows == null || serviceDate == null) {
            return billed;
        }
        LocalDate serviceDay = localDay(serviceDate);
        for (BillingInr row : rows) {
            if (serviceDay.equals(lastBilledDay(row))) {
                billed.add(row.getId());
            }
        }
        return billed;
    }

    /** Only an accepted row's stored date is evidence of an earlier service. */
    public static LocalDate lastBilledDay(BillingInr row) {
        return "A".equals(row.getStatus()) && row.getCreateDateTime() != null
                ? localDay(row.getCreateDateTime()) : null;
    }

    private static LocalDate localDay(Date date) {
        // Via epoch millis: java.sql.Date, which a JDBC driver may hand back, throws on toInstant().
        return Instant.ofEpochMilli(date.getTime()).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
