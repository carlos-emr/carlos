/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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
    private static final String SEPARATORS = " ,;:/-.()";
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
            if (!standsOnItsOwn(PhoneNumberParser.fold(sample.input()), r)) {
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
            List<Sample> out = new ArrayList<>(COUNT);
            for (int i = 0; i < COUNT; i++) {
                String input = generate(random);
                PhoneReadContext context = new PhoneReadContext(kinds[random.nextInt(kinds.length)],
                        routes[random.nextInt(routes.length)], null, null, random.nextBoolean() ? "604" : null);
                out.add(new Sample(input, context, PhoneNumberParser.takeOut(input, context)));
            }
            samples = out;
        }
        return samples;
    }

    private static final String[] AREAS = {"604", "250", "778", "416"};
    private static final String[] NANP_FORMATS = {"%s-555-%s", "(%s) 555-%s", "%s.555.%s", "%s 555 %s",
        "1-%s-555-%s", "+1 %s 555 %s", "%s555%s", "1 (%s) 555-%s"};
    private static final String[] SEVEN_FORMATS = {"555-%s", "555 %s", "555%s", "555.%s"};
    private static final String[] EXTENSIONS = {" x22", " ext. 123", " #4", " x 7785550000", " ext", " loc", ";ext=9"};
    private static final String[] WORDS = {"mom", "Dr Smith", "cell", "or", "after 5pm", "T:", "Fax:", "ext", "loc",
        "unlisted", "x1", "CELL", "home", "n/a", "*"};
    private static final String[] MISC = {"+", "011", "00", "(", ")", "1"};
    private static final String[] SEPARATORS_BETWEEN = {"", " ", "-", ".", "=", "_", "`", ", ", " / ", ": ", "; ", "  ",
        " - ", " "};

    private static String generate(Random random) {
        int tokens = 1 + random.nextInt(4);
        StringBuilder out = new StringBuilder();
        for (int t = 0; t < tokens; t++) {
            if (t > 0) {
                out.append(SEPARATORS_BETWEEN[random.nextInt(SEPARATORS_BETWEEN.length)]);
            }
            String token = token(random);
            out.append(random.nextInt(10) == 0 ? "(" + token + ")" : token);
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
     * Whether the number's digits, as they could have been typed, appear in the value with nothing that
     * joins them to more digits: no digit, and no digit after one joining character, directly before;
     * the same after (after its extension, when it has one). A {@code +} in front belongs to the number,
     * and so does a bracket directly before or after it.
     */
    private static boolean standsOnItsOwn(String s, PhoneReading r) {
        String stored = r.number().stored();
        int ext = stored.indexOf(";ext=");
        String all = (ext < 0 ? stored : stored.substring(0, ext)).substring(1);
        String extension = ext < 0 ? null : stored.substring(ext + ";ext=".length());
        for (String typed : typedForms(all, r.areaCodeAdded())) {
            for (int i = 0; i < s.length(); i++) {
                int last = digitsFrom(s, i, typed);
                if (last >= 0 && aloneBefore(s, i) && aloneAfter(s, last, extension)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<String> typedForms(String all, boolean areaCodeAdded) {
        List<String> forms = new ArrayList<>();
        if (areaCodeAdded) {
            forms.add(all.substring(4));                  // the seven digits typed; 1 and the area code were added
            return forms;
        }
        forms.add(all);
        if (all.startsWith("1")) {
            forms.add(all.substring(1));
        } else {
            forms.add("011" + all);
        }
        return forms;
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

    private static boolean aloneBefore(String s, int i) {
        int b = i;
        if (b > 0 && s.charAt(b - 1) == '(') {
            b--;
        }
        if (b > 0 && s.charAt(b - 1) == '+') {
            b--;                                           // the + is the number's own
        } else if (b > 1 && " -.".indexOf(s.charAt(b - 1)) >= 0 && s.charAt(b - 2) == '+') {
            b -= 2;                                        // "+ 1 604 ..." and "+-1 604 ...", which the rules read
        }
        int p = b - 1;
        if (p < 0) {
            return true;
        }
        char c = s.charAt(p);
        if (isDigit(c) || c == '+') {
            return false;
        }
        return !(JOINING.indexOf(c) >= 0 && p > 0 && (isDigit(s.charAt(p - 1)) || s.charAt(p - 1) == '+'));
    }

    private static boolean aloneAfter(String s, int last, String extension) {
        int end = last;
        if (extension != null) {
            int q = last + 1;
            while (q < s.length() && !isDigit(s.charAt(q))) {
                q++;
            }
            int runEnd = q;
            while (runEnd < s.length() && isDigit(s.charAt(runEnd))) {
                runEnd++;
            }
            if (q >= s.length() || !s.substring(q, runEnd).equals(extension)) {
                return false;
            }
            end = runEnd - 1;
        }
        int n = end + 1;
        if (n < s.length() && s.charAt(n) == ')') {
            n++;                                           // a bracket beside the number is the number's
        }
        if (n >= s.length()) {
            return true;
        }
        char c = s.charAt(n);
        return !isDigit(c) && !(JOINING.indexOf(c) >= 0 && n + 1 < s.length() && isDigit(s.charAt(n + 1)));
    }

    // ---- what moved and what was kept account for every character typed

    /**
     * Every character typed that is not a separator is in the moved text or in the number: the kept
     * characters are exactly the number's digits as typed, plus its {@code +}, its extension label, a
     * dropped leftover label and the preference mark.
     */
    private static boolean accountedFor(Sample sample) {
        PhoneReading r = sample.reading();
        String s = PhoneNumberParser.fold(sample.input());
        if (r.movedText() == null && r.outcome() == PhoneReading.Outcome.EMPTY) {
            return PhoneNumberParser.read(sample.input(), sample.context()).outcome() == PhoneReading.Outcome.EMPTY;
        }
        Map<Character, Integer> left = count(s);
        if (r.movedText() != null) {
            for (Map.Entry<Character, Integer> e : count(PhoneNumberParser.fold(r.movedText())).entrySet()) {
                int remaining = left.getOrDefault(e.getKey(), 0) - e.getValue();
                if (remaining < 0) {
                    return false;                          // moved something that was not typed
                }
                left.put(e.getKey(), remaining);
            }
        }
        left.values().removeIf(v -> v == 0);
        if (r.outcome() == PhoneReading.Outcome.EMPTY) {
            return left.isEmpty();
        }
        String stored = r.number().stored();
        int ext = stored.indexOf(";ext=");
        String all = (ext < 0 ? stored : stored.substring(0, ext)).substring(1);
        String extension = ext < 0 ? "" : stored.substring(ext + ";ext=".length());
        Map<Character, Integer> digitsLeft = new HashMap<>();
        StringBuilder others = new StringBuilder();
        left.forEach((c, n) -> {
            if (isDigit(c)) {
                digitsLeft.put(c, n);
            } else {
                others.append(String.valueOf(c).repeat(n));
            }
        });
        boolean digitsMatch = false;
        for (String typed : typedForms(all, r.areaCodeAdded())) {
            Map<Character, Integer> expected = count(typed + extension);
            if (expected.equals(digitsLeft)) {
                digitsMatch = true;
            }
        }
        if (!digitsMatch) {
            return false;
        }
        boolean label = ext >= 0 || r.leftoverDropped();
        int stars = 0;
        for (int i = 0; i < others.length(); i++) {
            char c = others.charAt(i);
            if (c == '*') {
                stars++;
            } else if (c != '+' && !(label && "extnsiopclaEXTNSIOPCLA#=".indexOf(c) >= 0)) {
                return false;
            }
        }
        return stars == (r.markedPreferred() ? 1 : 0);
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
        for (String value : List.of("604", "604-555-123", "6040-555-1234", "9-604-555-1234")) {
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
