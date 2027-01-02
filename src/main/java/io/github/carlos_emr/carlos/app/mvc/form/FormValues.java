/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.form;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Locale;
import java.util.Map;

/**
 * The value of a request parameter as the type a form field has.
 *
 * <table>
 *   <caption>How the texts of one parameter are read</caption>
 *   <tr><th>Type</th><th>Value</th></tr>
 *   <tr><td>{@code String}</td><td>the text unchanged; several texts are joined with ", "</td></tr>
 *   <tr><td>{@code String[]}</td><td>every text unchanged; never split at a comma</td></tr>
 *   <tr><td>{@code boolean}, {@code Boolean}</td><td>true only for "true" in any case, from the
 *       first text; a blank text is {@code null} for {@code Boolean}</td></tr>
 *   <tr><td>{@code int}, {@code long}, {@code byte}, {@code BigInteger}, {@code int[]}</td>
 *       <td>digits with an optional sign; an empty text leaves the field as it is</td></tr>
 *   <tr><td>{@code Integer}, {@code Long}, {@code BigDecimal}</td><td>a number as it is written in
 *       the user's language, with correct grouping; a blank text is {@code null}</td></tr>
 * </table>
 *
 * <p>Anything else is refused instead of guessed: "7 mg", "7.5" for a whole number, two texts for
 * one number, or "12,5" where a comma groups thousands. So is a number that would cost the server more
 * than it cost to send: one of thousands of digits, and one with an exponent.</p>
 *
 * @since 2026-12-28
 */
final class FormValues {

    /** Stands for "nothing was entered": the setter is not called. */
    static final Object UNCHANGED = new Object();

    /** The longest text of a number. The time to read one grows with the square of its length. */
    private static final int MAX_NUMBER_LENGTH = 64;

    private interface Reader {
        Object read(String[] texts, Locale locale);
    }

    private static final Map<Class<?>, Reader> READERS = Map.ofEntries(
            Map.entry(String.class, (texts, locale) -> String.join(", ", texts)),
            Map.entry(String[].class, (texts, locale) -> texts.clone()),
            Map.entry(boolean.class, (texts, locale) -> Boolean.valueOf(texts[0].trim())),
            Map.entry(Boolean.class, (texts, locale) -> texts[0].isBlank() ? null : Boolean.valueOf(texts[0].trim())),
            Map.entry(int.class, (texts, locale) -> isEmpty(texts) ? UNCHANGED : Integer.valueOf(numberText(texts))),
            Map.entry(long.class, (texts, locale) -> isEmpty(texts) ? UNCHANGED : Long.valueOf(numberText(texts))),
            Map.entry(byte.class, (texts, locale) -> isEmpty(texts) ? UNCHANGED : Byte.valueOf(numberText(texts))),
            Map.entry(BigInteger.class, (texts, locale) -> isEmpty(texts) ? UNCHANGED : new BigInteger(numberText(texts))),
            Map.entry(int[].class, (texts, locale) -> isEmpty(texts) ? UNCHANGED : wholeNumbers(texts)),
            Map.entry(Integer.class, (texts, locale) -> isBlank(texts) ? null : number(texts, locale, true).intValueExact()),
            Map.entry(Long.class, (texts, locale) -> isBlank(texts) ? null : number(texts, locale, true).longValueExact()),
            Map.entry(BigDecimal.class, (texts, locale) -> isBlank(texts) ? null : number(texts, locale, false)));

    private FormValues() {
    }

    /** Whether a form field can have this type. */
    static boolean supports(Class<?> type) {
        return READERS.containsKey(type);
    }

    /**
     * Reads the texts of one parameter.
     *
     * @param type   one of the supported types
     * @param texts  the texts the request has for the parameter, at least one
     * @param locale the language numbers are written in
     * @return the value for the setter, or {@link #UNCHANGED}
     * @throws IllegalArgumentException if the texts are not a value of the type; the message can
     *                                  contain the text and must not be logged
     * @throws ArithmeticException      if a whole number is outside the range of the type
     */
    static Object read(Class<?> type, String[] texts, Locale locale) {
        return READERS.get(type).read(texts, locale);
    }

    private static boolean isEmpty(String[] texts) {
        return texts.length == 1 && texts[0].isEmpty();
    }

    private static boolean isBlank(String[] texts) {
        return texts.length == 1 && texts[0].isBlank();
    }

    private static String numberText(String[] texts) {
        String text = single(texts).trim();
        if (text.length() > MAX_NUMBER_LENGTH) {
            throw new IllegalArgumentException("Too long for a number");
        }
        return text;
    }

    private static int[] wholeNumbers(String[] texts) {
        int[] numbers = new int[texts.length];
        for (int i = 0; i < texts.length; i++) {
            numbers[i] = Integer.parseInt(numberText(new String[] {texts[i]}));
        }
        return numbers;
    }

    private static BigDecimal number(String[] texts, Locale locale, boolean whole) {
        String text = numberText(texts);
        NumberFormat format = NumberFormat.getInstance(locale);
        if (!(format instanceof DecimalFormat decimal)) {
            throw new IllegalArgumentException("No number format for this language");
        }
        // The strict format still reads one. "1E99999999" is a small object until somebody writes it out.
        if (text.contains(decimal.getDecimalFormatSymbols().getExponentSeparator())) {
            throw new IllegalArgumentException("A number with an exponent");
        }
        char separator = decimal.getDecimalFormatSymbols().getGroupingSeparator();
        if (Character.isSpaceChar(separator)) {
            // French groups thousands with a no-break space, which nobody can type.
            text = text.replace(' ', separator).replace('\u00A0', separator).replace('\u202F', separator);
        }
        // Lenient parsing, the default, reads "12,5" as 125 in English. Strict parsing in turn
        // demands separators in "1234", so they are only expected where one was typed.
        decimal.setStrict(true);
        decimal.setGroupingUsed(text.indexOf(separator) >= 0);
        decimal.setParseBigDecimal(true);
        decimal.setParseIntegerOnly(whole);
        ParsePosition end = new ParsePosition(0);
        // The signs for "infinite" and "not a number" come back as a Double.
        if (!(decimal.parse(text, end) instanceof BigDecimal number) || end.getIndex() != text.length()) {
            throw new IllegalArgumentException("Not a number");
        }
        return number;
    }

    /** @throws IllegalArgumentException if there are several */
    static String single(String[] texts) {
        if (texts.length != 1) {
            throw new IllegalArgumentException("More than one text for one value");
        }
        return texts[0];
    }
}
