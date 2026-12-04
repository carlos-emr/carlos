/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.math.BigDecimal;

/**
 * Renders data in the limited set of literal positions in generated DRL.
 *
 * @since 2026-12-04
 */
public final class DrlLiteral {
    private static final int MAX_STRING_LENGTH = 4000;
    private static final int MAX_IDENTIFIER_LENGTH = 64;

    record Range(String lower, String upper) {
    }

    private DrlLiteral() {
    }

    public static String string(String value) {
        validateStringLength(value);
        StringBuilder literal = new StringBuilder(value.length() + 2).append('"');
        for (int i = 0; i < value.length(); i++) {
            char character = value.charAt(i);
            switch (character) {
                case '\\' -> literal.append("\\\\");
                case '"' -> literal.append("\\\"");
                case '\r' -> literal.append("\\r");
                case '\n' -> literal.append("\\n");
                case '\t' -> literal.append("\\t");
                default -> {
                    if (character < 0x20 || character == 0x7f) {
                        throw new InvalidRuleDefinitionException("Invalid rule string");
                    }
                    literal.append(character);
                }
            }
        }
        return literal.append('"').toString();
    }

    static void validateStringLength(String value) {
        if (value == null || value.length() > MAX_STRING_LENGTH) {
            throw new InvalidRuleDefinitionException("Invalid rule string");
        }
    }

    public static String number(String value) {
        String token = value == null ? "" : value.trim();
        if (!isNumberFrom(token, 0)) {
            throw new InvalidRuleDefinitionException("Invalid rule number");
        }
        double parsed = Double.parseDouble(token);
        if (!Double.isFinite(parsed) || (parsed == 0.0 && new BigDecimal(token).signum() != 0)) {
            throw new InvalidRuleDefinitionException("Rule number is outside the representable range");
        }
        return token;
    }

    static Range range(String value) {
        int lowerEnd = numberEnd(value, 0);
        int separator = skipRangeWhitespace(value, lowerEnd);
        if (lowerEnd == 0 || !isAt(value, separator, '-')) {
            return null;
        }
        int upperStart = skipRangeWhitespace(value, separator + 1);
        if (!isNumberFrom(value, upperStart)) {
            return null;
        }
        return new Range(value.substring(0, lowerEnd), value.substring(upperStart));
    }

    private static boolean isNumberFrom(String value, int start) {
        return start < value.length() && numberEnd(value, start) == value.length();
    }

    // Consume one numeric token without trying shorter versions of an already parsed part.
    private static int numberEnd(String value, int start) {
        int integerStart = isAt(value, start, '-') ? start + 1 : start;
        int end = digitsEnd(value, integerStart);
        if (end == integerStart) {
            return start;
        }
        if (isAt(value, end, '.')) {
            int fractionalStart = end + 1;
            end = digitsEnd(value, fractionalStart);
            if (end == fractionalStart) {
                return start;
            }
        }
        if (isAt(value, end, 'e') || isAt(value, end, 'E')) {
            return exponentEnd(value, end + 1, start);
        }
        return end;
    }

    private static int exponentEnd(String value, int start, int numberStart) {
        int firstDigit = isAt(value, start, '+') || isAt(value, start, '-') ? start + 1 : start;
        int end = digitsEnd(value, firstDigit);
        return end == firstDigit || end - firstDigit > 3 ? numberStart : end;
    }

    private static int digitsEnd(String value, int index) {
        while (index < value.length() && isDigit(value.charAt(index))) {
            index++;
        }
        return index;
    }

    private static int skipRangeWhitespace(String value, int index) {
        while (index < value.length() && isRangeWhitespace(value.charAt(index))) {
            index++;
        }
        return index;
    }

    private static boolean isRangeWhitespace(char character) {
        return character == ' ' || (character >= '\t' && character <= '\r');
    }

    private static boolean isAt(String value, int index, char character) {
        return index < value.length() && value.charAt(index) == character;
    }

    private static boolean isDigit(char character) {
        return character >= '0' && character <= '9';
    }

    public static String identifier(String value) {
        if (value == null || value.isEmpty() || value.length() > MAX_IDENTIFIER_LENGTH
                || identifierEnd(value, 0) != value.length()) {
            throw new InvalidRuleDefinitionException("Invalid rule identifier");
        }
        return value;
    }

    public static String className(String value) {
        if (value != null) {
            int start = 0;
            int end = identifierEnd(value, start);
            while (end > start) {
                if (end == value.length()) {
                    return value;
                }
                if (value.charAt(end) != '.') {
                    break;
                }
                start = end + 1;
                end = identifierEnd(value, start);
            }
        }
        throw new InvalidRuleDefinitionException("Invalid rule fact class");
    }

    private static int identifierEnd(String value, int start) {
        if (start == value.length() || !isIdentifierStart(value.charAt(start))) {
            return start;
        }
        int index = start + 1;
        while (index < value.length() && isIdentifierPart(value.charAt(index))) {
            index++;
        }
        return index;
    }

    private static boolean isIdentifierPart(char character) {
        return isIdentifierStart(character) || isDigit(character);
    }

    private static boolean isIdentifierStart(char character) {
        return (character >= 'A' && character <= 'Z')
                || (character >= 'a' && character <= 'z') || character == '_';
    }
}
