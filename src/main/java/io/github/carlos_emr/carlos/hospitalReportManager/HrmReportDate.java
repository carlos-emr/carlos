/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ResourceBundle;

/**
 * The date of a hospital report as a reader may see it.
 *
 * <p>The database always holds a full date, because the lists sort and search by it: the first day of the year or month
 * when the hospital wrote only that, and a time of receipt when it wrote no date. The report itself tells how much of
 * the stored date is the hospital's.</p>
 *
 * @since 2026-12-25
 */
public final class HrmReportDate {

    private HrmReportDate() {
    }

    /**
     * Returns the part of the date that the hospital gave.
     *
     * @param document HRMDocument the stored report
     * @param report   HRMReport its parsed file, or {@code null} when that cannot be read
     * @param fullDate DateFormat for a report whose day is known
     * @return String the formatted date, a year ({@code "2018"}), a month ({@code "2018-07"}), or {@code ""} when the
     *         hospital gave no date
     */
    public static String text(HRMDocument document, HRMReport report, DateFormat fullDate) {
        Date stored = document.getReportDate();
        if (report == null) {
            // Without the file only a stored time of receipt can be told from a date of the hospital.
            return stored == null || isSameSecond(stored, document.getTimeReceived()) ? "" : fullDate.format(stored);
        }
        HRMReport.StatedDate stated = report.getStatedDate();
        if (stated == null) {
            return "";
        }
        if (stated.partial() != null) {
            return stated.partial();
        }
        return fullDate.format(stored == null ? stated.start().getTime() : stored);
    }

    /**
     * As {@link #text}, but says that the date is unknown instead of returning nothing.
     *
     * @param document HRMDocument the stored report
     * @param report   HRMReport its parsed file, or {@code null} when that cannot be read
     * @param fullDate DateFormat for a report whose day is known
     * @param locale   Locale the reader's language, or {@code null} for English
     * @return String text for the reader, never empty
     */
    public static String textOrUnknown(HRMDocument document, HRMReport report, DateFormat fullDate, Locale locale) {
        String text = text(document, report, fullDate);
        return text.isEmpty()
                ? ResourceBundle.getBundle("oscarResources", locale == null ? Locale.ENGLISH : locale)
                        .getString("hrm.version.unknownDate")
                : text;
    }

    /**
     * Returns the full date by which the lists order a report; not for display.
     *
     * @param document HRMDocument the stored report
     * @param report   HRMReport its parsed file, or {@code null} when that cannot be read
     * @return Date the stored date, else the first moment of the hospital's date, or {@code null}
     */
    public static Date order(HRMDocument document, HRMReport report) {
        if (document.getReportDate() != null || report == null || report.getStatedDate() == null) {
            return document.getReportDate();
        }
        return report.getStatedDate().start().getTime();
    }

    /** The database keeps whole seconds. */
    private static boolean isSameSecond(Date one, Date other) {
        return other != null && one.getTime() / 1000 == other.getTime() / 1000;
    }
}
