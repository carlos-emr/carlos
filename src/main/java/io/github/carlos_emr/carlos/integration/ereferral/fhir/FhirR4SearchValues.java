/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.fhir;

import io.github.carlos_emr.carlos.demographic.data.DemographicIdentitySearch.BirthDate;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads the value of a FHIR search parameter. A comma separates alternatives, a bar the system from the code, and a
 * backslash before one of them makes it an ordinary character.
 *
 * @see <a href="https://hl7.org/fhir/R4/search.html#combining">FHIR R4 search, composite search parameters</a>
 * @since 2026-12-25
 */
public final class FhirR4SearchValues {

    private static final Pattern DATE = Pattern.compile("(?:eq)?([0-9]{4})(?:-([0-9]{2})(?:-([0-9]{2}))?)?");

    /** One alternative of a token parameter. The system is {@code null} when any will do, and empty for none. */
    public record Token(String system, String value) {
    }

    private FhirR4SearchValues() {
    }

    /** @return List the alternatives in the order sent, without blank and repeated ones */
    public static List<String> alternatives(String raw) {
        return split(raw, ',').stream().map(FhirR4SearchValues::unescape).map(String::trim)
                .filter(value -> !value.isEmpty()).distinct().toList();
    }

    /** @return List the alternatives that have a value, in the order sent */
    public static List<Token> tokens(String raw) {
        List<Token> tokens = new ArrayList<>();
        for (String alternative : split(raw, ',')) {
            List<String> parts = split(alternative, '|');
            String system = parts.size() < 2 ? null : unescape(parts.getFirst()).trim();
            String value = unescape(String.join("|", parts.subList(system == null ? 0 : 1, parts.size()))).trim();
            if (!value.isEmpty()) {
                tokens.add(new Token(system, value));
            }
        }
        return tokens;
    }

    /** @return Set the codes asked for. One of another system is none of the codes that are returned. */
    public static Set<String> codes(String raw, String system) {
        return tokens(raw).stream().filter(token -> token.system() == null || token.system().equals(system))
                .map(token -> token.value().toLowerCase(Locale.ROOT)).collect(Collectors.toUnmodifiableSet());
    }

    /**
     * @return List the dates asked for
     * @throws DateTimeException when one is no date, or asks for earlier or later ones, which is not supported
     */
    public static List<BirthDate> birthDates(String raw) {
        return alternatives(raw).stream().map(FhirR4SearchValues::birthDate).toList();
    }

    private static BirthDate birthDate(String value) {
        Matcher date = DATE.matcher(value);
        if (!date.matches()) {
            throw new DateTimeException("not a date");
        }
        int year = Integer.parseInt(date.group(1));
        if (date.group(2) == null) {
            return new BirthDate(year, null, null);
        }
        YearMonth month = YearMonth.of(year, Integer.parseInt(date.group(2)));
        if (date.group(3) == null) {
            return new BirthDate(year, month.getMonthValue(), null);
        }
        LocalDate day = month.atDay(1).withDayOfMonth(Integer.parseInt(date.group(3)));
        return new BirthDate(year, day.getMonthValue(), day.getDayOfMonth());
    }

    /** Splits at the separator, but not where a backslash stands before it. The backslashes stay. */
    private static List<String> split(String raw, char separator) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                part.append(c).append(raw.charAt(++i));
            } else if (c == separator) {
                parts.add(part.toString());
                part.setLength(0);
            } else {
                part.append(c);
            }
        }
        parts.add(part.toString());
        return parts;
    }

    private static String unescape(String part) {
        return part.replaceAll("\\\\([$,|\\\\])", "$1");
    }
}
