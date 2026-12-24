/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Date;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the times in HL7 messages, and parses the observation times HL7 message handlers hand back.
 *
 * <p>Kept free of Spring and DAO dependencies so display code (grids, comparators) can read a
 * handler time without loading the legacy result readers.
 *
 * @since 2026-11-10
 */
public final class ObservationTime {
    /** HL7 v2.3.1 TS: YYYY[MM[DD[HH[MM[SS[.S[S[S[S]]]]]]]]][+/-ZZZZ]. */
    private static final Pattern HL7_TIME =
            Pattern.compile("(\\d{4}(?:\\d{2}){0,5})(?:(?<=\\d{14})\\.\\d{1,4})?([+-]\\d{4})?");
    private static final DateTimeFormatter HL7_DIGITS =
            DateTimeFormatter.ofPattern("uuuuMMddHHmmss").withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter DISPLAYED = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss");

    private ObservationTime() { }

    /**
     * Shows an HL7 time in the time zone of this server, as precisely as it was sent but without
     * fractions of a second.
     *
     * @return empty when nothing was sent or when the text is not an HL7 time, so that a caller can
     *         turn to the next best time and never shows a date that the laboratory did not send
     */
    public static String display(String hl7Time) {
        Matcher time = HL7_TIME.matcher(hl7Time == null ? "" : hl7Time.trim());
        if (!time.matches()) return "";
        String digits = time.group(1);
        String offset = time.group(2);
        try {
            // Some systems write the midnight that ends a day as 24:00 of that day.
            boolean endOfDay = digits.matches("\\d{8}24(?:00){0,2}");
            String known = endOfDay ? digits.substring(0, 8) : digits;
            // What was not sent is filled in to read the value and cut off again when it is shown.
            LocalDateTime sent = LocalDateTime.parse(known + "00000101000000".substring(known.length()), HL7_DIGITS)
                    .plusDays(endOfDay ? 1 : 0);
            ZoneId here = ZoneId.systemDefault();
            // The offset tells the moment of a time of day. A date on its own stays the date that was sent.
            var moment = offset == null || digits.length() <= 8
                    ? sent.atZone(here) : sent.atOffset(ZoneOffset.of(offset)).atZoneSameInstant(here);
            // One separator is shown before every field after the year.
            return DISPLAYED.format(moment).substring(0, digits.length() + digits.length() / 2 - 2);
        } catch (DateTimeException notATime) {
            return "";
        }
    }

    /**
     * The digits of an HL7 time that carries a fraction of a second or an offset, in the time zone of
     * this server, for the message parsers that read a time only as {@code YYYYMMDD[HH[MM[SS]]]}.
     *
     * @return the value as it was sent when it is digits alone, is less than a date or is not an HL7 time
     */
    public static String serverDigits(String hl7Time) {
        return isQualifiedDate(hl7Time) ? display(hl7Time).replaceAll("\\D", "") : hl7Time;
    }

    /**
     * The date alone of an HL7 time that carries a fraction of a second or an offset. A birth date is a
     * calendar day: converted to another time zone it could become the day before or after.
     *
     * @return the value as it was sent when it is digits alone, is less than a date or is not an HL7 time
     */
    public static String dateDigits(String hl7Time) {
        return isQualifiedDate(hl7Time) ? hl7Time.trim().substring(0, 8) : hl7Time;
    }

    private static boolean isQualifiedDate(String hl7Time) {
        return hl7Time != null && !hl7Time.matches("\\d*") && display(hl7Time).length() >= "yyyy-MM-dd".length();
    }

    /**
     * Observation-time layouts the HL7 message parsers hand back. HL7 OBR-7 may carry 14 digits (with
     * seconds), 12 (no seconds), 10 (hour only) or 8 (date only), and the parsers (e.g.
     * {@code CMLHandler.formatDateTime}, {@code DefaultGenericHandler}) render them as these shapes.
     */
    private static final String[] PATTERNS = {
            "yyyy-MM-dd HH:mm:ss", "yyyy-MM-dd HH:mm", "yyyy-MM-dd HH", "yyyy-MM-dd"};

    /**
     * Parses a handler-formatted observation time, accepting a missing seconds, minutes or time
     * component so a result observed in the past is never re-dated to the moment it was filed
     * (issue #4619). Each layout must match the whole value and be a real calendar time, so a short
     * layout can never silently swallow the date prefix of a longer or malformed value.
     *
     * @param observationDate the handler's formatted timestamp, may be null
     * @return the parsed instant, or {@code null} when no supported layout matches
     */
    public static Date parse(String observationDate) {
        if (observationDate == null) {
            return null;
        }
        String trimmed = observationDate.trim();
        for (String pattern : PATTERNS) {
            // SimpleDateFormat is not thread-safe, so build one per call.
            SimpleDateFormat format = new SimpleDateFormat(pattern);
            format.setLenient(false);
            ParsePosition position = new ParsePosition(0);
            Date parsed = format.parse(trimmed, position);
            if (parsed != null && position.getIndex() == trimmed.length()) {
                return parsed;
            }
        }
        return null;
    }
}
