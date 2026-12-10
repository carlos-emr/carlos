/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.ValidationResult;
import com.google.i18n.phonenumbers.Phonenumber;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads a phone or fax number that was typed, sent or imported, by the thirteen rules of the
 * design ("The reader's rules for a number"), in their order. The answer is empty, one number
 * in the stored form, or refused with a reason. Stored values are read by
 * {@link PhoneNumber#fromStored(String)}, never here.
 *
 * <p>The library is a helper, not the judge: its permissive reading turns notes into numbers
 * ({@code 604-555 CELL} is a valid number to it), so every value first passes our own
 * character, extension and placeholder rules, and the library's result is used only when it
 * keeps the typed digits, the typed grouping and the stored grammar. "Digit" means the ten
 * ASCII digits everywhere; a value is never longer than {@link #MAX_INPUT_LENGTH} when a
 * pattern runs over it, so hostile input costs bounded time.
 *
 * <p>Typo fixes (Task B3) and taking out what is not the number (Task B4, beyond emptying a
 * value with no number) are not applied yet: a value only they would read is refused.
 */
public final class PhoneNumberParser {

    /** Longer input, after the fold, is refused before any pattern runs. */
    public static final int MAX_INPUT_LENGTH = 256;

    /** The longest stretch {@link #classify} offers the library as "a number" beside something else. */
    private static final int MAX_NUMBER_SIDE = 64;

    private static final String REGION = "CA";
    private static final String EXT_MARK = ";ext=";

    private static final Pattern PLACEHOLDER_WORD = Pattern.compile(
            "(?i)n/a|na|none|nil|unknown|no phone|not applicable|not available|-|--|\\.");
    /**
     * Exactly rule 3's shapes: {@code 905-}, {@code 905 -}, {@code (604)}, {@code (604)-},
     * {@code (604) -}. One optional space before the dash (rule 1 has already made any run of
     * spaces one) and nothing else: no other shape is a placeholder.
     */
    private static final Pattern AREA_CODE_ONLY = Pattern.compile("\\(([2-9][0-9]{2})\\)(?: ?-)?|([2-9][0-9]{2}) ?-");

    /** The labels rule 4 reads, the spellings the library reads plus the French one. */
    private static final String LABEL = "(?:extension|extn|ext|xtn|xt|poste|x|#)";
    /** A label at the end, not the tail of a word, then 1 to 10 digits; or the standard {@code ;ext=}. */
    private static final Pattern EXTENSION_AT_END = Pattern.compile(
            "(?i)(?:;ext=|(?:[,;] ?)?(?<![a-z])" + LABEL + " ?[.:]? ?)([0-9]{1,10})$");
    /** A label with no digits, whole or cut off, maybe after a bracket; or a lone {@code , ; :}. */
    private static final Pattern LEFTOVER_AT_END = Pattern.compile(
            "(?i)(?:(?:[,;] ?)?(?:\\( ?)?(?<![a-z])"
            + "(?:extension|extensio|extensi|extens|exten|exte|extn|ext|ex|e|xtn|xt|x|poste|local|loc|#)"
            + "(?: ?[.:=])?|[,;:])$");
    private static final Pattern EXTENSION_FIELD = Pattern.compile(
            "(?i)(?:;ext=|" + LABEL + " ?[.:]? ?)?([0-9]{1,10})");
    /** Digits after a label that are a second number: seven starting 2-9, or ten North American. */
    private static final Pattern TELEPHONE_SHAPED = Pattern.compile("[2-9][0-9]{6}|[2-9][0-9]{2}[2-9][0-9]{6}");

    private static final Pattern NANP = Pattern.compile("[2-9][0-9]{2}[2-9][0-9]{6}");
    /** Canada's 310 numbers: complete as seven digits, with or without a leading 1. */
    private static final Pattern THREE_TEN = Pattern.compile("(?:\\+?1[ .-]?)?310[ .-]?[0-9]{4}");
    private static final Pattern LOCAL_SEVEN = Pattern.compile("[2-9][0-9]{2}[ .-]?[0-9]{4}");
    private static final Pattern PLAIN_E164 = Pattern.compile("\\+[0-9]+");

    /** Rule 5: what may remain around the digits. */
    private static final String NUMBER_PUNCTUATION = " +-.()/";
    /** Characters that join digits into one run (take-out's "stands on its own"). */
    private static final String JOINING = " -.";
    /** Separators that are neither a note nor part of the number. */
    private static final String SEPARATORS = " ,;:/";

    private PhoneNumberParser() {
    }

    /** The library, loaded on first use only, so refusing overlong input never touches it. */
    private static final class Library {
        static final PhoneNumberUtil UTIL = PhoneNumberUtil.getInstance();
    }

    /**
     * Rule 1. Full-width ASCII forms become plain ASCII; the dashes U+2010 to U+2015 and the minus
     * sign become {@code -}; the space and the other Unicode spaces (category Zs, no-break spaces
     * included) become a space; zero-width and direction marks are removed; runs of spaces become
     * one; the ends are trimmed; a leading RFC 3966 scheme {@code tel:} directly before a {@code +}
     * is removed. Nothing else changes: other digits, dashes and control characters (a tab, HL7
     * framing) stay to be refused, and a {@code Tel:} label beside a national number is left for
     * fix G, which records what it dropped.
     *
     * @param raw any text; may be null
     * @return the folded text; empty for null
     */
    public static String fold(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        boolean pendingSpace = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '！' && c <= '～') {
                c = (char) (c - 0xFEE0);
            } else if ((c >= '‐' && c <= '―') || c == '−') {
                c = '-';
            } else if (isInvisible(c)) {
                continue;
            }
            if (Character.getType(c) == Character.SPACE_SEPARATOR) {
                pendingSpace = true;
                continue;
            }
            if (pendingSpace && out.length() > 0) {
                out.append(' ');
            }
            pendingSpace = false;
            out.append(c);
        }
        String folded = out.toString();
        // The URI scheme only: RFC 3966's global form is "tel:+...". "Tel: 604-..." is a label (fix G).
        if (folded.length() > 4 && (folded.charAt(0) | 0x20) == 't' && (folded.charAt(1) | 0x20) == 'e'
                && (folded.charAt(2) | 0x20) == 'l' && folded.charAt(3) == ':' && folded.charAt(4) == '+') {
            folded = folded.substring(4);
        }
        return folded;
    }

    /**
     * Reads a value by the rules, in the design's order: fold, the preference mark (a patient's
     * number, not on {@link PhoneRoute#SETTER}), placeholder, then rules 4 to 13. A form uses this
     * answer as it is: a refused value is shown back with its reason. The typo fixes (step 6) join
     * in Task B3; an operator's area code (step 7) is take-out's, in Task B4.
     *
     * @param raw the value; may be null
     * @param context the field's kind and the route; the kind may not be {@link PhoneFieldKind#EXTENSION}
     * @return empty, a number, or refused with a reason
     */
    public static PhoneReading read(String raw, PhoneReadContext context) {
        return read(raw, context, true);
    }

    /**
     * Whether a stored value's readable form reads back as the same stored value, as a setter
     * reads it. Rule 13's report is not asked for: the library's range check is the costliest
     * step and the answer does not depend on it.
     */
    static boolean readsBackAs(String shown, String stored) {
        PhoneReading reading = read(shown, PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.SETTER), false);
        return reading.outcome() == PhoneReading.Outcome.NUMBER && reading.number().stored().equals(stored);
    }

    private static PhoneReading read(String raw, PhoneReadContext context, boolean reportRange) {
        Objects.requireNonNull(context, "context");
        if (context.kind() == PhoneFieldKind.EXTENSION) {
            throw new IllegalArgumentException("an extension box is read by readExtension");
        }
        String s = fold(raw);
        if (s.isEmpty()) {
            return empty(false);
        }
        if (s.length() > MAX_INPUT_LENGTH) {
            return refused(PhoneRefusal.NOT_A_NUMBER, 0);
        }
        boolean marked = false;
        if (context.kind() == PhoneFieldKind.PATIENT_PHONE && context.route() != PhoneRoute.SETTER
                && s.indexOf('*') == s.lastIndexOf('*') && (s.charAt(0) == '*' || s.charAt(s.length() - 1) == '*')) {
            s = (s.charAt(0) == '*' ? s.substring(1) : s.substring(0, s.length() - 1)).strip();
            marked = true;
            if (s.isEmpty()) {
                return empty(false);
            }
        }
        if (isPlaceholder(s)) {
            return empty(false);
        }
        if (isZerosOrX(s)) {
            return empty(true);
        }
        Split split = split(s);
        int digitCount = digitCount(split.number());
        if (split.secondNumber()) {
            return refused(PhoneRefusal.MORE_THAN_ONE_NUMBER, digitCount);
        }
        Core core = core(split.number(), reportRange);
        if (core == null) {
            return refused(classify(s, split, digitCount), digitCount);
        }
        String stored = core.e164() + (split.extension() == null ? "" : EXT_MARK + split.extension());
        if (!PhoneNumber.isStoredShape(stored)) {
            return refused(PhoneRefusal.NOT_A_NUMBER, digitCount);
        }
        return new PhoneReading(PhoneReading.Outcome.NUMBER, PhoneNumber.fromStored(stored), marked, null,
                split.leftover(), false, core.plainAmbiguous(), core.rangeRecognised(), false, null, null,
                digitCount);
    }

    /**
     * Reads a value for a route that must not refuse (machine interfaces, the CDS import, the
     * conversion): {@link #read}, then the design's step 8, taking out what is not the number.
     * Never refused. Until Task B4 only the last of step 8's cases is applied: a value
     * {@link #read} refuses is emptied and all of its text moves out.
     *
     * @param raw the value; may be null
     * @param context the field's kind, the route and what the record says
     * @return empty or a number; {@link PhoneReading#movedText()} holds what left the field
     */
    public static PhoneReading takeOut(String raw, PhoneReadContext context) {
        PhoneReading reading = read(raw, context);
        if (reading.outcome() != PhoneReading.Outcome.REFUSED) {
            return reading;
        }
        return new PhoneReading(PhoneReading.Outcome.EMPTY, PhoneNumber.empty(), false, null, false, false, false,
                false, false, fold(raw), null, reading.digitCount());
    }

    /**
     * Reads an extension box: the same fold; empty and the placeholder words read as empty; 1 to
     * 10 digits, with or without a label in front, read as those digits unless they are shaped
     * like a telephone number; anything else is refused ({@link PhoneRefusal#EXTENSION_NOT_DIGITS}).
     *
     * @param raw the box's value; may be null
     * @param route where the value comes from
     * @return empty, digits ({@code NUMBER}), or refused
     */
    public static ExtensionReading readExtension(String raw, PhoneRoute route) {
        Objects.requireNonNull(route, "route");
        String s = fold(raw);
        if (s.isEmpty()) {
            return new ExtensionReading(PhoneReading.Outcome.EMPTY, "", null, null);
        }
        if (s.length() <= MAX_INPUT_LENGTH) {
            if (PLACEHOLDER_WORD.matcher(s).matches()) {
                return new ExtensionReading(PhoneReading.Outcome.EMPTY, "", null, null);
            }
            Matcher m = EXTENSION_FIELD.matcher(s);
            if (m.matches() && !TELEPHONE_SHAPED.matcher(m.group(1)).matches()) {
                return new ExtensionReading(PhoneReading.Outcome.NUMBER, m.group(1), null, null);
            }
        }
        return new ExtensionReading(PhoneReading.Outcome.REFUSED, "", null, null);
    }

    // ---- rules 3 and 4

    private static boolean isPlaceholder(String s) {
        if (PLACEHOLDER_WORD.matcher(s).matches()) {
            return true;
        }
        Matcher m = AREA_CODE_ONLY.matcher(s);
        if (!m.matches()) {
            return false;
        }
        String code = m.group(1) != null ? m.group(1) : m.group(2);
        return !code.endsWith("11");
    }

    /** Rule 3's own line: only zeros or {@code x}, with or without separators. */
    private static boolean isZerosOrX(String s) {
        boolean any = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '0' || c == 'x' || c == 'X') {
                any = true;
            } else if (NUMBER_PUNCTUATION.indexOf(c) < 0 || c == '+') {
                return false;
            }
        }
        return any;
    }

    /**
     * The value without its extension or leftover.
     *
     * @param number what remains for rules 5 to 12
     * @param extension the extension's digits, or null
     * @param leftover a label with no digits, or a lone separator, was dropped
     * @param secondNumber the digits after a label are shaped like a telephone number
     */
    private record Split(String number, String extension, boolean leftover, boolean secondNumber) {
    }

    /** Rule 4. */
    private static Split split(String s) {
        Matcher m = EXTENSION_AT_END.matcher(s);
        if (m.find() && m.start() > 0) {
            String number = s.substring(0, m.start()).strip();
            if (!number.isEmpty()) {
                String extension = m.group(1);
                return new Split(number, extension, false, TELEPHONE_SHAPED.matcher(extension).matches());
            }
        }
        Matcher leftover = LEFTOVER_AT_END.matcher(s);
        if (leftover.find() && leftover.start() > 0) {
            String number = s.substring(0, leftover.start()).strip();
            if (!number.isEmpty()) {
                return new Split(number, null, true, false);
            }
        }
        return new Split(s, null, false, false);
    }

    // ---- rules 5 to 13

    /**
     * A number read by rules 5 to 13 (without its extension).
     *
     * @param e164 {@code +} and the digits
     * @param plainAmbiguous accepted by rule 11 as plain E.164
     * @param rangeRecognised the library's {@code isValidNumber}
     */
    private record Core(String e164, boolean plainAmbiguous, boolean rangeRecognised) {
    }

    /** Rules 5 to 13 on the number part; null when it is not one whole number. */
    private static Core core(String body, boolean reportRange) {
        if (body.isEmpty() || !onlyNumberCharacters(body) || body.indexOf('+', 1) >= 0) {
            return null;                                                     // rule 5
        }
        String typed = asciiDigits(body);
        if (typed.isEmpty()) {
            return null;
        }
        if (THREE_TEN.matcher(body).matches()) {                             // rule 6's exception
            String e164 = "+1" + typed.substring(typed.length() - 7);
            return new Core(e164, false, reportRange && isValid(e164));
        }
        boolean plus = body.charAt(0) == '+';
        boolean idd = !plus && body.startsWith("011");
        // Rule 10 reads the typed grouping, so the digit runs are taken before the library sees the value.
        List<String> runs = digitRuns(body);
        PhoneNumberUtil util = Library.UTIL;
        Phonenumber.PhoneNumber parsed;
        try {
            parsed = util.parse(body, REGION);                               // rule 6
            if (parsed.hasExtension() || util.isPossibleNumberWithReason(parsed) != ValidationResult.IS_POSSIBLE) {
                return null;
            }
        } catch (NumberParseException | RuntimeException e) {
            return null;
        }
        String countryCode = Integer.toString(parsed.getCountryCode());
        String national = util.getNationalSignificantNumber(parsed);
        boolean plainAmbiguous = false;
        String e164;
        if ("1".equals(countryCode)) {
            if (!NANP.matcher(national).matches()) {
                return null;                                                 // rule 7
            }
            boolean leadingOne;
            if (typed.equals(national)) {
                leadingOne = false;
            } else if (typed.equals("1" + national)) {
                leadingOne = true;
            } else {
                return null;                                                 // rule 8
            }
            if (!groupedThreeThreeFour(runs, leadingOne)) {
                return null;                                                 // rule 10
            }
            e164 = "+1" + national;
        } else {
            if (!plus && !idd) {
                return null;                                                 // rule 9
            }
            String full = countryCode + national;
            if (!sameDigits(body, typed, countryCode, full)) {
                return null;                                                 // rule 8
            }
            if (NANP.matcher(full).matches()) {                              // rule 11
                plainAmbiguous = PLAIN_E164.matcher(body).matches();
                List<String> groups = idd && !runs.isEmpty() && "011".equals(runs.get(0))
                        ? runs.subList(1, runs.size()) : runs;
                if (!plainAmbiguous && (groups.isEmpty() || !countryCode.equals(groups.get(0)))) {
                    return null;
                }
            }
            e164 = "+" + full;
        }
        if (!PhoneNumber.isStoredShape(e164)) {
            return null;                                                     // rule 12
        }
        return new Core(e164, plainAmbiguous, reportRange && util.isValidNumber(parsed)); // rule 13
    }

    /** Rule 8 outside North America: the digits, after {@code +} or {@code 011}, maybe with a {@code (0)} after the country code. */
    private static boolean sameDigits(String body, String typed, String countryCode, String full) {
        if (typed.equals(full) || typed.equals("011" + full)) {
            return true;
        }
        int zero = body.indexOf("(0)");
        if (zero > 0) {
            String before = asciiDigits(body.substring(0, zero));
            if (before.equals(countryCode) || before.equals("011" + countryCode)) {
                String without = before + asciiDigits(body.substring(zero + 3));
                return without.equals(full) || without.equals("011" + full);
            }
        }
        return false;
    }

    /** Rule 10: every place the typed digits were separated falls on a 3-3-4 boundary. */
    private static boolean groupedThreeThreeFour(List<String> runs, boolean leadingOne) {
        int position = 0;
        for (int i = 0; i < runs.size() - 1; i++) {
            position += runs.get(i).length();
            int boundary = position - (leadingOne ? 1 : 0);
            if (boundary != 0 && boundary != 3 && boundary != 6) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValid(String e164) {
        try {
            return Library.UTIL.isValidNumber(Library.UTIL.parse(e164, "ZZ"));
        } catch (NumberParseException | RuntimeException e) {
            return false;
        }
    }

    // ---- the reason for a refusal

    /**
     * Names why a value is not one whole number, in the words a form shows: two numbers, a note
     * beside a number, seven digits, a wrong digit count, or not a number at all.
     */
    private static PhoneRefusal classify(String s, Split split, int digitCount) {
        if (asciiDigits(s).isEmpty()) {
            return PhoneRefusal.NOT_A_NUMBER;
        }
        PhoneRefusal beside = numberBesideSomething(s);
        if (beside != null) {
            return beside;
        }
        String body = split.number();
        if (!onlyNumberCharacters(body)) {
            return containsLetter(body) ? PhoneRefusal.NOTE_BESIDE_NUMBER : PhoneRefusal.NOT_A_NUMBER;
        }
        if (body.charAt(0) == '+' || body.startsWith("011")) {
            return PhoneRefusal.NOT_A_NUMBER;
        }
        if (digitCount == 7 && LOCAL_SEVEN.matcher(body).matches()) {
            return PhoneRefusal.AREA_CODE_NEEDED;
        }
        return digitCount == 10 ? PhoneRefusal.NOT_A_NUMBER : PhoneRefusal.DIGIT_COUNT;
    }

    /**
     * Splits the value where a space, a slash, a bracket or a run of other characters begins or
     * ends. When one side reads as a number: seven or more digits on the other side are a second
     * number; a letter or digit there is a note, provided the number stands on its own (not joined
     * to more digits by a space, dash or dot). Only sides that could hold a number are read.
     */
    private static PhoneRefusal numberBesideSomething(String s) {
        for (int k = 1; k < s.length(); k++) {
            char before = s.charAt(k - 1);
            char at = s.charAt(k);
            boolean boundary = at == ' ' || at == '/' || at == '(' || isNumberCharacter(before) != isNumberCharacter(at);
            if (!boundary) {
                continue;
            }
            String left = trimSeparators(s.substring(0, k));
            String right = trimSeparators(s.substring(k));
            boolean joined = joinedDigits(s, k);
            PhoneRefusal refusal = besideOneSide(left, right, joined);
            if (refusal == null) {
                refusal = besideOneSide(right, left, joined);
            }
            if (refusal != null) {
                return refusal;
            }
        }
        return null;
    }

    private static PhoneRefusal besideOneSide(String number, String other, boolean joined) {
        if (other.isEmpty() || !couldBeNumber(number) || !readsAlone(number)) {
            return null;
        }
        if (asciiDigits(other).length() >= 7) {
            return PhoneRefusal.MORE_THAN_ONE_NUMBER;
        }
        if (!joined && (containsLetter(other) || !asciiDigits(other).isEmpty())) {
            return PhoneRefusal.NOTE_BESIDE_NUMBER;
        }
        return null;
    }

    /** Whether a split at {@code k} cuts through digits joined by one space, dash or dot. */
    private static boolean joinedDigits(String s, int k) {
        int start = k;
        int end = k;
        while (start > 0 && JOINING.indexOf(s.charAt(start - 1)) >= 0) {
            start--;
        }
        while (end < s.length() && JOINING.indexOf(s.charAt(end)) >= 0) {
            end++;
        }
        return end - start <= 1 && start > 0 && end < s.length()
                && isAsciiDigit(s.charAt(start - 1)) && isAsciiDigit(s.charAt(end));
    }

    /**
     * A side worth giving the library: 7 to 18 digits in at most {@link #MAX_NUMBER_SIDE}
     * characters, which holds any readable number with a ten-digit extension. The bound keeps a
     * hostile value from sending hundreds of long strings to the library.
     */
    private static boolean couldBeNumber(String text) {
        if (text.length() > MAX_NUMBER_SIDE) {
            return false;
        }
        int digits = asciiDigits(text).length();
        return digits >= 7 && digits <= 18;
    }

    private static boolean readsAlone(String text) {
        Split split = split(text);
        return !split.secondNumber() && core(split.number(), false) != null;
    }

    private static String trimSeparators(String text) {
        int start = 0;
        int end = text.length();
        while (start < end && SEPARATORS.indexOf(text.charAt(start)) >= 0) {
            start++;
        }
        while (end > start && SEPARATORS.indexOf(text.charAt(end - 1)) >= 0) {
            end--;
        }
        return text.substring(start, end);
    }

    // ---- characters

    private static PhoneReading empty(boolean zerosOrX) {
        return new PhoneReading(PhoneReading.Outcome.EMPTY, PhoneNumber.empty(), false, null, false, false, false,
                false, zerosOrX, null, null, 0);
    }

    private static PhoneReading refused(PhoneRefusal refusal, int digitCount) {
        return new PhoneReading(PhoneReading.Outcome.REFUSED, PhoneNumber.empty(), false, null, false, false, false,
                false, false, null, refusal, digitCount);
    }

    /** The digits of the number part, without a leading {@code 1} written as its own group or before ten more. */
    private static int digitCount(String body) {
        String digits = asciiDigits(body);
        if (body.startsWith("+") && !body.startsWith("+1")) {
            return digits.length();
        }
        List<String> runs = digitRuns(body);
        boolean leadingOne = !runs.isEmpty() && ("1".equals(runs.get(0))
                || (digits.length() == 11 && digits.charAt(0) == '1'));
        return leadingOne ? digits.length() - 1 : digits.length();
    }

    private static List<String> digitRuns(String text) {
        List<String> runs = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= text.length(); i++) {
            boolean digit = i < text.length() && isAsciiDigit(text.charAt(i));
            if (digit && start < 0) {
                start = i;
            } else if (!digit && start >= 0) {
                runs.add(text.substring(start, i));
                start = -1;
            }
        }
        return runs;
    }

    private static String asciiDigits(String text) {
        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isAsciiDigit(c)) {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static boolean onlyNumberCharacters(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (!isNumberCharacter(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNumberCharacter(char c) {
        return isAsciiDigit(c) || NUMBER_PUNCTUATION.indexOf(c) >= 0;
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    private static boolean containsLetter(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isLetter(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Zero-width characters, direction marks and isolates, and the byte order mark. */
    private static boolean isInvisible(char c) {
        return (c >= '​' && c <= '‏') || (c >= '‪' && c <= '‮')
                || (c >= '⁠' && c <= '⁤') || (c >= '⁦' && c <= '⁩')
                || c == '﻿' || c == '؜' || c == '᠎';
    }
}
