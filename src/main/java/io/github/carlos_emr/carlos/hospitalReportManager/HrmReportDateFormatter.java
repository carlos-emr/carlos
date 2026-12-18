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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import javax.xml.datatype.XMLGregorianCalendar;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.DateFullOrPartial;

/**
 * Date extraction and formatting utilities for OntarioMD HRM reports.
 *
 * @since 2026-12-18
 */
public final class HrmReportDateFormatter {

    private static final String OBSERVATION_DATE_PATTERN = "EEE MMM dd HH:mm:ss z yyyy";
    private static final String ISO_TIMESTAMP_PATTERN = "yyyy-MM-dd HH:mm:ss";

    private HrmReportDateFormatter() {
    }

    /**
     * Selects the most specific populated temporal component from an OntarioMD
     * {@link DateFullOrPartial} value.
     *
     * @param dfp OntarioMD partial-or-full date container (nullable)
     * @return first non-null of {@code dateTime}, {@code fullDate}, {@code yearMonth},
     *         {@code yearOnly}, or {@code null} when absent
     */
    public static XMLGregorianCalendar selectCalendar(DateFullOrPartial dfp) {
        if (dfp == null) {
            return null;
        }
        if (dfp.getDateTime() != null) {
            return dfp.getDateTime();
        }
        if (dfp.getFullDate() != null) {
            return dfp.getFullDate();
        }
        if (dfp.getYearMonth() != null) {
            return dfp.getYearMonth();
        }
        return dfp.getYearOnly();
    }

    /**
     * Formats an observation or event calendar using {@value #OBSERVATION_DATE_PATTERN}
     * in the calendar's own time zone.
     *
     * @param calendar source calendar (nullable)
     * @return formatted date string, or {@code ""} when {@code calendar} is {@code null}
     */
    public static String formatObservationDate(Calendar calendar) {
        if (calendar == null) {
            return "";
        }
        SimpleDateFormat formatter = new SimpleDateFormat(OBSERVATION_DATE_PATTERN, Locale.ENGLISH);
        formatter.setTimeZone(calendar.getTimeZone());
        return formatter.format(calendar.getTime());
    }

    /**
     * Formats a stored database timestamp in ISO-like {@value #ISO_TIMESTAMP_PATTERN} order
     * for display and chronological string sorting.
     *
     * @param date stored timestamp (nullable)
     * @return formatted timestamp, or {@code ""} when {@code date} is {@code null}
     */
    public static String formatIsoTimestamp(Date date) {
        if (date == null) {
            return "";
        }
        SimpleDateFormat formatter = new SimpleDateFormat(ISO_TIMESTAMP_PATTERN, Locale.ROOT);
        return formatter.format(date);
    }

    /**
     * Formats a {@code [year, month, day]} date-of-birth list as {@code YYYY-MM-DD}.
     *
     * @param parts three-element year/month/day list
     * @return formatted {@code YYYY-MM-DD} string, or {@code ""} if incomplete
     */
    public static String formatDateOfBirth(List<Integer> parts) {
        if (parts == null || parts.size() < 3) {
            return "";
        }
        return String.format(Locale.ROOT, "%d-%02d-%02d", parts.get(0), parts.get(1), parts.get(2));
    }
}
