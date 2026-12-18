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
import java.util.Comparator;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.OptionalLong;
import javax.xml.datatype.DatatypeConstants;
import javax.xml.datatype.XMLGregorianCalendar;

import io.github.carlos_emr.carlos.hospitalReportManager.xsd.DateFullOrPartial;

/**
 * Null-safe date extraction, formatting, and strictly transitive version-recency ordering
 * for OntarioMD HRM reports.
 *
 * @since 2026-12-18
 */
public final class HrmReportDateFormatter {

    private static final String OBSERVATION_DATE_PATTERN = "EEE MMM dd HH:mm:ss z yyyy";

    private HrmReportDateFormatter() {
    }

    /**
     * Immutable version candidate compared by the strictly transitive recency comparator.
     *
     * @param documentId      HRM document ID
     * @param messageUniqueId caret-delimited OntarioMD {@code MessageUniqueID}
     * @param resultStatus    HRM result status code (e.g., {@code "S"}, {@code "P"}, {@code "C"})
     */
    public record VersionCandidate(Integer documentId, String messageUniqueId, String resultStatus) {
    }

    /**
     * Strictly transitive comparator ordering newer / preferred HRM versions FIRST (descending):
     * <ol>
     *   <li>Parsed 6th caret-delimited field (index 5) of {@code messageUniqueId} as a {@code long}
     *       (present timestamp beats absent; higher numeric timestamp wins).</li>
     *   <li>Non-cancelled status beats cancelled ({@code "C"}).</li>
     *   <li>Higher {@code documentId} wins.</li>
     * </ol>
     */
    public static final Comparator<VersionCandidate> NEWEST_FIRST = (a, b) -> {
        if (a == b) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        OptionalLong tsA = extractMessageTimestamp(a.messageUniqueId());
        OptionalLong tsB = extractMessageTimestamp(b.messageUniqueId());
        if (tsA.isPresent() != tsB.isPresent()) {
            return tsA.isPresent() ? -1 : 1;
        }
        if (tsA.isPresent()) {
            int cmp = Long.compare(tsB.getAsLong(), tsA.getAsLong());
            if (cmp != 0) {
                return cmp;
            }
        }
        boolean cancelledA = "C".equalsIgnoreCase(a.resultStatus());
        boolean cancelledB = "C".equalsIgnoreCase(b.resultStatus());
        if (cancelledA != cancelledB) {
            return cancelledA ? 1 : -1;
        }
        int idA = a.documentId() == null ? Integer.MIN_VALUE : a.documentId();
        int idB = b.documentId() == null ? Integer.MIN_VALUE : b.documentId();
        return Integer.compare(idB, idA);
    };

    public static OptionalLong extractMessageTimestamp(String messageUniqueId) {
        if (messageUniqueId == null || messageUniqueId.isBlank()) {
            return OptionalLong.empty();
        }
        String[] parts = messageUniqueId.split("\\^", -1);
        if (parts.length <= 5) {
            return OptionalLong.empty();
        }
        String field = parts[5].trim();
        if (field.isEmpty()) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of(Long.parseLong(field));
        } catch (NumberFormatException ex) {
            return OptionalLong.empty();
        }
    }

    public static XMLGregorianCalendar extractXmlCalendar(DateFullOrPartial source) {
        if (source == null) {
            return null;
        }
        if (source.getDateTime() != null) {
            return source.getDateTime();
        }
        if (source.getFullDate() != null) {
            return source.getFullDate();
        }
        if (source.getYearMonth() != null) {
            return source.getYearMonth();
        }
        return source.getYearOnly();
    }

    public static Calendar toCalendar(DateFullOrPartial source) {
        XMLGregorianCalendar xmlCal = extractXmlCalendar(source);
        if (xmlCal == null || xmlCal.getYear() == DatatypeConstants.FIELD_UNDEFINED) {
            return null;
        }
        return xmlCal.toGregorianCalendar();
    }

    public static String formatCalendar(Calendar cal) {
        if (cal == null) {
            return "";
        }
        SimpleDateFormat fmt = new SimpleDateFormat(OBSERVATION_DATE_PATTERN, Locale.ENGLISH);
        fmt.setTimeZone(cal.getTimeZone());
        return fmt.format(cal.getTime());
    }

    public static String formatIsoFullDate(DateFullOrPartial source) {
        XMLGregorianCalendar xmlCal = extractXmlCalendar(source);
        if (xmlCal == null) {
            return "";
        }
        int year = xmlCal.getYear();
        int month = xmlCal.getMonth();
        int day = xmlCal.getDay();
        if (year == DatatypeConstants.FIELD_UNDEFINED
                || month == DatatypeConstants.FIELD_UNDEFINED
                || day == DatatypeConstants.FIELD_UNDEFINED) {
            return "";
        }
        return String.format(Locale.ROOT, "%d-%02d-%02d", year, month, day);
    }

    public static Date toDate(Calendar cal) {
        return cal == null ? null : cal.getTime();
    }

    public static Calendar toGregorianOrNull(XMLGregorianCalendar xmlCal) {
        if (xmlCal == null || xmlCal.getYear() == DatatypeConstants.FIELD_UNDEFINED) {
            return null;
        }
        GregorianCalendar cal = xmlCal.toGregorianCalendar();
        return cal;
    }
}
