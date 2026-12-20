/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.dhdr.validator;

import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrTransactionLogCommand;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads the filters of the two DHDR audit pages: the temporary consent unblock report and the
 * transaction log (plan section 11.5). Pure: it looks at the posted values and nothing else.
 *
 * <p>Every filter is optional. Dates are {@code yyyy-MM-dd}, the first no later than the last;
 * a patient number is a positive whole number; a last name is 1 to {@value #MAX_LAST_NAME}
 * letters, spaces, apostrophes, hyphens or periods, so that it can never widen the search with a
 * wildcard, and is read in composed form (NFC), as charts hold it; a user is a provider number; an outcome is an upper-case code; a reference is a
 * transaction identifier or support reference. A page number that cannot be read is page 0.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrAuditFilterValidator {

    /** The filters' names, which are also the names of their request parameters. */
    public static final String FROM = "from";
    public static final String TO = "to";
    public static final String DEMOGRAPHIC_NO = "demographicNo";
    public static final String LAST_NAME = "lastName";
    public static final String PAGE = "page";
    public static final String PROVIDER_NO = "providerNo";
    public static final String OUTCOME = "outcome";
    public static final String REFERENCE = "reference";
    public static final String DHDR_PAGE = "dhdrPage";
    public static final String CMS_PAGE = "cmsPage";

    /** The consent report's filters, in the order the page shows them. */
    public static final List<String> REPORT_FILTERS = List.of(LAST_NAME, DEMOGRAPHIC_NO, FROM, TO);

    /** The transaction log's filters, in the order the page shows them. */
    public static final List<String> LOG_FILTERS = List.of(FROM, TO, PROVIDER_NO, DEMOGRAPHIC_NO, OUTCOME, REFERENCE);

    /** The value is not of the form the filter takes. */
    public static final String INVALID = "INVALID";
    /** The first day is after the last. */
    public static final String FROM_AFTER_TO = "FROM_AFTER_TO";

    public static final int MAX_LAST_NAME = 64;
    public static final int MAX_PAGE = 1_000_000;

    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);
    /**
     * The last day a filter may name. The loaders read a "to" day up to the start of the next,
     * and that start must still fit a {@code DATETIME}, whose last day is 9999-12-31.
     */
    private static final LocalDate LATEST = LocalDate.of(9999, 12, 30);
    private static final Pattern WHOLE_NUMBER = Pattern.compile("^[0-9]{1,9}$");
    /**
     * A name begins with a letter; it may hold the marks of an accented letter, spaces, hyphens,
     * periods, and an apostrophe typed plainly or, as many keyboards and phones type it, curly
     * (U+2019). Nothing that widens the database's {@code LIKE}: no {@code %} and no {@code _}.
     */
    private static final Pattern LAST_NAME_TEXT = Pattern.compile("^\\p{L}[\\p{L}\\p{M} '\u2019.\\-]*$");
    private static final Pattern PROVIDER = Pattern.compile("^-?[A-Za-z0-9]{1,6}$");
    private static final Pattern OUTCOME_CODE = Pattern.compile("^[A-Z][A-Z0-9_]{0,39}$");
    private static final Pattern REFERENCE_TEXT = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$");
    private static final DateTimeFormatter ISO_DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    /**
     * One filter that could not be read.
     *
     * @param field String the filter
     * @param code  String {@link #INVALID} or {@link #FROM_AFTER_TO}
     */
    public record FilterError(String field, String code) {

        /** Requires both values. */
        public FilterError {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(code, "code");
        }
    }

    /**
     * Filters read from a request, or the reasons they could not be.
     *
     * @param command C the filters, or {@code null} when there are errors
     * @param errors  List&lt;FilterError&gt; the problems; empty when the filters can be used
     * @param <C>     the command type
     */
    public record Result<C>(C command, List<FilterError> errors) {

        /** Copies the list. */
        public Result {
            errors = errors == null ? List.of() : List.copyOf(errors);
        }

        /**
         * @return boolean whether the filters can be used
         */
        public boolean isValid() {
            return errors.isEmpty() && command != null;
        }
    }

    /**
     * @param posted Map&lt;String, String&gt; the posted values by filter name
     * @return Result&lt;DhdrConsentReportCommand&gt; the report's filters, or the problems
     */
    public Result<DhdrConsentReportCommand> consentReport(Map<String, String> posted) {
        Objects.requireNonNull(posted, "posted");
        List<FilterError> errors = new ArrayList<>();
        LocalDate[] period = period(posted, errors);
        Integer demographicNo = positive(posted, DEMOGRAPHIC_NO, errors);
        // A name typed with separate accent marks (pasted from a PDF, or typed on some systems) is
        // composed first: charts hold composed letters, and the database's LIKE compares one
        // character at a time, so a separate mark would never match one.
        String lastName = matching(LAST_NAME, composed(posted.get(LAST_NAME)), LAST_NAME_TEXT, MAX_LAST_NAME,
                errors);
        if (!errors.isEmpty()) {
            return new Result<>(null, errors);
        }
        return new Result<>(new DhdrConsentReportCommand(period[0], period[1], demographicNo, lastName,
                page(posted.get(PAGE))), List.of());
    }

    /**
     * @param posted Map&lt;String, String&gt; the posted values by filter name
     * @return Result&lt;DhdrTransactionLogCommand&gt; the log's filters, or the problems
     */
    public Result<DhdrTransactionLogCommand> transactionLog(Map<String, String> posted) {
        Objects.requireNonNull(posted, "posted");
        List<FilterError> errors = new ArrayList<>();
        LocalDate[] period = period(posted, errors);
        String providerNo = matching(PROVIDER_NO, posted.get(PROVIDER_NO), PROVIDER, 7, errors);
        Integer demographicNo = positive(posted, DEMOGRAPHIC_NO, errors);
        String outcome = matching(OUTCOME, posted.get(OUTCOME), OUTCOME_CODE, 40, errors);
        String reference = matching(REFERENCE, posted.get(REFERENCE), REFERENCE_TEXT, 128, errors);
        if (!errors.isEmpty()) {
            return new Result<>(null, errors);
        }
        return new Result<>(new DhdrTransactionLogCommand(period[0], period[1], providerNo, demographicNo, outcome,
                reference, page(posted.get(DHDR_PAGE)), page(posted.get(CMS_PAGE))), List.of());
    }

    private static LocalDate[] period(Map<String, String> posted, List<FilterError> errors) {
        LocalDate from = day(posted, FROM, errors);
        LocalDate to = day(posted, TO, errors);
        if (from != null && to != null && from.isAfter(to)) {
            errors.add(new FilterError(FROM, FROM_AFTER_TO));
        }
        return new LocalDate[] {from, to};
    }

    private static LocalDate day(Map<String, String> posted, String field, List<FilterError> errors) {
        String value = trimmed(posted.get(field));
        if (value == null) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(value, ISO_DAY);
            if (date.isBefore(EARLIEST) || date.isAfter(LATEST)) {
                errors.add(new FilterError(field, INVALID));
                return null;
            }
            return date;
        } catch (DateTimeParseException notADate) {
            errors.add(new FilterError(field, INVALID));
            return null;
        }
    }

    private static Integer positive(Map<String, String> posted, String field, List<FilterError> errors) {
        String value = trimmed(posted.get(field));
        if (value == null) {
            return null;
        }
        if (!WHOLE_NUMBER.matcher(value).matches() || Integer.parseInt(value) < 1) {
            errors.add(new FilterError(field, INVALID));
            return null;
        }
        return Integer.valueOf(value);
    }

    private static String matching(String field, String raw, Pattern pattern, int maxLength,
            List<FilterError> errors) {
        String value = trimmed(raw);
        if (value == null) {
            return null;
        }
        if (value.length() > maxLength || !pattern.matcher(value).matches()) {
            errors.add(new FilterError(field, INVALID));
            return null;
        }
        return value;
    }

    /** The value in Unicode's composed form (NFC), or {@code null}. */
    // FindSecBugs IMPROPER_UNICODE: NFC composition of an administrator's audit search text so it matches stored text written the same way; it narrows a report, not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "NFC composition of an administrator's audit search text so it matches stored text written the same way; it narrows a report, not a security or authorization decision")
    private static String composed(String value) {
        return value == null ? null : Normalizer.normalize(value, Normalizer.Form.NFC);
    }

    private static int page(String raw) {
        String value = trimmed(raw);
        if (value == null || !WHOLE_NUMBER.matcher(value).matches()) {
            return 0;
        }
        return Math.min(Integer.parseInt(value), MAX_PAGE);
    }

    private static String trimmed(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
