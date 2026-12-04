/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.util;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders data in the limited set of literal positions in generated DRL.
 *
 * @since 2026-12-04
 */
public final class DrlLiteral {
    private static final int MAX_STRING_LENGTH = 4000;
    private static final String NUMBER_PATTERN = "-?[0-9]+(?:\\.[0-9]+)?(?:[eE][+-]?[0-9]{1,3})?";
    private static final Pattern NUMBER = Pattern.compile(NUMBER_PATTERN);
    private static final Pattern RANGE = Pattern.compile("(" + NUMBER_PATTERN + ")\\s*-\\s*(" + NUMBER_PATTERN + ")");
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(?:\\.[A-Za-z_][A-Za-z0-9_]*)*");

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
        if (!NUMBER.matcher(token).matches()) {
            throw new InvalidRuleDefinitionException("Invalid rule number");
        }
        double parsed = Double.parseDouble(token);
        if (!Double.isFinite(parsed) || (parsed == 0.0 && new BigDecimal(token).signum() != 0)) {
            throw new InvalidRuleDefinitionException("Rule number is outside the representable range");
        }
        return token;
    }

    static Matcher range(String value) {
        return RANGE.matcher(value);
    }

    public static String identifier(String value) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new InvalidRuleDefinitionException("Invalid rule identifier");
        }
        return value;
    }

    public static String className(String value) {
        if (value == null || !CLASS_NAME.matcher(value).matches()) {
            throw new InvalidRuleDefinitionException("Invalid rule fact class");
        }
        return value;
    }
}
