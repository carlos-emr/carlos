/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.temporal;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.ResolverStyle;
import java.time.temporal.ChronoField;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

/**
 * Parses the original EPSILON HL7 v2.3 TS time component before any display
 * formatting. No trimming, timezone inference, lenient rollover or precision
 * padding. The caller retains the original bytes, including invalid tokens.
 */
public final class EpsilonTimestampParser {
    private static final Pattern TOKEN = Pattern.compile(
            "(\\d{4}(?:\\d{2}){0,5})(?:\\.(\\d{1,4}))?([+-]\\d{4})?");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("uuuuMMdd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter CLOCK = new DateTimeFormatterBuilder()
            .appendPattern("uuuuMMddHHmmss")
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 4, true)
            .toFormatter(Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);

    private EpsilonTimestampParser() { }

    /**
     * Interpret an unformatted EPSILON timestamp at its source precision.
     * @param token original time component, null only if the field is absent
     * @param senderZone authoritative sender zone, empty if none is known
     * @return source precision and disposition, with an instant only for a resolved clock
     * @throws IllegalArgumentException if the sender zone is unnamed
     * @throws NullPointerException if the zone container is null
     */
    public static ClinicalMoment parse(String token, Optional<ZoneId> senderZone) {
        senderZone.ifPresent(ClinicZone::requireNamed);
        if (token == null) return ClinicalMoment.Unavailable.MISSING;
        if (token.isEmpty()) return ClinicalMoment.Unavailable.EMPTY;
        if ("\"\"".equals(token)) return ClinicalMoment.Unavailable.EXPLICIT_NULL;

        var match = TOKEN.matcher(token);
        if (!match.matches()) return ClinicalMoment.Unavailable.INVALID;
        String digits = match.group(1);
        String fraction = match.group(2);
        if (digits.startsWith("0000") || (fraction != null && digits.length() != 14)) {
            return ClinicalMoment.Unavailable.INVALID;
        }
        Optional<ZoneOffset> offset;
        LocalDateTime clock;
        try {
            offset = Optional.ofNullable(match.group(3)).map(ZoneOffset::of);
            // Keep the pilot within the offset range supported by the native CDS contract.
            if (offset.isPresent() && Math.abs(offset.get().getTotalSeconds()) > 14 * 3600) {
                return ClinicalMoment.Unavailable.INVALID;
            }
            if (digits.length() < 14) {
                ClinicalDate date = switch (digits.length()) {
                    case 4 -> ClinicalDate.of(Year.of(part(digits, 0, 4)));
                    case 6 -> ClinicalDate.of(YearMonth.of(part(digits, 0, 4), part(digits, 4, 6)));
                    default -> ClinicalDate.of(LocalDate.parse(digits.substring(0, 8), DAY));
                };
                return new ClinicalMoment.Partial(date, component(digits, 8), component(digits, 10), offset, senderZone);
            }
            clock = LocalDateTime.parse(fraction == null ? digits : digits + "." + fraction, CLOCK);
        } catch (DateTimeException _) {
            return ClinicalMoment.Unavailable.INVALID;
        }
        // Keep rule lookup and technical failures out of the invalid-input path.
        return new ClinicalMoment.Timed(clock, fraction == null ? 0 : fraction.length(), offset, senderZone);
    }

    private static OptionalInt component(String digits, int start) {
        return digits.length() > start ? OptionalInt.of(part(digits, start, start + 2)) : OptionalInt.empty();
    }

    private static int part(String digits, int start, int end) {
        return Integer.parseInt(digits, start, end, 10);
    }
}
