/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The numbers check on a draft summary (offline; nothing here calls a model): every number a summary statement
 * writes in digits must be in the document, by its VALUE, so a swapped dose ("850 mg" for "500 mg") cannot pass on
 * one shared word. It is the same rule the myCarlos desktop summary applies after its model has written
 * (K20, {@code safety.rs}), kept narrow on purpose: it is a provenance check on wording, not a clinical judgement.
 *
 * <ul>
 * <li>A decimal keeps its place and is never read as a whole number: "2.5" and "2,5" (a French note) are both
 * 2.5, ".5" is 0.5 after a space, "(" or the start, and trailing zeros go ("0.50" is 0.5, "1.0" is 1);</li>
 * <li>thousands separators go when the number says so: "1,000.5" and "1.000,5" are 1000.5, "1,000,000" is
 * 1000000; leading zeros go ("05" is 5);</li>
 * <li>a number that reads both ways ("1,500" is 1500 in an English note and 1.5 in a French one) and a number
 * whose groups are not thousands ("12.03.2024", a date) is kept as written: the summary must write it the same
 * way, and a date's parts also count ("12 March 2024");</li>
 * <li>a number the document gives as a word counts ("two" for 2, "deux" for 2, "half" for 0.5).</li>
 * </ul>
 *
 * <b>The host only REPORTS a miss</b> (rule name logged, never a number or a word): a refusal in CARLOS costs the
 * whole summary, and a model may legitimately compute a number (an age from a date of birth, a count, a
 * duration, a unit conversion), which this rule cannot tell from an invented one. It may refuse once partial
 * summaries exist and its report rate has been measured on real extracted text.
 *
 * A number the document states is not proved to be the number this fact is about: a swapped dose whose digits
 * appear somewhere else in the document still passes. Pairing a value with its unit and drug is a later,
 * ledger-based step. Only ASCII digits are read.
 */
final class DocumentSummaryNumbers {
    private DocumentSummaryNumbers() {}

    /** Number words (English and French) a document may use where a summary writes digits. */
    private static final Map<String, String> NUMBER_WORDS = Map.ofEntries(
            Map.entry("one", "1"), Map.entry("two", "2"), Map.entry("three", "3"), Map.entry("four", "4"),
            Map.entry("five", "5"), Map.entry("six", "6"), Map.entry("seven", "7"), Map.entry("eight", "8"),
            Map.entry("nine", "9"), Map.entry("ten", "10"), Map.entry("eleven", "11"), Map.entry("twelve", "12"),
            Map.entry("twice", "2"), Map.entry("once", "1"), Map.entry("half", "0.5"),
            Map.entry("deux", "2"), Map.entry("trois", "3"),
            Map.entry("quatre", "4"), Map.entry("cinq", "5"), Map.entry("sept", "7"), Map.entry("huit", "8"),
            Map.entry("neuf", "9"), Map.entry("dix", "10"), Map.entry("douze", "12"),
            // Not "second" (a unit of time), "both" or "cent" ("per cent"), and not "od" ("OD" is also the right eye
            // and an overdose) or the French article "un"/"une": a word that is mostly something else would let
            // a digit pass wherever it appears, and the report rate would hide what it is there to measure.
            Map.entry("first", "1"), Map.entry("third", "3"), Map.entry("single", "1"),
            Map.entry("dozen", "12"), Map.entry("fortnight", "14"),
            // Beyond twelve, and the round numbers a note spells out.
            Map.entry("thirteen", "13"), Map.entry("fourteen", "14"), Map.entry("fifteen", "15"),
            Map.entry("sixteen", "16"), Map.entry("seventeen", "17"), Map.entry("eighteen", "18"),
            Map.entry("nineteen", "19"), Map.entry("twenty", "20"), Map.entry("thirty", "30"),
            Map.entry("forty", "40"), Map.entry("fifty", "50"), Map.entry("sixty", "60"),
            Map.entry("seventy", "70"), Map.entry("eighty", "80"), Map.entry("ninety", "90"),
            Map.entry("hundred", "100"),
            Map.entry("treize", "13"), Map.entry("quatorze", "14"), Map.entry("quinze", "15"),
            Map.entry("seize", "16"), Map.entry("vingt", "20"), Map.entry("trente", "30"),
            Map.entry("quarante", "40"), Map.entry("cinquante", "50"), Map.entry("soixante", "60"),
            // Dosing abbreviations a summary writes out: "BID" as "2 times a day", "q8h" as "3 times a day".
            Map.entry("bid", "2"), Map.entry("tid", "3"), Map.entry("qid", "4"),
            Map.entry("q4h", "6"), Map.entry("q6h", "4"), Map.entry("q8h", "3"), Map.entry("q12h", "2"),
            Map.entry("q24h", "1"), Map.entry("qd", "1"));

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    /** Digit groups of three after a first group of one to three, apart by a space, a no-break or a thin space. */
    private static final Pattern GROUPED = Pattern.compile("(?<![\\d.,])\\d{1,3}(?:[ \\u00A0\\u202F\\u2009]\\d{3})+(?![\\d])");

    /** A number as written and its value as text ("2,5" and "2.5" are both "2.5"; a "~" prefix marks an ambiguous one). */
    record Written(String raw, String value) {}

    /**
     * The first number {@code statement} writes in digits that {@code source} does not state, as the statement
     * wrote it; null when every number is stated.
     */
    static String firstUnsupported(String statement, String source) {
        if (numbers(statement).isEmpty()) return null;
        return firstUnsupported(statement, sourceNumbers(source));
    }

    /** As above, against the values of the document already read by {@link #sourceNumbers}: once per summary. */
    static String firstUnsupported(String statement, Set<String> have) {
        List<Written> written = numbers(statement);
        for (Written number : written) {
            if (!have.contains(number.value())) return number.raw();
        }
        return null;
    }

    /** A full-width digit is the ASCII digit a PDF or a form may write it as; nothing else is changed. */
    private static String asciiDigits(String text) {
        StringBuilder out = null;
        for (int k = 0; k < text.length(); k++) {
            char c = text.charAt(k);
            if (c >= '０' && c <= '９') {
                if (out == null) out = new StringBuilder(text);
                out.setCharAt(k, (char) ('0' + (c - '０')));
            }
        }
        return out == null ? text : out.toString();
    }

    /**
     * Numbers as written, each with its value (see the class note). A digit run right after "^" is an
     * exponent ("10^9/L"), not a quantity, and one next to a superscript digit ("10⁹") is read without it,
     * so a table's "x10⁹/L" in the document and "x10^9/L" in a summary say the same.
     */
    static List<Written> numbers(String rawText) {
        String text = asciiDigits(rawText);
        List<Written> out = new ArrayList<>();
        int i = 0;
        int n = text.length();
        while (i < n) {
            if (!isDigit(text.charAt(i))) {
                i++;
                continue;
            }
            int start = i;
            while (i < n && (isDigit(text.charAt(i))
                    || ((text.charAt(i) == '.' || text.charAt(i) == ',') && i + 1 < n && isDigit(text.charAt(i + 1))))) {
                i++;
            }
            String raw = text.substring(start, i);
            if (start >= 1 && text.charAt(start - 1) == '^') continue;
            // ".5": a decimal written without its leading zero (not "2.5", whose "5" follows a digit). Only after a
            // space, "(" or the start: "5 mg,10 mg" is two numbers, not 5 and 0.1.
            boolean bareDecimal = start >= 1 && (text.charAt(start - 1) == '.' || text.charAt(start - 1) == ',')
                    && (start == 1 || Character.isWhitespace(text.charAt(start - 2)) || text.charAt(start - 2) == '(');
            out.add(new Written(raw, value(bareDecimal ? "0." + raw : raw)));
        }
        return out;
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    /** A whole number's digits without leading zeros ("0" for none). */
    private static String whole(String digits) {
        String trimmed = digits.replaceFirst("^0+", "");
        return trimmed.isEmpty() ? "0" : trimmed;
    }

    private static String decimal(String integer, String fraction) {
        String trimmed = fraction.replaceFirst("0+$", "");
        return trimmed.isEmpty() ? whole(integer) : whole(integer) + "." + trimmed;
    }

    private static boolean thousands(List<String> groups) {
        for (String group : groups) {
            if (group.length() != 3) return false;
        }
        return true;
    }

    /** The value of one number as written (digits joined by "." or ","); see the class note. */
    static String value(String raw) {
        List<Character> separators = new ArrayList<>();
        for (char c : raw.toCharArray()) {
            if (c == '.' || c == ',') separators.add(c);
        }
        List<String> groups = List.of(raw.split("[.,]", -1));
        if (separators.isEmpty()) return whole(raw);
        if (separators.size() == 1) {
            String integer = groups.get(0);
            String fraction = groups.get(1);
            // "1,500" / "1.500": thousands in one convention, a decimal in the other.
            if (fraction.length() == 3 && integer.length() <= 3 && !integer.startsWith("0")) return "~" + raw;
            return decimal(integer, fraction);
        }
        char first = separators.get(0);
        char last = separators.get(separators.size() - 1);
        boolean restSame = true;
        for (int k = 1; k < separators.size(); k++) {
            if (separators.get(k) != first) restSame = false;
        }
        if (restSame) {
            // One separator, used again: thousands ("1,000,000"), or a date-like number.
            if (groups.get(0).length() <= 3 && thousands(groups.subList(1, groups.size()))) {
                return whole(String.join("", groups));
            }
            return "~" + raw;
        }
        boolean lastIsDifferent = true;
        for (int k = 0; k < separators.size() - 1; k++) {
            if (separators.get(k) == last) lastIsDifferent = false;
        }
        if (lastIsDifferent && thousands(groups.subList(1, groups.size() - 1))) {
            // "1,000.5" / "1.000,5": the last, different separator is the decimal.
            return decimal(String.join("", groups.subList(0, groups.size() - 1)), groups.get(groups.size() - 1));
        }
        return "~" + raw;
    }

    /** Every value the document states: its digits, the parts of a date-like number, and its number words. */
    static Set<String> sourceNumbers(String source) {
        Set<String> found = new HashSet<>();
        for (Written number : numbers(source)) {
            // A number kept as written with two or more separators (a date such as "12.03.2024", a phone number)
            // also gives its parts, which a summary may write apart ("12 March 2024"). A decimal never does: "2.5"
            // must not allow "2" or "5".
            if (number.value().startsWith("~") && separatorCount(number.raw()) >= 2) {
                for (String part : number.raw().split("[.,]")) found.add(whole(part));
            }
            found.add(number.value());
        }
        // "1 500" with a space, a no-break space or a thin space (a table, a French note): the one number
        // 1500 as well as 1 and 500, since a summary may write it joined.
        Matcher grouped = GROUPED.matcher(asciiDigits(source));
        while (grouped.find()) {
            found.add(whole(grouped.group().replaceAll("[ \\u00A0\\u202F\\u2009]", "")));
        }
        Matcher word = WORD.matcher(source.toLowerCase(Locale.ROOT));
        while (word.find()) {
            String value = NUMBER_WORDS.get(word.group());
            if (value != null) found.add(value);
        }
        return found;
    }

    private static int separatorCount(String raw) {
        int count = 0;
        for (char c : raw.toCharArray()) {
            if (c == '.' || c == ',') count++;
        }
        return count;
    }
}
