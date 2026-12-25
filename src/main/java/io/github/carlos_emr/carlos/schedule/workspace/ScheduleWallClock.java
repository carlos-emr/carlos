/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import io.github.carlos_emr.carlos.util.ConversionUtils;

/**
 * Converts between the appointment table's wall-clock columns and the Schedule Workspace's
 * offset-free ISO times (#7452).
 *
 * <p>An appointment stores its date and its first and last minute: a 15-minute visit at 09:00 is
 * {@code 09:00:00} to {@code 09:14:00}. The calendar works with an exclusive end, so a read adds a
 * minute ({@code 09:15}) and a write takes it off again. A visit ending at {@code 23:59} therefore
 * ends at midnight, the start of the next day. All times are wall-clock times with no zone, as the
 * legacy schedule shows them. The page keeps each in the UTC fields of a date and tells the calendar
 * {@code timeZone: 'UTC'}, so no time is read on the browser's own clock.</p>
 *
 * @since 2026-12-21
 */
public final class ScheduleWallClock {

    private static final DateTimeFormatter ISO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    private ScheduleWallClock() {
    }

    /**
     * @param date a calendar date
     * @return the same date as a {@link Date} at local midnight, for DAO parameters
     */
    public static Date date(LocalDate date) {
        return Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    /**
     * @param date a date column value
     * @return its calendar date, or {@code null} for {@code null}
     */
    public static LocalDate localDate(Date date) {
        if (date == null) {
            return null;
        }
        if (date instanceof java.sql.Date sqlDate) {
            return sqlDate.toLocalDate();
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }

    /**
     * @param time a time column value
     * @return its time of day to the minute, or {@code null} for {@code null}
     */
    public static LocalTime localTime(Date time) {
        if (time == null) {
            return null;
        }
        LocalTime value = time instanceof java.sql.Time sqlTime
                ? sqlTime.toLocalTime()
                : time.toInstant().atZone(ZoneId.systemDefault()).toLocalTime();
        return value.truncatedTo(ChronoUnit.MINUTES);
    }

    /**
     * @param time a time of day
     * @return the value the appointment's time columns store for it ({@code HH:mm:ss})
     */
    public static Date time(LocalTime time) {
        return ConversionUtils.fromTimeString(time.truncatedTo(ChronoUnit.MINUTES).toString() + ":00");
    }

    /**
     * @param dateTime a wall-clock date and time
     * @return the offset-free ISO form the calendar reads, {@code yyyy-MM-ddTHH:mm:ss}
     */
    public static String iso(LocalDateTime dateTime) {
        return ISO.format(dateTime);
    }

    /**
     * @param value an offset-free ISO date-time, {@code yyyy-MM-ddTHH:mm[:00]}
     * @return the date-time, or {@code null} when it is not one or is not a whole minute (seconds are
     *         refused, never dropped: the time columns hold minutes, and a dropped second would turn a
     *         one-second interval into a stored minute)
     */
    public static LocalDateTime parse(String value) {
        if (value == null || value.length() < 16 || value.length() > 19) {
            return null;
        }
        try {
            LocalDateTime parsed = LocalDateTime.parse(value);
            return wholeMinute(parsed) ? parsed : null;
        } catch (java.time.format.DateTimeParseException invalid) {
            return null;
        }
    }

    /**
     * The interval the calendar draws for a stored appointment.
     *
     * @param date  the appointment date
     * @param start the stored first minute
     * @param end   the stored last minute (inclusive)
     * @return the interval: one whose end is before its start runs past midnight and ends on the next
     *         date, as booking reads it ({@link #occupied}). {@code valid} is {@code false} when a
     *         stored time is missing, in which case the interval is a one-minute marker at the start
     *         (or midnight) so the row can still be found and repaired
     */
    public static Interval read(LocalDate date, LocalTime start, LocalTime end) {
        if (date == null) {
            throw new IllegalArgumentException("appointment date required");
        }
        if (start == null || end == null) {
            LocalDateTime at = date.atTime(start == null ? LocalTime.MIDNIGHT : start);
            return new Interval(at, at.plusMinutes(1), false);
        }
        LocalDate last = end.isBefore(start) ? date.plusDays(1) : date;
        return new Interval(date.atTime(start), last.atTime(end).plusMinutes(1), true);
    }

    /**
     * The part of a stored appointment that occupies a day, as booking reads it
     * ({@code ScheduleManagerImpl.occupiedMinutes}).
     *
     * <p>Booking, REST and the SOAP reservation all treat a stored end before the start as a visit
     * that runs past midnight: it occupies its own date from the start to midnight, and the next
     * date from midnight through the stored end. A move must meet the same rows a booking would, so
     * an overlap check reads them this way. A row without a start or an end takes its whole date there,
     * because nobody can say which part is free, although {@link #read} draws it as a marker.</p>
     *
     * @param day     the day being checked
     * @param rowDate the stored appointment date
     * @param start   the stored first minute
     * @param end     the stored last minute (inclusive)
     * @return the occupied interval on {@code day}; empty when the row does not occupy that day
     */
    public static java.util.Optional<Interval> occupied(LocalDate day, LocalDate rowDate, LocalTime start,
                                                       LocalTime end) {
        if (day == null || rowDate == null) {
            return java.util.Optional.empty();
        }
        boolean overnight = start != null && end != null && end.isBefore(start);
        if (rowDate.equals(day)) {
            boolean incomplete = start == null || end == null;
            return java.util.Optional.of(overnight || incomplete
                    ? new Interval(day.atTime(incomplete ? LocalTime.MIDNIGHT : start), day.plusDays(1).atStartOfDay(), true)
                    : read(day, start, end));
        }
        if (overnight && rowDate.plusDays(1).equals(day)) {
            return java.util.Optional.of(new Interval(day.atStartOfDay(), day.atTime(end).plusMinutes(1), true));
        }
        return java.util.Optional.empty();
    }

    /**
     * The stored columns for an interval the calendar sends back.
     *
     * @param start the first minute
     * @param end   the exclusive end
     * @return the stored date, first and last minute; empty when the interval is not on one date,
     *         is shorter than a minute, or is not whole minutes
     */
    public static java.util.Optional<Stored> write(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null || !end.isAfter(start) || !wholeMinute(start) || !wholeMinute(end)) {
            return java.util.Optional.empty();
        }
        LocalDateTime last = end.minusMinutes(1);
        if (!last.toLocalDate().equals(start.toLocalDate()) || last.isBefore(start)) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new Stored(start.toLocalDate(), start.toLocalTime(), last.toLocalTime()));
    }

    /** The time columns hold whole minutes; a value with seconds would be silently truncated. */
    private static boolean wholeMinute(LocalDateTime value) {
        return value.getSecond() == 0 && value.getNano() == 0;
    }

    /**
     * A drawn interval.
     *
     * @param start the first minute
     * @param end   the exclusive end
     * @param valid whether it came from consistent stored times
     */
    public record Interval(LocalDateTime start, LocalDateTime end, boolean valid) {

        /** @return whether it goes on after the midnight that ends the day it starts */
        public boolean overnight() {
            return end.isAfter(start.toLocalDate().plusDays(1).atStartOfDay());
        }

        /** @return the minute of the day it starts, 0 to 1439 */
        public int firstMinute() {
            return start.getHour() * 60 + start.getMinute();
        }

        /** @return the last minute it takes of the day it starts, 0 to 1439 */
        public int lastMinute() {
            return end.toLocalDate().isAfter(start.toLocalDate()) ? 1439 : end.getHour() * 60 + end.getMinute() - 1;
        }
    }

    /**
     * Stored appointment columns.
     *
     * @param date  {@code appointment_date}
     * @param start {@code start_time}
     * @param end   {@code end_time}, the last minute
     */
    public record Stored(LocalDate date, LocalTime start, LocalTime end) {
    }
}
