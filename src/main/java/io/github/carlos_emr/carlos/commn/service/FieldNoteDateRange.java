/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.commn.service;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/**
 * Strict, inclusive calendar dates converted to a database query interval.
 *
 * @param start inclusive start instant
 * @param endExclusive start of the day following the requested last day
 * @since 2026-10-02
 */
public record FieldNoteDateRange(Instant start, Instant endExclusive) {
    /**
     * Parses ISO calendar dates in the server's default time zone.
     *
     * @param startText first included date, in ISO yyyy-MM-dd format
     * @param endText last included date, in ISO yyyy-MM-dd format
     * @return inclusive start and exclusive end instants, including the entire last day
     * @throws IllegalArgumentException for missing, malformed, impossible, or reversed dates
     */
    public static FieldNoteDateRange parse(String startText, String endText) {
        return parseRange(startText, endText, ZoneId.systemDefault());
    }

    /**
     * Parse both calendar boundaries independently using the clinic's regional rules.
     *
     * @param startText first included ISO date
     * @param endText last included ISO date
     * @param zone named clinic region with calendar rules
     * @return half-open query interval, including short and long clinic days
     * @throws IllegalArgumentException for a fixed offset or invalid date range
     */
    public static FieldNoteDateRange parse(String startText, String endText, ZoneId zone) {
        if (zone.getRules().isFixedOffset()) {
            throw new IllegalArgumentException("Clinic reports require a regional time zone");
        }
        return parseRange(startText, endText, zone);
    }

    private static FieldNoteDateRange parseRange(String startText, String endText, ZoneId zone) {
        if (startText == null || endText == null) {
            throw new IllegalArgumentException("Missing report dates");
        }
        try {
            LocalDate start = LocalDate.parse(startText);
            LocalDate end = LocalDate.parse(endText);
            if (start.isAfter(end)) throw new IllegalArgumentException("Reversed report dates");
            return new FieldNoteDateRange(start.atStartOfDay(zone).toInstant(),
                    end.plusDays(1).atStartOfDay(zone).toInstant());
        } catch (DateTimeException ex) {
            throw new IllegalArgumentException("Invalid report dates", ex);
        }
    }

    /** @return a new mutable Date representing the inclusive query start */
    public Date startDate() {
        return Date.from(start);
    }

    /** @return a new mutable Date representing the exclusive query end */
    public Date endExclusiveDate() {
        return Date.from(endExclusive);
    }
}
