/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.utility.DoseText;

import org.apache.commons.lang3.Strings;

import java.util.List;

/**
 * The single amount and unit that the legacy medication API can carry.
 *
 * @param amount Float the leading numeric strength amount, or {@code null} when absent or unstructured
 * @param unit String the strength unit text, or {@code null} when absent
 * @since 2026-11-26
 */
public record DrugStrength(Float amount, String unit) {
    private static final List<String> STRENGTH_UNITS = List.of(
            "units", "unit", "mmol", "mcg", "meq", "mg", "kg", "µg", "μg", "ug", "ml", "iu", "g", "l", "%");
    private static final List<String> CONCENTRATION_BASES = List.of(
            "actuations", "actuation", "act", "sprays", "spray", "drops", "drop", "doses", "dose",
            "metered doses", "metered dose", "metered actuations", "metered actuation",
            "hours", "hour", "days", "day", "patch", "min", "ml", "dl", "hr", "l", "h", "d");

    /**
     * Normalizes strength tokens in {@code text} for comparison only; never rewrites stored medication names,
     * directions, or dosages.
     *
     * <p>Trims leading/trailing whitespace, normalizes plain ASCII decimal strength amounts via
     * {@link DoseText#ofNumericText(String)}, and removes horizontal whitespace between each matched number and
     * strength unit (such as {@code 250.0 mg/5.0 ml} &rarr; {@code 250mg/5ml}) while leaving fractions, ranges,
     * grouped numbers, ratios, and signed values untouched.</p>
     *
     * @param text String medication name, dosage, or strength text to normalize, or {@code null}
     * @return String normalized comparison text, or {@code null} when {@code text} is {@code null}
     */
    public static String identityText(String text) {
        if (text == null) return null;
        String value = text.strip();
        StringBuilder result = null;
        int copied = 0;
        int at = 0;
        while (at < value.length()) {
            int numberEnd = plainDecimalEnd(value, at);
            if (numberEnd > at) {
                if (isStrengthBoundaryBefore(value, at)) {
                    int unitStart = skipHorizontalSpace(value, numberEnd);
                    int unitEnd = matchStrengthUnit(value, unitStart);
                    if (unitEnd > unitStart) {
                        if (result == null) result = new StringBuilder(value.length());
                        String amount = DoseText.ofNumericText(value.substring(at, numberEnd));
                        result.append(value, copied, at).append(amount).append(value, unitStart, unitEnd);
                        copied = unitEnd;
                        at = unitEnd;
                        continue;
                    }
                }
                at = numberEnd;
                continue;
            }
            at += Character.charCount(value.codePointAt(at));
        }
        return result == null ? value : result.append(value, copied, value.length()).toString();
    }

    private static int plainDecimalEnd(String value, int start) {
        int end = start;
        while (end < value.length() && isAsciiDigit(value.charAt(end))) end++;
        if (end < value.length() && value.charAt(end) == '.'
                && end + 1 < value.length() && isAsciiDigit(value.charAt(end + 1))) {
            end++;
            while (end < value.length() && isAsciiDigit(value.charAt(end))) end++;
        }
        return end;
    }

    private static boolean isStrengthBoundaryBefore(String value, int start) {
        if (start == 0) return true;
        int immediate = value.codePointBefore(start);
        if (Character.isLetterOrDigit(immediate) || immediate == '.') return false;
        int previous = skipWhitespaceBackward(value, start - 1);
        if (previous < 0) return true;
        char prevChar = value.charAt(previous);
        if (Character.isDigit(prevChar) || prevChar == '.') return false;
        if (",/–-:+".indexOf(prevChar) >= 0) {
            int beforeSeparator = skipWhitespaceBackward(value, previous - 1);
            if (beforeSeparator < 0) return false;
            char beforeChar = value.charAt(beforeSeparator);
            return !Character.isDigit(beforeChar) && ",./–-:+".indexOf(beforeChar) < 0;
        }
        return true;
    }

    private static int skipWhitespaceBackward(String value, int index) {
        int i = index;
        while (i >= 0 && (Character.isWhitespace(value.charAt(i)) || Character.isSpaceChar(value.charAt(i)))) {
            i--;
        }
        return i;
    }

    private static int skipHorizontalSpace(String value, int start) {
        int i = start;
        while (i < value.length()) {
            char ch = value.charAt(i);
            if (ch == ' ' || ch == '\t' || Character.getType(ch) == Character.SPACE_SEPARATOR) {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static int matchStrengthUnit(String value, int start) {
        int remaining = value.length() - start;
        for (String unit : STRENGTH_UNITS) {
            int len = unit.length();
            if (remaining >= len && Strings.CI.equals(value.substring(start, start + len), unit)) {
                int end = start + len;
                if (end == value.length() || !Character.isLetterOrDigit(value.codePointAt(end))) {
                    return end;
                }
            }
        }
        return start;
    }

    private static boolean isAsciiDigit(char ch) {
        return ch >= '0' && ch <= '9';
    }

    /**
     * Compares two medication text values case-insensitively after normalizing plain ASCII decimal strength
     * amounts and removing spaces between matched numbers and strength units via {@link #identityText(String)}.
     *
     * @param a String first medication text to compare, or {@code null}
     * @param b String second medication text to compare, or {@code null}
     * @return boolean {@code true} if both inputs are {@code null} or normalize to equal case-insensitive identity text
     */
    public static boolean sameIdentityText(String a, String b) {
        return Strings.CI.equals(identityText(a), identityText(b));
    }

    private static final DrugStrength UNKNOWN = new DrugStrength(null, null);

    /**
     * Reads the leading strength from stored dosage text. For a combination it returns the first
     * component, and for a concentration it keeps both compact ({@code mg/5mL}, {@code mg/mL}) and
     * spaced or worded ({@code mg / mL}, {@code mg per 5 mL}, {@code mcg/2 metered doses}) denominator units intact without merging separate
     * ingredient strengths. A leading number followed by another number before the unit is ambiguous,
     * for example {@code 1,000 mg}, {@code 1½ mg}, or {@code 5-10 mg}. A unit with no amount is kept
     * whole when it starts the text, as in {@code mg/5mL}.
     *
     * @param dosage String stored dosage or strength text, or {@code null}
     * @return DrugStrength the extracted leading amount and unit, or a {@code (null, null)} instance when unstructured
     */
    public static DrugStrength fromDosage(String dosage) {
        return fromDosage(dosage, null);
    }

    /**
     * Reads the leading strength from stored dosage text, using {@code componentCount} when known to
     * distinguish single-ingredient mass-in-mass concentrations (such as {@code 1 g/100 g}) from
     * multi-ingredient gram combinations (such as {@code 2 g / 1 g}). When both sides of a numeric
     * ratio use mass concentration units and {@code componentCount} is not known, returns
     * {@code (null, null)} instead of emitting a lossy standalone strength.
     *
     * @param dosage String stored dosage or strength text, or {@code null}
     * @param componentCount Integer recorded number of active ingredients, or {@code null} when unknown
     * @return DrugStrength the extracted leading amount and unit, or a {@code (null, null)} instance when unstructured or ambiguous
     */
    public static DrugStrength fromDosage(String dosage, Integer componentCount) {
        return fromDosage(dosage, componentCount, null);
    }

    /** The recorded leading component can disambiguate the basis of a multi-ingredient concentration. */
    public static DrugStrength fromDosage(String dosage, Integer componentCount, String firstComponentUnit) {
        if (dosage == null) {
            return UNKNOWN;
        }
        String text = dosage.strip();
        int end = DoseText.numberEnd(text, 0);
        if (end == 0) {
            return startsWithUnitChar(text, 0) ? new DrugStrength(null, text) : UNKNOWN;
        }
        if (anotherNumberFollows(text, end)) {
            return UNKNOWN;
        }
        float strength = Float.parseFloat(text.substring(0, end));
        if (!Float.isFinite(strength)) {
            return UNKNOWN;
        }
        int unitStart = skipHorizontalSpace(text, end);
        if (!startsWithUnitChar(text, unitStart)) {
            return new DrugStrength(strength, null);
        }
        String unit = leadingUnit(text.substring(unitStart), componentCount, firstComponentUnit);
        return unit == null ? UNKNOWN : new DrugStrength(strength, unit);
    }

    private static int numeratorUnitEnd(String text) {
        int firstEnd = scanUnitToken(text, 0);
        String first = text.substring(0, firstEnd);
        if (Strings.CI.equals(first, "international") || Strings.CI.equals(first, "USP")) {
            int next = skipHorizontalSpace(text, firstEnd);
            int end = scanUnitToken(text, next);
            String second = text.substring(next, end);
            if (Strings.CI.equals(second, "unit") || Strings.CI.equals(second, "units")) return end;
        }
        return firstEnd;
    }

    private static String leadingUnit(String text, Integer componentCount, String firstComponentUnit) {
        int unitEnd = numeratorUnitEnd(text);
        String numerator = text.substring(0, unitEnd);
        int separator = skipHorizontalSpace(text, unitEnd);
        boolean per = separator > unitEnd && text.regionMatches(true, separator, "per", 0, 3)
                && (separator + 3 == text.length() || skipHorizontalSpace(text, separator + 3) > separator + 3);
        if (!per && (separator == text.length() || text.charAt(separator) != '/')) {
            return numerator;
        }

        int denominator = skipHorizontalSpace(text, separator + (per ? 3 : 1));
        int numberEnd = DoseText.numberEnd(text, denominator);
        int basisStart = skipHorizontalSpace(text, numberEnd);
        if (!startsWithUnitChar(text, basisStart)) return null;
        int componentEnd = basisEnd(text, basisStart);
        String ratio = text.substring(0, componentEnd).stripTrailing();
        String basis = text.substring(basisStart, componentEnd).stripTrailing();
        boolean hasAmount = numberEnd > denominator;
        if (sameIdentityText(firstComponentUnit, ratio) || RxUtil.isCountedForm(basis)
                || isConcentrationBase(numerator, basis, componentCount) || per && isMassConcentrationBase(basis)
                || !hasAmount && basis.length() == scanUnitToken(basis, 0)) {
            return ratio;
        }
        // Slashes also separate active ingredients. Only a recognized second strength can stand on its own.
        if (per || !hasAmount) return null;
        if (isMassConcentrationBase(basis)) {
            boolean separateIngredient = componentCount != null && componentCount > 1
                    && (componentEnd == text.length() || sameIdentityText(firstComponentUnit, numerator))
                    && (firstComponentUnit == null || sameIdentityText(firstComponentUnit, numerator));
            return separateIngredient ? numerator : null;
        }
        return matchStrengthUnit(basis, 0) == basis.length() ? numerator : null;
    }

    /** A second ingredient or known dosage form ends the basis; arbitrary words remain ambiguous. */
    private static int basisEnd(String text, int start) {
        int end = scanUnitToken(text, start);
        int next = skipHorizontalSpace(text, end);
        if (text.substring(start, end).equalsIgnoreCase("metered") && next > end) {
            end = scanUnitToken(text, next);
            next = skipHorizontalSpace(text, end);
        }
        if (next == text.length()) return end;
        char separator = text.charAt(next);
        int amountStart = separator == '+' || separator == '/' ? skipHorizontalSpace(text, next + 1) : next;
        int amountEnd = DoseText.numberEnd(text, amountStart);
        if (amountEnd > amountStart && startsWithUnitChar(text, skipHorizontalSpace(text, amountEnd))) return end;
        String suffix = text.substring(next);
        if (RxUtil.isCountedForm(suffix) || List.of("suspension", "solution", "cream", "ointment", "gel")
                .stream().anyMatch(suffix::equalsIgnoreCase)) return end;
        return text.length();
    }

    /** Whether the text at this offset starts with a complete recognized strength unit, e.g. mg in 500mg. */
    public static boolean startsWithStrengthUnit(String text, int offset) {
        return matchStrengthUnit(text, offset) > offset;
    }

    private static boolean startsWithUnitChar(String text, int index) {
        if (index >= text.length()) return false;
        int codePoint = text.codePointAt(index);
        return Character.isLetter(codePoint) || codePoint == '%';
    }

    private static int scanUnitToken(String text, int start) {
        int index = start;
        while (index < text.length()) {
            int codePoint = text.codePointAt(index);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || "/,;+".indexOf(codePoint) >= 0) {
                break;
            }
            index += Character.charCount(codePoint);
        }
        return index;
    }

    private static final List<String> MASS_CONCENTRATION_BASES = List.of("g", "gm", "gram", "grams", "kg");

    private static boolean isConcentrationBase(String numeratorUnit, String unitToken, Integer componentCount) {
        for (String base : CONCENTRATION_BASES) {
            if (Strings.CI.equals(unitToken, base)) {
                return true;
            }
        }
        if (!isMassConcentrationBase(unitToken)) {
            return false;
        }
        if (componentCount != null && componentCount > 1) {
            return false;
        }
        return !isMassConcentrationBase(numeratorUnit) || Integer.valueOf(1).equals(componentCount);
    }

    private static boolean isMassConcentrationBase(String unitToken) {
        for (String base : MASS_CONCENTRATION_BASES) {
            if (Strings.CI.equals(unitToken, base)) {
                return true;
            }
        }
        return false;
    }

    private static boolean anotherNumberFollows(String text, int end) {
        for (int next = end; next < text.length();) {
            int codePoint = text.codePointAt(next);
            int type = Character.getType(codePoint);
            if (type == Character.DECIMAL_DIGIT_NUMBER || type == Character.LETTER_NUMBER
                    || type == Character.OTHER_NUMBER) {
                return true;
            }
            if (Character.isLetter(codePoint) || codePoint == '%') {
                return false;
            }
            next += Character.charCount(codePoint);
        }
        return false;
    }

    /**
     * Formats the supplied fields for storage, omitting whichever field is missing or empty.
     *
     * @return String plain decimal amount and unit joined by a space, the present field alone, or {@code ""} if both are absent
     */
    public String dosageText() {
        if (amount == null) {
            return unit == null ? "" : unit;
        }
        String number = DoseText.of(amount.floatValue());
        return unit == null || unit.isEmpty() ? number : number + " " + unit;
    }
}
