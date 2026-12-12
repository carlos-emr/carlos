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
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
 * <p>When the rules give no number, each typo fix the route and field allow ({@link
 * PhoneFix#allowedOn}) is tried alone on the value; one is used only when every fix that reads
 * the value gives the same number, and two fixes are never combined. {@link #read} stops there,
 * as a form does. {@link #takeOut} goes on, for the routes that never refuse: the operator's area
 * code for seven digits (step 7, the conversion only), then taking out what is not the number
 * (step 8), which keeps one number that stands on its own and moves the rest as it was sent.
 */
public final class PhoneNumberParser {

    /** Longer input, after the fold, is refused before any pattern runs. */
    public static final int MAX_INPUT_LENGTH = 256;

    // Keep room for a removable "tel:" and one character proving the folded input exceeds the limit.
    private static final int PARSE_PREFIX_LENGTH = MAX_INPUT_LENGTH + 4 + 1;

    /** The longest stretch {@link #classify} offers the library as "a number" beside something else. */
    private static final int MAX_NUMBER_SIDE = 64;
    // The 15-digit E.164 limit excludes the access prefix, an optional trunk zero and the extension.
    private static final int MAX_SIDE_DIGITS = 3 + 15 + 1 + 10;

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
            "(?i)(?:;ext=|(?:[,;] ?)?(?<![a-z])" + LABEL + " ?[.:]? ?)([0-9]{1,10})\\z");
    /** A label with no digits, whole or cut off, maybe after a bracket; or a lone {@code , ; :}. */
    private static final Pattern LEFTOVER_AT_END = Pattern.compile(
            "(?i)(?:(?:[,;] ?)?(?:\\( ?)?(?<![a-z])"
            + "(?:extension|extensio|extensi|extens|exten|exte|extn|ext|ex|e|xtn|xt|x|poste|local|loc|#)"
            + "(?: ?[.:=])?|[,;:])\\z");
    private static final Pattern EXTENSION_FIELD = Pattern.compile(
            "(?i)(?:;ext=|" + LABEL + " ?[.:]? ?)?([0-9]{1,10})");
    /** Digits after a label that are a second number: seven starting 2-9, or ten North American. */
    private static final Pattern TELEPHONE_SHAPED = Pattern.compile("[2-9][0-9]{6}|[2-9][0-9]{2}[2-9][0-9]{6}");

    private static final Pattern NANP = Pattern.compile("[2-9][0-9]{2}[2-9][0-9]{6}");
    /** Canada's 310 numbers: complete as seven digits, with or without a leading 1. */
    private static final Pattern THREE_TEN = Pattern.compile("(?:\\+?1[ .-]?)?310[ .-]?[0-9]{4}");
    private static final Pattern LOCAL_SEVEN = Pattern.compile("[2-9][0-9]{2}[ .-]?[0-9]{4}");
    private static final Pattern PLAIN_E164 = Pattern.compile("\\+[0-9]+");

    /** Fix B: a label (rule 4's or B's own words), maybe in brackets, maybe followed by {@code #}, then digits. */
    private static final String FIX_B = "(?<open>\\( ?)?(?<![a-z])(?<label>extension|extn|ext|xtn|xt|x|poste|ex|local|loc|#)"
            + "(?: ?[.:])? ?(?<hash>#)? ?(?<digits>[0-9]{1,10})(?<close> ?\\))?";
    private static final Pattern FIX_B_AT_END = Pattern.compile("(?i)(?:[,;] ?)?" + FIX_B + "\\z");
    private static final Pattern FIX_B_FIELD = Pattern.compile("(?i)" + FIX_B);
    private static final String DIGITS = "digits";
    /** Fix A's characters: the keys beside or above {@code -}. */
    private static final String STRAY = "=_`";
    /** More stray characters than this are not a slip. */
    private static final int MAX_STRAYS = 4;
    /** Fixes C and J: the number, a separator, and a last group of 2 to 6 digits. */
    private static final Pattern LAST_GROUP = Pattern.compile("(.*[0-9])(?:-| ?[,;] ?| )([0-9]{2,6})");
    private static final Pattern NANP_STORED = Pattern.compile("\\+1[2-9][0-9]{2}[2-9][0-9]{6}");
    private static final Pattern DOUBLE_ZERO = Pattern.compile("00 ?(?=[1-9])");
    /** Fix G's labels, exactly the spec's: {@code T:}, {@code Tel:}, {@code Ph:}, {@code Phone:}; never {@code T.}. */
    private static final Pattern PHONE_LABEL = Pattern.compile("(?i)(?:phone|tel|ph|t): ?");
    /** Fix G's labels on a fax field: {@code F:} and {@code Fax:} only. */
    private static final Pattern FAX_LABEL = Pattern.compile("(?i)(?:fax|f): ?");
    private static final Pattern TOLL_FREE_LETTERS = Pattern.compile("(?i)(?:(\\+?1)[ .-]?)?"
            + "(?:\\((8(?:00|33|44|55|66|77|88))\\)|(8(?:00|33|44|55|66|77|88)))[ .-]?([0-9a-z](?:[ .-]?[0-9a-z]){6})");
    /** ITU-T E.161: the key of each letter A to Z. */
    private static final String KEYPAD = "22233344455566677778889999";
    /** Fix I refuses letters that spell any of these words: they say what the number is, not what to dial. */
    private static final Set<String> I_LABEL_WORDS = Set.of("CELL", "HOME", "WORK", "FAX", "OFFICE", "MOBILE", "PAGER",
            "PAGE", "MAIN", "DESK", "PHONE", "TEL", "EXT", "LOC", "LOCAL", "POSTE", "RES", "BUS", "MOM", "DAD");

    /** Rule 5: what may remain around the digits. */
    private static final String NUMBER_PUNCTUATION = " +-.()/";
    /**
     * Characters that join digits into one run (take-out's "stands on its own"): a space, {@code -},
     * {@code .} and fix A's strays.
     */
    private static final String JOINING = " -." + STRAY;
    /** Brackets, round or square: a group in them that holds a digit or a {@code +} joins like a digit. */
    private static final String OPENING = "([";
    private static final String CLOSING = ")]";
    /** A {@code ,} {@code ;} {@code /} or {@code -} at a moved note's edge only parted it from the number. */
    private static final String NOTE_EDGE = " ,;/-";
    /** An area code an operator may give: first digit 2-9, and not a service code (N11). */
    private static final Pattern OPERATOR_AREA_CODE = Pattern.compile("[2-9](?!11)[0-9]{2}");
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
        return fold(raw, Integer.MAX_VALUE, false).text();
    }

    /** The parser needs only enough text to distinguish a complete input from an overlong one. */
    private static String foldForReading(String raw) {
        return fold(raw, PARSE_PREFIX_LENGTH, false).text();
    }

    /** The folded text (possibly a prefix) and, for take-out, the original character boundaries. */
    private static final class Folded {
        private final String text;
        private final int[] sentAt;
        private final int skip;
        private final String sent;
        private final int sentStart;
        private final int sentEnd;

        private Folded(String text, int[] sentAt, int skip, String sent, int sentStart, int sentEnd) {
            this.text = text;
            this.sentAt = sentAt;
            this.skip = skip;
            this.sent = sent;
            this.sentStart = sentStart;
            this.sentEnd = sentEnd;
        }

        String text() { return text; }

        /** The value as sent from the character folded to {@code start} to the one folded to {@code end - 1}. */
        String sent(int start, int end) {
            return start >= end ? "" : sent.substring(sentAt[skip + start], sentAt[skip + end - 1] + 1);
        }

        /** All of the value as sent, without the spaces around it, a {@code tel:} the fold took off included. */
        String whole() {
            return sent.substring(sentStart, sentEnd);
        }
    }

    private static Folded fold(String raw, int limit, boolean keepPositions) {
        if (raw == null) {
            raw = "";
        }
        StringBuilder out = new StringBuilder(Math.min(raw.length(), 32));
        int[] sentAt = keepPositions ? new int[Math.min(raw.length(), limit)] : null;
        int sentStart = 0;
        int sentEnd = 0;
        int spaceAt = -1;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= '\uFF01' && c <= '\uFF5E') {
                c = (char) (c - 0xFEE0);
            } else if ((c >= '\u2010' && c <= '\u2015') || c == '\u2212') {
                c = '-';
            } else if (isInvisible(c)) {
                continue;
            }
            if (Character.getType(c) == Character.SPACE_SEPARATOR) {
                if (spaceAt < 0) {
                    spaceAt = i;
                }
                continue;
            }
            if (out.isEmpty()) {
                sentStart = i;
            } else if (spaceAt >= 0) {
                appendFolded(out, limit, sentAt, ' ', spaceAt);
            }
            spaceAt = -1;
            appendFolded(out, limit, sentAt, c, i);
            sentEnd = i + 1;
            // Take-out must find the last visible non-space in the original, even on overflow.
            if (out.length() == limit && !keepPositions) {
                break;
            }
        }
        int skip = 0;
        // The URI scheme only: RFC 3966's global form is "tel:+...". "Tel: 604-..." is a label (fix G).
        if (out.length() > 4 && (out.charAt(0) | 0x20) == 't' && (out.charAt(1) | 0x20) == 'e'
                && (out.charAt(2) | 0x20) == 'l' && out.charAt(3) == ':' && out.charAt(4) == '+') {
            skip = 4;
        }
        return new Folded(out.substring(skip), sentAt, skip, raw, sentStart, sentEnd);
    }

    private static void appendFolded(StringBuilder out, int limit, int[] sentAt, char c, int rawIndex) {
        if (out.length() < limit) {
            if (sentAt != null) {
                sentAt[out.length()] = rawIndex;
            }
            out.append(c);
        }
    }

    /**
     * Reads a value by the rules, in the design's order: fold, the preference mark (a patient's
     * number, not on {@link PhoneRoute#SETTER}), placeholder, then rules 4 to 13. A form uses this
     * answer as it is: a refused value is shown back with its reason. The typo fixes (step 6) are
     * tried only when the rules give no number, one at a time, and a fix is used only when all
     * that read the value agree. The operator's area code (step 7) and taking out what is not the
     * number (step 8) are {@link #takeOut}'s.
     *
     * @param raw the value; may be null
     * @param context the field's kind and the route; the kind may not be {@link PhoneFieldKind#EXTENSION}
     * @return empty, a number, or refused with a reason
     */
    public static PhoneReading read(String raw, PhoneReadContext context) {
        return readFolded(foldForReading(raw), context, true);
    }

    /**
     * Whether a stored value's readable form reads back as the same stored value, as a setter
     * reads it. Rule 13's report is not asked for: the library's range check is the costliest
     * step and the answer does not depend on it.
     */
    static boolean readsBackAs(String shown, String stored) {
        PhoneReading reading = readFolded(foldForReading(shown),
                PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.SETTER), false);
        return reading.outcome() == PhoneReading.Outcome.NUMBER && reading.number().stored().equals(stored);
    }

    private static PhoneReading readFolded(String s, PhoneReadContext context, boolean reportRange) {
        Objects.requireNonNull(context, "context");
        if (context.kind() == PhoneFieldKind.EXTENSION) {
            throw new IllegalArgumentException("an extension box is read by readExtension");
        }
        if (s.isEmpty()) {
            return empty(false);
        }
        if (s.length() > MAX_INPUT_LENGTH) {
            return refused(PhoneRefusal.NOT_A_NUMBER, 0);
        }
        String unmarked = withoutMark(s, context);
        boolean marked = unmarked.length() != s.length();
        s = unmarked;
        if (s.isEmpty()) {
            return empty(false);
        }
        if (isPlaceholder(s)) {
            return empty(false);
        }
        if (isZerosOrX(s)) {
            return empty(true);
        }
        Whole whole = whole(s, reportRange);
        if (whole.stored() != null) {
            return number(whole, marked, null, false);
        }
        // Step 6: the typo fixes, never on a setter, and only when the rules give no number.
        Map<PhoneFix, Whole> fixes = fixes(s, context, reportRange);
        PhoneFix used = agreedFix(fixes);
        if (used != null) {
            Whole fixed = fixes.get(used);
            return number(fixed, marked, used, fixed.leftover());
        }
        int digitCount = digitCount(whole.split().number());
        if (whole.split().secondNumber()) {
            return refused(PhoneRefusal.MORE_THAN_ONE_NUMBER, digitCount);
        }
        if (whole.core() == null) {
            return refused(classify(s, whole.split(), digitCount), digitCount);
        }
        return refused(PhoneRefusal.NOT_A_NUMBER, digitCount);
    }

    private static PhoneReading number(Whole whole, boolean marked, PhoneFix fix, boolean leftover) {
        return new PhoneReading(PhoneReading.Outcome.NUMBER, PhoneNumber.fromStored(whole.stored()), marked, fix,
                leftover || whole.split().leftover(), false, whole.core().plainAmbiguous(),
                whole.core().rangeRecognised(), false, null, null, digitCount(whole.split().number()));
    }

    /**
     * What each typo fix allowed for the context reads a value as, tried one at a time on the
     * value as rule 1 folded it, without its preference mark. A fix that does not give one whole
     * number is not in the answer. {@link #read} uses a fix only when every entry gives the same
     * number, and names the earliest letter.
     *
     * @param raw the value
     * @param context the field's kind, the route and what the record says
     * @return each fix that reads the value, in letter order, with its reading
     */
    static Map<PhoneFix, PhoneReading> fixReadings(String raw, PhoneReadContext context) {
        String s = foldForReading(raw);
        if (s.isEmpty() || s.length() > MAX_INPUT_LENGTH) {
            return Map.of();
        }
        Map<PhoneFix, PhoneReading> out = new EnumMap<>(PhoneFix.class);
        for (Map.Entry<PhoneFix, Whole> entry : fixes(withoutMark(s, context), context, true).entrySet()) {
            out.put(entry.getKey(), number(entry.getValue(), false, entry.getKey(), entry.getValue().leftover()));
        }
        return out;
    }

    /**
     * Reads a value for a route that must not refuse (machine interfaces, the CDS import, the
     * conversion): {@link #read}, then the design's steps 7 and 8. Never refused.
     *
     * <ul>
     * <li>Step 7, on the conversion only and in a phone field only (never fax): with an area code
     *     the operator gave, a value that is exactly seven digits grouped as a local number, once
     *     rule 4 has taken off its extension or leftover, is completed. The exchange must not be a
     *     service code, and the completed number must pass every rule. Never after a fix, and never
     *     when a group in brackets holding a digit or a {@code +} follows the seven digits, directly
     *     or after joining characters.</li>
     * <li>Step 8: the first stretch from the left that the rules (steps 5 and 7, never a fix) read
     *     as a number and that stands on its own is kept. Before it, directly or before a run of
     *     joining characters, there is no digit, no {@code +} and no group in round or square
     *     brackets holding a digit or a {@code +}; and no {@code +}, {@code 011} or {@code 00}
     *     through any run of joining characters and opening brackets. After it, directly or after a
     *     run of joining characters, there is no digit. Seven digits are completed only under the
     *     same condition as in step 7. A full number is preferred to seven digits the operator's area
     *     code would complete. So an operator's area code is never used for seven digits that a
     *     bracketed group holding a digit stands beside, before or after, directly or through
     *     joining characters; a group parted from them by anything else ({@code 555-0123 / 250}) is
     *     a note. The rest moves out. With no such stretch the field is emptied and all of the text
     *     moves out.</li>
     * </ul>
     *
     * <p>{@link PhoneReading#movedText()} is the value as it was sent, not as rule 1 folded it: the
     * parts before and after the kept number, each without the spaces, brackets and separators
     * that only parted it from the number (a {@code -} directly before digits stays), joined by one
     * space; or, when the field is emptied, all of the value with only its outer spaces off. A
     * preference mark is never moved when a number is kept, and moves with the rest when none is.
     * The archive always keeps the whole original value; the moved text is the note as typed.
     *
     * @param raw the value; may be null
     * @param context the field's kind, the route, what the record says and the operator's area code
     * @return empty or a number; {@link PhoneReading#movedText()} holds what left the field, or null
     */
    public static PhoneReading takeOut(String raw, PhoneReadContext context) {
        Folded folded = fold(raw, PARSE_PREFIX_LENGTH, true);
        String s = folded.text();
        PhoneReading reading = readFolded(s, context, true);
        if (reading.outcome() != PhoneReading.Outcome.REFUSED) {
            return reading;
        }
        if (s.length() > MAX_INPUT_LENGTH) {
            return emptied(folded, reading.digitCount());
        }
        // Rule 2's mark, by position, so what moves can be cut from the value as sent.
        int from = 0;
        int to = s.length();
        boolean marked = withoutMark(s, context).length() != s.length();
        if (marked) {
            if (s.charAt(0) == '*') {
                from = 1;
                while (from < to && Character.isWhitespace(s.charAt(from))) {
                    from++;
                }
            } else {
                to--;
                while (to > from && Character.isWhitespace(s.charAt(to - 1))) {
                    to--;
                }
            }
        }
        String body = s.substring(from, to);
        String areaCode = completingAreaCode(context);
        if (areaCode != null) {
            Whole completed = bracketedDigitsAfter(body, ownEnd(body, afterDigit(body, 7)))
                    ? null : completed(body, areaCode);                     // step 7
            if (completed != null) {
                return kept(completed, marked, true, null);
            }
        }
        Stretch stretch = firstStandingNumber(body, null);                  // step 8, a full number
        if (stretch == null && areaCode != null) {
            stretch = firstStandingNumber(body, areaCode);                  // seven digits and a note
        }
        if (stretch == null) {
            return emptied(folded, reading.digitCount());
        }
        List<String> pieces = new ArrayList<>(2);
        addNote(pieces, folded, from, from + stretch.start());
        addNote(pieces, folded, from + stretch.end(), to);
        return kept(stretch.whole(), marked, stretch.completed(), pieces.isEmpty() ? null : String.join(" ", pieces));
    }

    /**
     * A stretch of the value that reads as a number.
     *
     * @param start its first character, in the value without its mark
     * @param end one past its last character
     * @param whole what the rules made of it
     * @param completed the operator's area code completed it
     */
    private record Stretch(int start, int end, Whole whole, boolean completed) {
    }

    /** The operator's area code, when step 7 may use it: the conversion, a phone field, a code shaped as one. */
    private static String completingAreaCode(PhoneReadContext context) {
        String areaCode = context.localAreaCode();
        boolean phone = context.kind() == PhoneFieldKind.PHONE || context.kind() == PhoneFieldKind.PATIENT_PHONE;
        return context.route() == PhoneRoute.CONVERSION && phone && areaCode != null
                && OPERATOR_AREA_CODE.matcher(areaCode).matches() ? areaCode : null;
    }

    /**
     * Step 7: seven digits grouped as a local number, once rule 4 has taken off an extension or a
     * leftover, completed with the operator's area code; null when the value is not that or the
     * exchange is a service code. A 310 number never gets here: rule 6 has already read it.
     */
    private static Whole completed(String text, String areaCode) {
        Split split = split(text);
        if (split.secondNumber() || !LOCAL_SEVEN.matcher(split.number()).matches()) {
            return null;
        }
        String local = split.number();
        if (local.charAt(1) == '1' && local.charAt(2) == '1') {
            return null;                                                     // 211 to 911
        }
        String tail = split.tail().isEmpty() ? "" : " " + split.tail();
        Whole w = whole(areaCode + "-" + local + tail, true);
        return w.stored() != null && NANP_STORED.matcher(w.core().e164()).matches() ? w : null;
    }

    /**
     * The first stretch of {@code body}, from the left, that stands on its own and reads as one whole
     * number: by rules 4 to 13 when {@code areaCode} is null, else as seven digits step 7 completes.
     * For each start the longest stretch is tried first, so an extension stays with its number. A
     * stretch ends at a digit or a closing bracket, or at the value's end so that rule 4 drops a
     * leftover label there, and its brackets pair up within it.
     */
    private static Stretch firstStandingNumber(String body, String areaCode) {
        int n = body.length();
        for (int start = 0; start < n; start++) {
            char first = body.charAt(start);
            if (!(isAsciiDigit(first) || first == '(' || first == '+') || !standsOnItsOwnBefore(body, start)) {
                continue;
            }
            for (int end = Math.min(n, start + MAX_NUMBER_SIDE); end > start; end--) {
                char last = body.charAt(end - 1);
                if ((end != n && !isAsciiDigit(last) && last != ')') || !standsOnItsOwnAfter(body, end)) {
                    continue;
                }
                String text = body.substring(start, end);
                if (!bracketsBalance(text)) {
                    continue;                                                // never half of a bracketed group
                }
                int digits = asciiDigits(text).length();
                if (digits < 7 || digits > MAX_SIDE_DIGITS) {
                    continue;
                }
                if (areaCode != null && bracketedDigitsAfter(body, ownEnd(body, end))) {
                    continue;                                        // step 7 case 2: never beside a bracketed area code
                }
                Whole w = areaCode == null ? whole(text, true) : completed(text, areaCode);
                if (w != null && w.stored() != null) {
                    return new Stretch(start, end, w, areaCode != null);
                }
            }
        }
        return null;
    }

    /**
     * Before the stretch, directly or before a run of joining characters, nothing that joins like a
     * digit (a digit, a {@code +}, or a group in round or square brackets that holds either); and
     * no {@code +}, {@code 011} or {@code 00} in front of it through any run of joining characters
     * and opening brackets, which would belong to the number. An opening bracket directly before
     * belongs to the stretch, so it is looked through: {@code 1 (778) 555-0153} has no
     * {@code 778) 555-0153} of its own. So nothing stands on its own in {@code 9-(250) 555-0123},
     * {@code [250] - 555-0123}, {@code 9 -- 555-0123}, {@code (+44) 604-555-0123} or
     * {@code + - 604-555-0123}.
     */
    private static boolean standsOnItsOwnBefore(String s, int stretchStart) {
        // Padding inside a bracket is not a boundary. Look through the entire
        // run, including nested brackets, before checking for preceding digits.
        int before = stretchStart - 1;
        while (before >= 0 && (JOINING.indexOf(s.charAt(before)) >= 0 || OPENING.indexOf(s.charAt(before)) >= 0)) {
            before--;
        }
        return before < 0 || !joinsLikeADigit(s, before);
    }

    /** A digit, a {@code +}, or the closing bracket of a group (round or square) that holds a digit or a {@code +}. */
    private static boolean joinsLikeADigit(String s, int at) {
        char c = s.charAt(at);
        if (isAsciiDigit(c) || c == '+') {
            return true;
        }
        if (CLOSING.indexOf(c) < 0) {
            return false;
        }
        int depth = 0;
        int open = at;
        for (; open > 0; open--) {
            char b = s.charAt(open);
            if (CLOSING.indexOf(b) >= 0) {
                depth++;
            } else if (OPENING.indexOf(b) >= 0 && --depth == 0) {
                break;
            }
        }
        for (int i = open; i < at; i++) {
            if (isAsciiDigit(s.charAt(i)) || s.charAt(i) == '+') {
                return true;                                        // an unpaired bracket's group runs from the start
            }
        }
        return false;
    }

    /**
     * No digit after the stretch, directly or after a run of joining characters. A closing bracket
     * (round or square) directly after belongs to the stretch, so it is looked through:
     * {@code (1 604 555 0123)-4} does not stand on its own. A bracketed group after the number
     * does not join it: {@code 604-555-1234 (22)} keeps the number and moves {@code 22}.
     */
    private static boolean standsOnItsOwnAfter(String s, int stretchEnd) {
        int after = ownEnd(s, stretchEnd);
        return after == s.length() || !isAsciiDigit(s.charAt(after));
    }

    /** Skip closing brackets and their padding so a trailing digit cannot be left behind. */
    private static int ownEnd(String s, int end) {
        while (end < s.length() && (JOINING.indexOf(s.charAt(end)) >= 0 || CLOSING.indexOf(s.charAt(end)) >= 0)) {
            end++;
        }
        return end;
    }

    /**
     * Whether a group in brackets (round or square) that holds a digit or a {@code +} follows
     * {@code at}, directly or after joining characters. Seven digits with one after them are not
     * completed: {@code 555-0123 (250)} may have its area code written after it.
     */
    private static boolean bracketedDigitsAfter(String s, int at) {
        int open = at;
        while (open < s.length() && JOINING.indexOf(s.charAt(open)) >= 0) {
            open++;
        }
        if (open == s.length() || OPENING.indexOf(s.charAt(open)) < 0) {
            return false;
        }
        int close = closingBracket(s, open, s.length());
        int end = close < 0 ? s.length() : close;
        for (int i = open + 1; i < end; i++) {
            if (isAsciiDigit(s.charAt(i)) || s.charAt(i) == '+') {
                return true;
            }
        }
        return false;
    }

    /** One past the {@code n}th ASCII digit of {@code s}; {@code s.length()} when it has fewer. */
    private static int afterDigit(String s, int n) {
        int seen = 0;
        for (int i = 0; i < s.length(); i++) {
            if (isAsciiDigit(s.charAt(i)) && ++seen == n) {
                return i + 1;
            }
        }
        return s.length();
    }

    /**
     * Adds the text in {@code [start, end)} of the folded value, as it was sent, without what only
     * parted it from the number: spaces and {@code , ; / -} at its edges (a {@code .} only at its
     * start, so {@code Dr.} keeps its own), a bracket pair (round or square) around all of it, and a
     * bracket left unpaired at an edge. A {@code :} stays: {@code T:} and {@code Cell:} are notes. So does a
     * {@code -} directly before digits: {@code -28775216} is what is left of a country code dropped.
     */
    private static void addNote(List<String> pieces, Folded folded, int start, int end) {
        String s = folded.text();
        int a = start;
        int b = end;
        boolean changed = true;
        while (changed && a < b) {
            changed = false;
            while (a < b && (NOTE_EDGE.indexOf(s.charAt(a)) >= 0 || s.charAt(a) == '.')
                    && !(s.charAt(a) == '-' && a + 1 < b && isAsciiDigit(s.charAt(a + 1)))) {
                a++;                                                 // "-28775216" keeps its "-": it may be what is left of a country code
                changed = true;
            }
            while (b > a && NOTE_EDGE.indexOf(s.charAt(b - 1)) >= 0) {
                b--;
                changed = true;
            }
            if (b - a >= 2 && OPENING.indexOf(s.charAt(a)) >= 0 && CLOSING.indexOf(s.charAt(b - 1)) >= 0
                    && closingBracket(s, a, b) == b - 1) {
                a++;
                b--;
                changed = true;
            } else if (a < b && (CLOSING.indexOf(s.charAt(a)) >= 0
                    || (OPENING.indexOf(s.charAt(a)) >= 0 && closingBracket(s, a, b) < 0))) {
                a++;
                changed = true;
            } else if (b > a && (OPENING.indexOf(s.charAt(b - 1)) >= 0
                    || (CLOSING.indexOf(s.charAt(b - 1)) >= 0 && openingBracket(s, a, b - 1) < 0))) {
                b--;
                changed = true;
            }
        }
        if (a < b) {
            pieces.add(folded.sent(a, b));
        }
    }

    /** Whether every bracket in {@code text} is closed in it, and none closes before it opens. */
    private static boolean bracketsBalance(String text) {
        int depth = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')' && --depth < 0) {
                return false;
            }
        }
        return depth == 0;
    }

    /** The index of the bracket (round or square) that closes the one at {@code open}, before {@code end}; else -1. */
    private static int closingBracket(String s, int open, int end) {
        int depth = 0;
        for (int i = open; i < end; i++) {
            if (OPENING.indexOf(s.charAt(i)) >= 0) {
                depth++;
            } else if (CLOSING.indexOf(s.charAt(i)) >= 0 && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    /** The index of the bracket that opens the one at {@code close}, from {@code start} on; else -1. */
    private static int openingBracket(String s, int start, int close) {
        int depth = 0;
        for (int i = close; i >= start; i--) {
            if (CLOSING.indexOf(s.charAt(i)) >= 0) {
                depth++;
            } else if (OPENING.indexOf(s.charAt(i)) >= 0 && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static PhoneReading kept(Whole whole, boolean marked, boolean areaCodeAdded, String moved) {
        return new PhoneReading(PhoneReading.Outcome.NUMBER, PhoneNumber.fromStored(whole.stored()), marked, null,
                whole.split().leftover(), areaCodeAdded, whole.core().plainAmbiguous(),
                whole.core().rangeRecognised(), false, moved, null, digitCount(whole.split().number()));
    }

    /** Step 8's last case: nothing stands on its own as a number, so all of the value moves, as sent. */
    private static PhoneReading emptied(Folded folded, int digitCount) {
        return new PhoneReading(PhoneReading.Outcome.EMPTY, PhoneNumber.empty(), false, null, false, false, false,
                false, false, folded.whole(), null, digitCount);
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
        String s = foldForReading(raw);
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
            if (PhoneFix.B.allowedOn(route, PhoneFieldKind.EXTENSION)) {
                Matcher b = FIX_B_FIELD.matcher(s);
                if (b.matches() && isFixB(b) && !TELEPHONE_SHAPED.matcher(b.group(DIGITS)).matches()) {
                    return new ExtensionReading(PhoneReading.Outcome.NUMBER, b.group(DIGITS), PhoneFix.B, null);
                }
            }
        }
        return new ExtensionReading(PhoneReading.Outcome.REFUSED, "", null, null);
    }

    /** Rule 1 folds spaces to ASCII space. Control characters, including tabs, must survive. */
    private static String trimFoldedSpaces(String text) {
        int start = text.startsWith(" ") ? 1 : 0;
        int end = text.endsWith(" ") && text.length() > start ? text.length() - 1 : text.length();
        return text.substring(start, end);
    }

    /** Rule 2: one {@code *} at the start or end of a patient's number, never on a setter; the value without it. */
    private static String withoutMark(String s, PhoneReadContext context) {
        if (context.kind() == PhoneFieldKind.PATIENT_PHONE && context.route() != PhoneRoute.SETTER
                && s.indexOf('*') == s.lastIndexOf('*') && (s.charAt(0) == '*' || s.charAt(s.length() - 1) == '*')) {
            return trimFoldedSpaces(s.charAt(0) == '*' ? s.substring(1) : s.substring(0, s.length() - 1));
        }
        return s;
    }

    // ---- rules 4 to 13 as one step, which every fix's result must pass

    /**
     * What rules 4 to 13 make of a value.
     *
     * @param split rule 4's answer
     * @param core rules 5 to 13 on the number part, or null
     * @param stored the stored form when the value is one whole number, else null
     * @param leftover a fix took a leftover off before the rules ran (C and J only)
     */
    private record Whole(Split split, Core core, String stored, boolean leftover) {
    }

    private static Whole whole(String s, boolean reportRange) {
        Split split = split(s);
        if (split.secondNumber()) {
            return new Whole(split, null, null, false);
        }
        Core core = core(split.number(), reportRange);
        if (core == null) {
            return new Whole(split, null, null, false);
        }
        String stored = core.e164() + (split.extension() == null ? "" : EXT_MARK + split.extension());
        return new Whole(split, core, PhoneNumber.isStoredShape(stored) ? stored : null, false);
    }

    // ---- step 6: the typo fixes

    /**
     * Each allowed fix, tried by itself on {@code s} (folded, without its mark), with its result
     * when that is one whole number. Each fix only builds a candidate text; the rules read it.
     */
    private static Map<PhoneFix, Whole> fixes(String s, PhoneReadContext context, boolean reportRange) {
        Map<PhoneFix, Whole> out = new EnumMap<>(PhoneFix.class);
        if (s.isEmpty()) {
            return out;
        }
        for (PhoneFix fix : PhoneFix.values()) {
            if (!fix.allowedOn(context.route(), context.kind())) {
                continue;
            }
            Whole result = switch (fix) {
                case A -> fixA(s, reportRange);
                case B -> fixB(s, reportRange);
                case C -> fixCJ(s, reportRange, false);
                case D -> fixD(s, reportRange);
                case E -> fixE(s, reportRange);
                case G -> fixG(s, context.kind(), reportRange);
                case I -> fixI(s, reportRange);
                case J -> fixCJ(s, reportRange, true);
                case K -> fixK(s, context.recordRegion(), reportRange);
            };
            if (result != null && result.stored() != null) {
                out.put(fix, result);
            }
        }
        return out;
    }

    /** The fix to name: the earliest letter, when every fix that reads the value gives the same number; else null. */
    private static PhoneFix agreedFix(Map<PhoneFix, Whole> fixes) {
        PhoneFix first = null;
        for (Map.Entry<PhoneFix, Whole> entry : fixes.entrySet()) {
            if (first == null) {
                first = entry.getKey();
            } else if (!entry.getValue().stored().equals(fixes.get(first).stored())) {
                return null;
            }
        }
        return first;
    }

    private static Whole read(String candidate, boolean reportRange) {
        return candidate == null || candidate.isEmpty() ? null : whole(candidate, reportRange);
    }

    /**
     * Fix A: each {@code =}, {@code _} or backtick between two digits is read as a separator or,
     * where it sits inside a group, removed. Every way of reading the strays is tried; they all
     * keep the same digits, so the ways that read must agree.
     */
    private static Whole fixA(String s, boolean reportRange) {
        List<Integer> strays = new ArrayList<>();
        for (int i = 1; i < s.length() - 1; i++) {
            if (STRAY.indexOf(s.charAt(i)) >= 0 && isAsciiDigit(s.charAt(i - 1)) && isAsciiDigit(s.charAt(i + 1))) {
                strays.add(i);
            }
        }
        if (strays.isEmpty() || strays.size() > MAX_STRAYS) {
            return null;
        }
        Whole agreed = null;
        for (int ways = 0; ways < 1 << strays.size(); ways++) {
            StringBuilder candidate = new StringBuilder(s);
            for (int k = strays.size() - 1; k >= 0; k--) {
                int at = strays.get(k);
                if ((ways & (1 << k)) == 0) {
                    candidate.setCharAt(at, '-');
                } else {
                    candidate.deleteCharAt(at);
                }
            }
            Whole w = read(candidate.toString(), reportRange);
            if (w != null && w.stored() != null) {
                if (agreed != null && !agreed.stored().equals(w.stored())) {
                    return null;
                }
                agreed = agreed == null ? w : agreed;
            }
        }
        return agreed;
    }

    /** Fix B: an extension spelled {@code ex}, {@code loc}, {@code local}, in brackets with its label, or {@code label #}. */
    private static Whole fixB(String s, boolean reportRange) {
        Matcher m = FIX_B_AT_END.matcher(s);
        if (!m.find() || !isFixB(m)) {
            return null;
        }
        String number = trimFoldedSpaces(s.substring(0, m.start()));
        return number.isEmpty() ? null : read(number + " x" + m.group(DIGITS), reportRange);
    }

    /** Whether a match of a fix B pattern holds one of B's own spellings, not only one rule 4 reads. */
    private static boolean isFixB(Matcher m) {
        boolean open = m.group("open") != null;
        boolean close = m.group("close") != null;
        if (open != close) {
            return false;
        }
        String label = m.group("label").toLowerCase(Locale.ROOT);
        boolean ownWord = label.equals("ex") || label.equals("loc") || label.equals("local");
        return ownWord || open || (m.group("hash") != null && !label.equals("#"));
    }

    /**
     * Fix C (grouped 3-3-4) and fix J (ten digits with no breaks, with or without a leading
     * {@code 1}): a whole North American number, then {@code -}, {@code ,}, {@code ;} or a space
     * and a last group of 2 to 6 digits, which becomes the extension. A number that already has
     * an extension gets no second one.
     */
    private static Whole fixCJ(String s, boolean reportRange, boolean unbroken) {
        Split split = split(s);
        if (split.extension() != null) {
            return null;
        }
        Matcher m = LAST_GROUP.matcher(split.number());
        if (!m.matches()) {
            return null;
        }
        String number = m.group(1);
        List<String> runs = digitRuns(number);
        boolean shaped = unbroken ? isUnbrokenTen(number, runs) : isGroupedThreeThreeFour(runs);
        if (!shaped) {
            return null;
        }
        Whole w = read(number + " x" + m.group(2), reportRange);
        if (w == null || w.stored() == null || !NANP_STORED.matcher(w.core().e164()).matches()) {
            return null;
        }
        return new Whole(w.split(), w.core(), w.stored(), split.leftover());
    }

    private static boolean isGroupedThreeThreeFour(List<String> runs) {
        List<String> groups = runs.size() == 4 && "1".equals(runs.get(0)) ? runs.subList(1, 4) : runs;
        return groups.size() == 3 && groups.get(0).length() == 3 && groups.get(1).length() == 3
                && groups.get(2).length() == 4;
    }

    private static boolean isUnbrokenTen(String number, List<String> runs) {
        if (runs.size() == 1) {
            String run = runs.get(0);
            return run.length() == 10 || (run.length() == 11 && run.charAt(0) == '1');
        }
        return runs.size() == 2 && "1".equals(runs.get(0)) && runs.get(1).length() == 10 && number.indexOf('(') < 0;
    }

    /** Fix D: the international prefix {@code 00} at the start, before a digit 1 to 9, read as {@code +}. */
    private static Whole fixD(String s, boolean reportRange) {
        Matcher m = DOUBLE_ZERO.matcher(s);
        return m.lookingAt() ? read("+" + s.substring(m.end()), reportRange) : null;
    }

    /**
     * Fix E: after {@code +} or {@code 011} and a country code whose numbers drop a trunk
     * {@code 0}, a {@code 0} written next (not in brackets, which rule 8 already allows) is removed.
     */
    private static Whole fixE(String s, boolean reportRange) {
        int i = s.startsWith("+") ? 1 : s.startsWith("011") ? 3 : -1;
        if (i < 0) {
            return null;
        }
        if (i < s.length() && s.charAt(i) == ' ') {
            i++;
        }
        // Country codes are prefix-free: the first digits that name one are the country code.
        StringBuilder code = new StringBuilder(3);
        while (i < s.length() && isAsciiDigit(s.charAt(i)) && code.length() < 3) {
            code.append(s.charAt(i++));
            if (isCountryCode(code.toString())) {
                if (i < s.length() && " -.".indexOf(s.charAt(i)) >= 0) {
                    i++;
                }
                return i < s.length() && s.charAt(i) == '0' ? trunkZeroAfter(s, i, code.toString(), reportRange) : null;
            }
        }
        return null;
    }

    private static Whole trunkZeroAfter(String s, int zero, String countryCode, boolean reportRange) {
        if ("1".equals(countryCode)) {
            return null;
        }
        String region = Library.UTIL.getRegionCodeForCountryCode(Integer.parseInt(countryCode));
        if (!Library.UTIL.getSupportedRegions().contains(region) || !"0".equals(Library.UTIL.getNddPrefixForRegion(region, true))) {
            return null;
        }
        return read(s.substring(0, zero) + s.substring(zero + 1), reportRange);
    }

    private static boolean isCountryCode(String digits) {
        return !digits.isEmpty() && digits.charAt(0) != '0'
                && !"ZZ".equals(Library.UTIL.getRegionCodeForCountryCode(Integer.parseInt(digits)));
    }

    /** Fix G: a label that only repeats the field's kind, before the number. */
    private static Whole fixG(String s, PhoneFieldKind kind, boolean reportRange) {
        Pattern label = switch (kind) {
            case PHONE, PATIENT_PHONE -> PHONE_LABEL;
            case FAX -> FAX_LABEL;
            case EXTENSION -> null;
        };
        if (label == null) {
            return null;
        }
        Matcher m = label.matcher(s);
        return m.lookingAt() ? read(s.substring(m.end()), reportRange) : null;
    }

    /**
     * Fix I: a toll-free area code written in digits, then exactly seven digits and letters (at
     * least one a letter, no word of them a label), then maybe an extension. The letters are read
     * by the telephone keypad (ITU-T E.161) and the number is written 3-3-4.
     */
    private static Whole fixI(String s, boolean reportRange) {
        Split split = split(s);
        Matcher m = TOLL_FREE_LETTERS.matcher(split.number());
        if (!m.matches()) {
            return null;
        }
        String area = m.group(2) != null ? m.group(2) : m.group(3);
        String written = m.group(4);
        // Whole letter runs, not substrings: 555-CELL names the line, but MYCELL1 and PRESENT
        // (which holds RES) are words to dial.
        for (String word : written.split("[^A-Za-z]+")) {
            if (I_LABEL_WORDS.contains(word.toUpperCase(Locale.ROOT))) {
                return null;
            }
        }
        StringBuilder digits = new StringBuilder(7);
        boolean letter = false;
        for (int i = 0; i < written.length(); i++) {
            char c = Character.toUpperCase(written.charAt(i));
            if (c >= 'A' && c <= 'Z') {
                letter = true;
                digits.append(KEYPAD.charAt(c - 'A'));
            } else if (isAsciiDigit(c)) {
                digits.append(c);
            }
        }
        if (!letter || digits.length() != 7) {
            return null;
        }
        String lead = m.group(1) == null ? "" : m.group(1) + " ";
        String tail = split.tail().isEmpty() ? "" : " " + split.tail();
        return read(lead + area + "-" + digits.substring(0, 3) + "-" + digits.substring(3) + tail, reportRange);
    }

    /**
     * Fix K: on a record that states a country outside North America, a number in that country's
     * national style or with its country code and no {@code +} or {@code 011}. The digits must be
     * the country code (if written) and the national number, or the national number with or
     * without the trunk {@code 0}, and the library must call the result a valid number of that
     * country. Rule 9 is the only
     * rule it stands in for: the record's country is the {@code +}.
     */
    private static Whole fixK(String s, String recordRegion, boolean reportRange) {
        if (recordRegion == null) {
            return null;
        }
        String region = recordRegion.toUpperCase(Locale.ROOT);
        PhoneNumberUtil util = Library.UTIL;
        if (!util.getSupportedRegions().contains(region)) {
            return null;
        }
        int countryCode = util.getCountryCodeForRegion(region);
        if (countryCode == 1) {
            return null;                                     // Canada, the United States and the rest of NANP
        }
        Split split = split(s);
        String body = split.number();
        if (!onlyNumberCharacters(body) || body.indexOf('+') >= 0 || body.startsWith("011") || body.startsWith("00")) {
            return null;                                     // rule 5, and the explicit forms the rules read
        }
        String typed = asciiDigits(body);
        // A record's country must never reinterpret an area code followed by
        // a complete NANP number as a long national number (e.g. in Germany).
        if (typed.length() >= 13 && typed.charAt(0) >= '2'
                && (NANP.matcher(typed.substring(3)).matches()
                || (typed.charAt(3) == '1' && NANP.matcher(typed.substring(4)).matches()))) {
            return null;
        }
        String cc = Integer.toString(countryCode);
        String trunk = util.getNddPrefixForRegion(region, true);
        // The national number as written, or after the trunk 0, or after the country code. A
        // country code and a trunk 0 together are two slips (fixes E and K), so never both.
        List<String> nationals = new ArrayList<>(3);
        if ("0".equals(trunk) && typed.startsWith("0")) {
            nationals.add(typed.substring(1));
        } else {
            nationals.add(typed);
        }
        if (typed.startsWith(cc)) {
            nationals.add(typed.substring(cc.length()));
        }
        String found = null;
        for (String national : nationals) {
            if (national.isEmpty() || (national.charAt(0) == '0' && "0".equals(trunk))) {
                continue;
            }
            if (isValidFor(cc + national, region)) {
                if (found != null && !found.equals(national)) {
                    return null;                             // two readings: which is meant cannot be known
                }
                found = national;
            }
        }
        if (found == null) {
            return null;
        }
        // Read as the country code, a trunk 0 and the rest, the digits are two slips and are not
        // used; but where that too is a valid number, which one is meant cannot be known.
        if ("0".equals(trunk) && typed.startsWith(cc + "0")) {
            String twoSlips = typed.substring(cc.length() + 1);
            if (!twoSlips.equals(found) && isValidFor(cc + twoSlips, region)) {
                return null;
            }
        }
        String tail = split.tail().isEmpty() ? "" : " " + split.tail();
        return read("+" + cc + " " + found + tail, reportRange);
    }

    private static boolean isValidFor(String digits, String region) {
        try {
            Phonenumber.PhoneNumber parsed = Library.UTIL.parse("+" + digits, "ZZ");
            return Library.UTIL.isValidNumberForRegion(parsed, region)
                    && digits.equals(parsed.getCountryCode() + Library.UTIL.getNationalSignificantNumber(parsed));
        } catch (NumberParseException | RuntimeException e) {
            return false;
        }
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
     * @param tail the text after the number part: the extension with its label, or the leftover; else empty
     */
    private record Split(String number, String extension, boolean leftover, boolean secondNumber, String tail) {
    }

    /** A partial phone is a valid merge query. Free text containing incidental digits is not. */
    public static boolean isPhoneSearch(String text) {
        String base = split(fold(text == null ? "" : text)).number();
        return onlyNumberCharacters(base) && !asciiDigits(base).isEmpty();
    }

    /**
     * Search by the complete base and, only if given, the extension. Reuse rule 4 even
     * for legacy text that cannot be interpreted as a whole number. Resolve explicit international prefixes as on the search form.
     */
    public static SearchTerm searchTerm(String text) {
        Split parts = split(fold(text == null ? "" : text));
        String base = parts.number();
        String digits = base.replaceAll("[^0-9]", "");
        if (base.startsWith("+") || base.startsWith("011") || base.startsWith("00")) {
            PhoneNumber number = read(base, PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.FORM)).number();
            if (number.isNumber()) digits = number.e164().substring(1);
            else if (base.startsWith("011") && digits.length() > 3) digits = digits.substring(3);
        }
        if (digits.length() == 11 && digits.startsWith("1") || digits.length() == 8 && digits.startsWith("1310")) {
            digits = digits.substring(1);
        }
        return new SearchTerm(digits, Objects.toString(parts.extension(), ""));
    }

    /** A digit-only comparison key, never the printed or dialled value. */
    public record SearchTerm(String digits, String extension) {
        public boolean matches(String stored, java.util.function.Supplier<String> separateExtension) {
            SearchTerm candidate = searchTerm(stored);
            if (digits.isEmpty() || !digits.equals(candidate.digits())) return false;
            if (extension.isEmpty()) return true;
            String actual = candidate.extension();
            if (actual.isEmpty()) actual = readExtension(separateExtension.get(), PhoneRoute.SETTER).digits();
            return extension.equals(actual);
        }
    }

    /** Rule 4. */
    private static Split split(String s) {
        Matcher m = EXTENSION_AT_END.matcher(s);
        if (m.find() && m.start() > 0) {
            String number = trimFoldedSpaces(s.substring(0, m.start()));
            if (!number.isEmpty()) {
                String extension = m.group(1);
                return new Split(number, extension, false, TELEPHONE_SHAPED.matcher(extension).matches(),
                        s.substring(m.start()));
            }
        }
        Matcher leftover = LEFTOVER_AT_END.matcher(s);
        if (leftover.find() && leftover.start() > 0) {
            String number = trimFoldedSpaces(s.substring(0, leftover.start()));
            if (!number.isEmpty()) {
                return new Split(number, null, true, false, s.substring(leftover.start()));
            }
        }
        return new Split(s, null, false, false, "");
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
     * A side worth giving the library: at least seven digits in at most {@link #MAX_NUMBER_SIDE}
     * characters, which holds any readable number with a ten-digit extension. The bound keeps a
     * hostile value from sending hundreds of long strings to the library.
     */
    private static boolean couldBeNumber(String text) {
        if (text.length() > MAX_NUMBER_SIDE) {
            return false;
        }
        int digits = asciiDigits(text).length();
        return digits >= 7 && digits <= MAX_SIDE_DIGITS;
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
        return (c >= 0x200B && c <= 0x200F) || (c >= 0x202A && c <= 0x202E)
                || (c >= 0x2060 && c <= 0x2064) || (c >= 0x2066 && c <= 0x2069)
                || c == 0xFEFF || c == 0x061C || c == 0x180E;
    }
}
