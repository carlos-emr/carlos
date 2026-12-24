/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Taking out what is not the number (the design's step 8, with step 7's area code): the two properties
 * the design leans on, over generated values, and the form's answer for every take-out case in the shared
 * case file. The generated values use only fictional numbers ({@code 555-01XX}) and a fixed seed.
 */
@Tag("unit")
@DisplayName("taking out what is not the number")
class PhoneTakeOutUnitTest {

    private static final long SEED = 20261212L;
    private static final int COUNT = 100_000;
    /** Take-out's joining characters: a space, {@code -}, {@code .} and fix A's strays. */
    private static final String JOINING = " -.=_`";
    /** Characters that may sit between the digits of a number as typed. */
    private static final String NUMBER_PUNCTUATION = " -.()/";
    /** What may be dropped without being moved: it is not part of what the value says. */
    private static final String SEPARATORS = " ,;:/-.()[]";
    private static final String OPENERS = "([";
    private static final String CLOSERS = ")]";
    /** What may stand between a {@code +}, {@code 011} or {@code 00} and the digits in a number's own text. */
    private static final String NUMBER_TEXT = NUMBER_PUNCTUATION + JOINING + "([";
    /** What an extension label or a dropped leftover label is written with. */
    private static final String LABEL = "extnsiopclaEXTNSIOPCLA#=";
    private static final Set<String> FORM_REASONS = Set.of("noteBesideNumber", "moreThanOneNumber",
            "areaCodeNeeded", "digitCount", "notANumber");

    /** The spec's form-message table ("Typing a number on a form"), value by value. */
    private static final Map<String, PhoneRefusal> MESSAGE_TABLE = messageTable();

    /** A generated value, the context it was read for, and what take-out made of it. */
    private record Sample(String input, PhoneReadContext context, PhoneReading reading) {
    }

    private static List<Sample> samples;

    @Test
    @DisplayName("a kept number is never cut out of a longer run of digits")
    void shouldNeverCutANumber_outOfALongerRunOfDigits() {
        List<String> failures = new ArrayList<>();
        int kept = 0;
        for (Sample sample : samples()) {
            PhoneReading r = sample.reading();
            if (r.outcome() != PhoneReading.Outcome.NUMBER || r.fix() != null) {
                continue;                       // a fix's own changes are held by PhoneFixUnitTest
            }
            if (r.movedText() != null || r.areaCodeAdded()) {
                kept++;
            }
            if (standingSpans(PhoneNumberParser.fold(sample.input()), r).isEmpty()) {
                failures.add(describe(sample));
            }
        }
        assertThat(kept).as("take-out kept a number often enough to test").isGreaterThan(5_000);
        assertThat(failures.subList(0, Math.min(failures.size(), 10))).as(failures.size() + " numbers cut out of longer runs")
                .isEmpty();
    }

    @Test
    @DisplayName("take-out never refuses, and moves everything it does not keep")
    void shouldNeverReturnRefused_fromTakeOut() {
        List<String> failures = new ArrayList<>();
        int moved = 0;
        int emptied = 0;
        for (Sample sample : samples()) {
            PhoneReading r = sample.reading();
            if (r.outcome() == PhoneReading.Outcome.REFUSED) {
                failures.add("refused: " + describe(sample));
                continue;
            }
            if (r.movedText() != null) {
                moved++;
                if (r.outcome() == PhoneReading.Outcome.EMPTY) {
                    emptied++;
                }
            }
            if (r.fix() == null && !accountedFor(sample)) {
                failures.add("not accounted for: " + describe(sample) + " moved " + r.movedText());
            }
        }
        assertThat(moved).as("values with text moved out").isGreaterThan(20_000);
        assertThat(emptied).as("values emptied").isGreaterThan(5_000);
        assertThat(failures.subList(0, Math.min(failures.size(), 10))).as(failures.size() + " failures").isEmpty();
    }

    @Test
    @DisplayName("a form refuses, with the table's reason, what take-out would take apart")
    void shouldRefuseOnAForm_whatTakeOutWouldTakeApart() throws IOException {
        SoftAssertions softly = new SoftAssertions();
        MESSAGE_TABLE.forEach((value, reason) -> {
            PhoneReading form = PhoneNumberParser.read(value, PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.FORM));
            softly.assertThat(form.outcome()).as("table: " + value).isEqualTo(PhoneReading.Outcome.REFUSED);
            softly.assertThat(form.refusal()).as("table: " + value).isEqualTo(reason);
        });
        int takeOutCases = 0;
        for (JsonNode c : PhoneNumberCasesUnitTest.loadCases()) {
            if (!"takeOut".equals(c.path("operation").asText())) {
                continue;
            }
            takeOutCases++;
            String name = c.get("name").asText();
            String value = c.get("value").asText();
            PhoneReadContext own = PhoneNumberCasesUnitTest.context(c);
            PhoneReading ownReading = PhoneNumberParser.read(value, own);
            String expected = c.hasNonNull("formRefusal") ? c.get("formRefusal").asText() : null;
            if (expected == null) {
                // Nothing to take apart: the rules read the value as it is, and take-out gives the same.
                softly.assertThat(ownReading.outcome()).as(name + ": read as it is").isEqualTo(PhoneReading.Outcome.NUMBER);
                softly.assertThat(PhoneNumberParser.takeOut(value, own)).as(name).isEqualTo(ownReading);
                continue;
            }
            softly.assertThat(expected).as(name + ": a form's reason").isIn(FORM_REASONS);
            if (MESSAGE_TABLE.containsKey(value)) {
                softly.assertThat(expected).as(name + ": the message table's reason").isEqualTo(suffix(MESSAGE_TABLE.get(value)));
            }
            softly.assertThat(ownReading.outcome()).as(name + ": refused before take-out").isEqualTo(PhoneReading.Outcome.REFUSED);
            PhoneReading form = PhoneNumberParser.read(value, PhoneReadContext.of(own.kind(), PhoneRoute.FORM));
            softly.assertThat(form.outcome()).as(name + ": on a form").isEqualTo(PhoneReading.Outcome.REFUSED);
            softly.assertThat(form.refusal() == null ? null : suffix(form.refusal())).as(name + ": form refusal")
                    .isEqualTo(expected);
        }
        softly.assertThat(takeOutCases).as("take-out cases").isGreaterThan(100);
        softly.assertAll();
    }

    // ---- the generated values

    private static synchronized List<Sample> samples() {
        if (samples == null) {
            Random random = new Random(SEED);
            PhoneFieldKind[] kinds = {PhoneFieldKind.PHONE, PhoneFieldKind.FAX, PhoneFieldKind.PATIENT_PHONE};
            PhoneRoute[] routes = {PhoneRoute.CONVERSION, PhoneRoute.MACHINE, PhoneRoute.CDS_IMPORT};
            List<Sample> out = new ArrayList<>(COUNT + REVIEWED.length * 18);
            for (String input : REVIEWED) {
                for (PhoneFieldKind kind : kinds) {
                    for (PhoneRoute route : routes) {
                        for (String areaCode : new String[] {"604", null}) {
                            PhoneReadContext context = new PhoneReadContext(kind, route, null, areaCode);
                            out.add(new Sample(input, context, PhoneNumberParser.takeOut(input, context)));
                        }
                    }
                }
            }
            for (int i = 0; i < COUNT; i++) {
                String input = generate(random);
                PhoneReadContext context = new PhoneReadContext(kinds[random.nextInt(kinds.length)],
                        routes[random.nextInt(routes.length)], null, random.nextBoolean() ? "604" : null);
                out.add(new Sample(input, context, PhoneNumberParser.takeOut(input, context)));
            }
            samples = out;
        }
        return samples;
    }

    /** Values a review found the parser getting wrong, read in every context alongside the generated ones. */
    private static final String[] REVIEWED = {"9-(250) 555-0123", "+ (250) 555-0123", "011 (250) 555-0123",
        "9 (250) 555-0123", "[250] 555-0123", "(+44) 604-555-0123", "(011) 604-555-0123", "+ - 604-555-0123",
        "+--604-555-0123", "011 - 604-555-0123", "00 - 604-555-0123", "[250] - 555-0123", "[250] -- 555-0123",
        "9 -- 555-0123", "9 - (250) 555-0123", "555-0123 (250)", "555-0123 [250]", "555-0123 / 250",
        "(after 5pm) 604-555-0123"};
    private static final String[] AREAS = {"604", "250", "778", "416"};
    private static final String[] NANP_FORMATS = {"%s-555-%s", "(%s) 555-%s", "%s.555.%s", "%s 555 %s",
        "1-%s-555-%s", "+1 %s 555 %s", "%s555%s", "1 (%s) 555-%s"};
    private static final String[] SEVEN_FORMATS = {"555-%s", "555 %s", "555%s", "555.%s"};
    private static final String[] EXTENSIONS = {" x22", " ext. 123", " #4", " x 7785550000", " ext", " loc", ";ext=9"};
    private static final String[] WORDS = {"mom", "Dr Smith", "cell", "or", "after 5pm", "T:", "Fax:", "ext", "loc",
        "unlisted", "x1", "CELL", "home", "n/a", "*"};
    private static final String[] MISC = {"+", "011", "00", "(", ")", "1", "9", "[", "]", "+ -"};
    private static final String[] SEPARATORS_BETWEEN = {"", " ", "-", ".", "=", "_", "`", ", ", " / ", ": ", "; ", "  ",
        " - ", " ", "--", " -- "};

    private static String generate(Random random) {
        int tokens = 1 + random.nextInt(4);
        StringBuilder out = new StringBuilder();
        for (int t = 0; t < tokens; t++) {
            if (t > 0) {
                out.append(SEPARATORS_BETWEEN[random.nextInt(SEPARATORS_BETWEEN.length)]);
            }
            String token = token(random);
            int bracket = random.nextInt(20);
            out.append(bracket < 2 ? "(" + token + ")" : bracket == 2 ? "[" + token + "]" : token);
        }
        return out.toString();
    }

    private static String token(Random random) {
        int kind = random.nextInt(100);
        String line = "01" + random.nextInt(10) + random.nextInt(10);
        String token;
        if (kind < 32) {
            token = String.format(NANP_FORMATS[random.nextInt(NANP_FORMATS.length)], AREAS[random.nextInt(AREAS.length)], line);
        } else if (kind < 47) {
            token = String.format(SEVEN_FORMATS[random.nextInt(SEVEN_FORMATS.length)], line);
        } else if (kind < 50) {
            token = "+44 20 7946 0958";
        } else if (kind < 75) {
            return WORDS[random.nextInt(WORDS.length)];
        } else if (kind < 90) {
            StringBuilder digits = new StringBuilder();
            int length = 1 + random.nextInt(12);
            for (int i = 0; i < length; i++) {
                digits.append(random.nextInt(10));
            }
            return digits.toString();
        } else {
            return MISC[random.nextInt(MISC.length)];
        }
        return random.nextInt(5) == 0 ? token + EXTENSIONS[random.nextInt(EXTENSIONS.length)] : token;
    }

    // ---- "stands on its own", checked independently of the parser

    /**
     * Where the kept number was typed in the value: from its {@code +}, {@code 011} or {@code 00} (or its
     * own opening bracket, or its first digit) to past its last digit, its extension and its own closing
     * bracket, or to the end of the value when a leftover label was dropped there.
     */
    private record Span(int from, int to) {
    }

    /**
     * Every place the kept number's digits were typed and stand on its own, by the design's words and not
     * by the parser's code: directly before it, or before a run of joining characters, no digit, no
     * {@code +} and no bracket group holding a digit or a {@code +}; no {@code +}, {@code 011} or
     * {@code 00} in front, through any run of joining characters and opening brackets, unless the number
     * is that prefix's international reading; directly after it, or after a run of joining characters,
     * no digit. Seven digits completed with the operator's area code have no bracket group holding a
     * digit or a {@code +} after them, directly or after joining characters.
     */
    private static List<Span> standingSpans(String s, PhoneReading r) {
        String stored = r.number().stored();
        int ext = stored.indexOf(";ext=");
        String all = (ext < 0 ? stored : stored.substring(0, ext)).substring(1);
        String extension = ext < 0 ? null : stored.substring(ext + ";ext=".length());
        List<Span> spans = new ArrayList<>();
        for (String typed : typedForms(all, r.areaCodeAdded())) {
            boolean international = !r.areaCodeAdded() && typed.equals(all);
            for (int i = 0; i < s.length(); i++) {
                int last = digitsFrom(s, i, typed);
                if (last < 0) {
                    continue;
                }
                int from = i > 0 && OPENERS.indexOf(s.charAt(i - 1)) >= 0 ? i - 1 : i;
                int prefix = prefixBefore(s, from, JOINING + OPENERS);
                if (prefix >= 0) {
                    if (!international) {
                        continue;                          // a + or 011 left off to make the number
                    }
                    from = prefix;
                }
                int to = endAfter(s, last, extension);
                if (to < 0 || (r.areaCodeAdded() && bracketedDigitsAfter(s, to))) {
                    continue;                              // "555-0123 (250)": the area code may be written after it
                }
                List<Integer> froms = new ArrayList<>(List.of(from));
                int written = international && prefix < 0 ? prefixBefore(s, from, NUMBER_TEXT) : -1;
                if (written >= 0) {
                    froms.add(written);                    // "+ / 1 604 ...": rule 5 reads the + as the number's own
                }
                for (int f : froms) {
                    if (aloneBefore(s, f)) {
                        spans.add(new Span(f, to));
                        if (r.leftoverDropped()) {
                            spans.add(new Span(f, s.length()));
                        }
                    }
                }
            }
        }
        return spans;
    }

    /** The digits the number could have been typed as: all of them, a North American one without its 1, or the seven completed. */
    private static List<String> typedForms(String all, boolean areaCodeAdded) {
        if (areaCodeAdded) {
            return List.of(all.substring(4));             // the seven digits typed; 1 and the area code were added
        }
        return all.startsWith("1") ? List.of(all, all.substring(1)) : List.of(all);
    }

    /** The index of the last digit when {@code typed} is written from {@code i} with only number punctuation between; else -1. */
    private static int digitsFrom(String s, int i, String typed) {
        if (!isDigit(s.charAt(i))) {
            return -1;
        }
        int matched = 0;
        int k = i;
        int last = -1;
        while (k < s.length() && matched < typed.length()) {
            char c = s.charAt(k);
            if (isDigit(c)) {
                if (c != typed.charAt(matched)) {
                    return -1;
                }
                matched++;
                last = k;
            } else if (NUMBER_PUNCTUATION.indexOf(c) < 0) {
                return -1;
            }
            k++;
        }
        return matched == typed.length() ? last : -1;
    }

    /** Where a {@code +}, {@code 011} or {@code 00} in front of {@code at} starts, through any run of {@code through}; else -1. */
    private static int prefixBefore(String s, int at, String through) {
        int p = at - 1;
        while (p >= 0 && through.indexOf(s.charAt(p)) >= 0) {
            p--;
        }
        if (p < 0) {
            return -1;
        }
        if (s.charAt(p) == '+') {
            return p;
        }
        int q = p;
        while (q >= 0 && isDigit(s.charAt(q))) {
            q--;
        }
        String run = s.substring(q + 1, p + 1);
        return run.equals("011") || run.equals("00") ? q + 1 : -1;
    }

    private static boolean aloneBefore(String s, int from) {
        if (prefixBefore(s, from, JOINING + OPENERS) >= 0) {
            return false;                                  // a second prefix, or one in front of the prefix
        }
        int p = from - 1;
        while (p >= 0 && JOINING.indexOf(s.charAt(p)) >= 0) {
            p--;                                           // a run of joining characters joins as one does
        }
        return p < 0 || !joinsLikeADigit(s, p);
    }

    /** Whether a group in brackets that holds a digit or a {@code +} follows {@code at}, directly or after joining characters. */
    private static boolean bracketedDigitsAfter(String s, int at) {
        int q = at;
        while (q < s.length() && JOINING.indexOf(s.charAt(q)) >= 0) {
            q++;
        }
        if (q >= s.length() || OPENERS.indexOf(s.charAt(q)) < 0) {
            return false;
        }
        int depth = 0;
        for (int k = q; k < s.length(); k++) {
            char c = s.charAt(k);
            if (OPENERS.indexOf(c) >= 0) {
                depth++;
            } else if (CLOSERS.indexOf(c) >= 0 && --depth == 0) {
                return false;
            } else if (isDigit(c) || c == '+') {
                return true;
            }
        }
        return false;
    }

    /** A digit, a {@code +}, or the closing bracket of a group that holds a digit or a {@code +}. */
    private static boolean joinsLikeADigit(String s, int p) {
        char c = s.charAt(p);
        if (isDigit(c) || c == '+') {
            return true;
        }
        if (CLOSERS.indexOf(c) < 0) {
            return false;
        }
        int depth = 0;
        int k = p;
        for (; k >= 0; k--) {
            char b = s.charAt(k);
            if (CLOSERS.indexOf(b) >= 0) {
                depth++;
            } else if (OPENERS.indexOf(b) >= 0 && --depth == 0) {
                break;
            }
        }
        for (int j = Math.max(k, 0); j < p; j++) {
            if (isDigit(s.charAt(j)) || s.charAt(j) == '+') {
                return true;
            }
        }
        return false;
    }

    /** One past the number's own text (its extension and its own closing bracket included) when it stands on its own after; else -1. */
    private static int endAfter(String s, int last, String extension) {
        int end = last;
        if (extension != null) {
            int q = last + 1;
            while (q < s.length() && !isDigit(s.charAt(q))) {
                if (LABEL.indexOf(s.charAt(q)) < 0 && SEPARATORS.indexOf(s.charAt(q)) < 0) {
                    return -1;
                }
                q++;
            }
            int runEnd = q;
            while (runEnd < s.length() && isDigit(s.charAt(runEnd))) {
                runEnd++;
            }
            if (q >= s.length() || !s.substring(q, runEnd).equals(extension)) {
                return -1;
            }
            end = runEnd - 1;
        }
        int n = end + 1;
        if (n < s.length() && CLOSERS.indexOf(s.charAt(n)) >= 0) {
            n++;                                           // a bracket beside the number is the number's
        }
        int q = n;
        while (q < s.length() && JOINING.indexOf(s.charAt(q)) >= 0) {
            q++;                                           // a run of joining characters joins as one does
        }
        return q < s.length() && isDigit(s.charAt(q)) ? -1 : n;
    }

    // ---- what moved and what was kept account for every character typed

    /**
     * Every character typed that is not a separator is in the moved text or in the kept number's own
     * text (its digits, its {@code +}, {@code 011} or {@code 00}, its extension and label, a dropped
     * leftover label); the only other thing kept is the preference mark. A {@code +} or label letter
     * outside the number's own text must have moved.
     */
    private static boolean accountedFor(Sample sample) {
        PhoneReading r = sample.reading();
        String s = PhoneNumberParser.fold(sample.input());
        if (r.movedText() == null && r.outcome() == PhoneReading.Outcome.EMPTY) {
            return PhoneNumberParser.read(sample.input(), sample.context()).outcome() == PhoneReading.Outcome.EMPTY;
        }
        if (r.markedPreferred()) {
            s = s.startsWith("*") ? s.substring(1).strip() : s.substring(0, s.length() - 1).strip();
        }
        Map<Character, Integer> moved = r.movedText() == null ? Map.of() : count(PhoneNumberParser.fold(r.movedText()));
        if (r.outcome() == PhoneReading.Outcome.EMPTY) {
            return count(s).equals(moved);
        }
        for (Span span : standingSpans(s, r)) {
            String inside = s.substring(span.from(), span.to());
            boolean ownText = true;
            for (int i = 0; i < inside.length(); i++) {
                char c = inside.charAt(i);
                if (!isDigit(c) && c != '+' && LABEL.indexOf(c) < 0 && SEPARATORS.indexOf(c) < 0
                        && OPENERS.indexOf(c) < 0 && CLOSERS.indexOf(c) < 0 && JOINING.indexOf(c) < 0) {
                    ownText = false;
                }
            }
            Map<Character, Integer> outside = count(s.substring(0, span.from()) + s.substring(span.to()));
            if (ownText && outside.equals(moved)) {
                return true;
            }
        }
        return false;
    }

    private static Map<Character, Integer> count(String text) {
        Map<Character, Integer> counts = new HashMap<>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (SEPARATORS.indexOf(c) < 0) {
                counts.merge(c, 1, Integer::sum);
            }
        }
        return counts;
    }

    // ---- helpers

    private static Map<String, PhoneRefusal> messageTable() {
        Map<String, PhoneRefusal> table = new LinkedHashMap<>();
        table.put("555-1234", PhoneRefusal.AREA_CODE_NEEDED);
        for (String value : List.of("604", "604-555-123", "6040-555-1234", "9-604-555-1234", "250-778-716-8990",
                "905-416-555-1234")) {
            table.put(value, PhoneRefusal.DIGIT_COUNT);
        }
        for (String value : List.of("604-555-1234 (mom)", "604-555-1234 (22)", "604-555 CELL")) {
            table.put(value, PhoneRefusal.NOTE_BESIDE_NUMBER);
        }
        for (String value : List.of("604-555-1234 or 778-555-0000", "604-555-1234 7785550000")) {
            table.put(value, PhoneRefusal.MORE_THAN_ONE_NUMBER);
        }
        return table;
    }

    private static String describe(Sample sample) {
        PhoneReadContext c = sample.context();
        return "[" + sample.input() + "] " + c.kind() + " " + c.route() + " " + c.localAreaCode() + " -> "
                + sample.reading().outcome() + " " + sample.reading().number().stored();
    }

    private static String suffix(PhoneRefusal refusal) {
        return refusal.messageKey().substring("phone.error.".length());
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
