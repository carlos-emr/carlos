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
package io.github.carlos_emr.carlos.billings.ca.on.dto;

import com.google.common.base.Ascii;
import io.github.carlos_emr.carlos.billings.ca.on.BillingDates;
import io.github.carlos_emr.carlos.billings.ca.on.BillingMoney;
import io.github.carlos_emr.carlos.billings.ca.on.OhipScheduleDates;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Pattern;

/**
 * Subset of previewed fee-schedule rows the operator chose to apply.
 *
 * <p>The review page posts selected rows back as delimited text, so this
 * record owns both the normalized typed form and the parser for that posted
 * representation.</p>
 */
public record FeeScheduleSelectedChange(
        String feeCode,
        BigDecimal newPrice,
        String effectiveDate,
        String terminationDate,
        String description) {

    private static final Pattern FEE_CODE = Pattern.compile("[A-Za-z0-9_]{1,12}");

    public FeeScheduleSelectedChange {
        // Reject null upfront with a clear message rather than NPEing inside
        // toPlainString() — every caller path supplies a parsed BigDecimal,
        // but a future caller passing null would otherwise crash with no
        // useful diagnostic.
        java.util.Objects.requireNonNull(newPrice, "newPrice must not be null");
        if (feeCode == null || !FEE_CODE.matcher(feeCode).matches()) {
            throw new IllegalArgumentException("Expected an ASCII fee code with 1 to 12 letters, digits or underscores");
        }
        newPrice = BillingMoney.amount(newPrice.toPlainString());
    }

    /**
     * Parse one selected preview row posted back from the legacy review form.
     *
     * <p>The posted text comes from the browser, so both dates are checked here, before any row
     * is applied: the apply step compares and stores them (#7154 D3), and a date that is not an
     * OHIP {@code yyyyMMdd} date must be refused as an invalid row the page names, not fail
     * inside the apply transaction. A blank effective date keeps its legacy meaning (today).</p>
     *
     * @throws IllegalArgumentException when a posted field has an invalid fee code, amount or date,
     *         or the submitted text does not have five fields
     */
    public static FeeScheduleSelectedChange fromSubmittedValue(String submittedValue) {
        // A caller without an import date leaves a blank start for the applying service to resolve.
        return fromSubmittedValue(submittedValue, null);
    }

    /** Resolve a submitted blank start against the request date supplied by the import service. */
    public static FeeScheduleSelectedChange fromSubmittedValue(String submittedValue, LocalDate today) {
        String[] fields = submittedValue == null ? new String[0] : submittedValue.split("\\|", 5);
        if (fields.length != 5) {
            throw new IllegalArgumentException("Expected selected fee schedule change with 5 fields");
        }
        String effectiveDate = fields[2];
        String trimmedEffectiveDate = effectiveDate.trim();
        String end = OhipScheduleDates.terminationDate(fields[3]);
        boolean blankStart = trimmedEffectiveDate.isEmpty()
                || Ascii.equalsIgnoreCase("null", trimmedEffectiveDate);
        if (!blankStart || today != null) {
            String start = BillingDates.ohipEffectiveDate(effectiveDate, today);
            OhipScheduleDates.validatePeriod(start, end);
            effectiveDate = start.replace("-", "");
        }
        return new FeeScheduleSelectedChange(
                fields[0],
                BillingMoney.amount(fields[1]),
                effectiveDate,
                fields[3],
                fields[4]);
    }
}
