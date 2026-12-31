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
package io.github.carlos_emr.carlos.integration.oneid.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;

/**
 * The filters of the gateway log, read from the form. Days are UTC.
 *
 * <p>A date or patient number that cannot be read is never left out of the search: the list would
 * then hold other patients' calls while the box still shows the one that was asked for. Such a
 * search {@linkplain #refused() is refused}, and {@code errors} holds the text key for each field.</p>
 */
record OneIdGatewayLogSearch(String providerNo, Integer demographicNo, String serviceCode, String outcomeCategory,
        String ref, LocalDate from, LocalDate to, int page, Map<String, String> errors) {

    private static final int DEFAULT_LOOKBACK_DAYS = 7;
    private static final int MAX_WINDOW_DAYS = 90;
    private static final String INVALID = "oneid.admin.gatewayLog.filterInvalid";
    private static final String FROM_AFTER_TO = "oneid.admin.gatewayLog.filterFromAfterTo";
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    /** Days outside these limits do not fit the search bounds a DATETIME column can be compared with. */
    private static final LocalDate FIRST_DAY = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 30);

    static OneIdGatewayLogSearch of(OneIdGatewayLogFilterForm typed, LocalDate today) {
        Map<String, String> refusals = new LinkedHashMap<>();
        String clinician = StringUtils.trimToNull(typed.providerNo());
        Integer patient = patientNumber(typed.demographicNo(), refusals);
        String reference = StringUtils.trimToNull(typed.ref());
        LocalDate firstDay = day("fromDate", typed.fromDate(), refusals);
        LocalDate lastDay = day("toDate", typed.toDate(), refusals);
        if (firstDay != null && lastDay != null && firstDay.isAfter(lastDay)) {
            refusals.put("fromDate", FROM_AFTER_TO);
        }
        // Without one of these three filters the search keeps to a range of the index on started_at:
        // a filter for the service or the outcome alone would read the whole table.
        if (refusals.isEmpty() && clinician == null && patient == null && reference == null) {
            lastDay = lastDay == null ? today : lastDay;
            firstDay = firstDay == null ? lastDay.minusDays(DEFAULT_LOOKBACK_DAYS) : firstDay;
            LocalDate earliest = lastDay.minusDays(MAX_WINDOW_DAYS);
            firstDay = firstDay.isBefore(earliest) ? earliest : firstDay;
        }
        return new OneIdGatewayLogSearch(clinician, patient, StringUtils.trimToNull(typed.serviceCode()),
                StringUtils.trimToNull(typed.outcomeCategory()), reference, firstDay, lastDay, OneIdLogPaging.pageNumber(typed.page()),
                refusals);
    }

    boolean refused() {
        return !errors.isEmpty();
    }

    Instant start() {
        return from == null ? null : from.atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    /** The last moment of the last day. */
    Instant end() {
        return to == null ? null : to.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1);
    }

    private static Integer patientNumber(String typed, Map<String, String> errors) {
        String raw = StringUtils.trimToNull(typed);
        if (raw == null) {
            return null;
        }
        int number = OneIdLogPaging.wholeNumber(raw, 0);
        if (number < 1) {
            errors.put("demographicNo", INVALID);
            return null;
        }
        return number;
    }

    private static LocalDate day(String field, String typed, Map<String, String> errors) {
        String raw = StringUtils.trimToNull(typed);
        if (raw == null) {
            return null;
        }
        try {
            LocalDate day = LocalDate.parse(raw, DAY);
            if (!day.isBefore(FIRST_DAY) && !day.isAfter(LAST_DAY)) {
                return day;
            }
        } catch (DateTimeParseException _) {
            // Named below, like a day outside the limits.
        }
        errors.put(field, INVALID);
        return null;
    }
}
