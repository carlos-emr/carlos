/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberFormat;
import com.google.i18n.phonenumbers.PhoneNumberUtil.PhoneNumberType;
import com.google.i18n.phonenumbers.Phonenumber;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Properties of the reader that a list of cases cannot hold. The cases themselves are in
 * {@code scripts/fixtures/phone/phone-number-cases.json} ({@link PhoneNumberCasesUnitTest}).
 */
@Tag("unit")
@DisplayName("PhoneNumberParser")
class PhoneNumberParserUnitTest {

    private static final PhoneReadContext FORM_PHONE = PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.FORM);
    private static final PhoneReadContext SETTER = PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.SETTER);
    private static final String[] EXTENSION_SUFFIXES = {"", ";ext=1", ";ext=12345", ";ext=1234567890"};

    @Test
    void shouldNotExtractDigitsAcrossPaddedBracketsOrSubstituteTheOperatorAreaCode() {
        var context = new PhoneReadContext(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION, null, "604");
        for (String value : List.of("905 ( 604-555-0123 )", "(905) [ 555-0123 ]", "(905) [ ( 555-0123 ) ]",
                "( 604-555-0123 )-4", "[ 555-0123 ] (905)", "011 ( 604-555-0123 )")) {
            var reading = PhoneNumberParser.takeOut(value, context);
            assertThat(reading.outcome()).as(value).isEqualTo(PhoneReading.Outcome.EMPTY);
            assertThat(reading.movedText()).as(value).isEqualTo(value);
        }
    }

    @Test
    void shouldNotApplyFixK_whenAnAreaCodePrecedesAWholeNumber() {
        for (PhoneRoute route : List.of(PhoneRoute.MACHINE, PhoneRoute.CDS_IMPORT, PhoneRoute.CONVERSION)) {
            var context = new PhoneReadContext(PhoneFieldKind.FAX, route, "DE", null);
            for (String value : List.of("(250) 604-555-0123", "250-604-555-0123", "250604-555-0123",
                    "( 250 ) ( 604-555-0123 )", "250-604-555-0123 ext. 22")) {
                assertThat(PhoneNumberParser.fixReadings(value, context)).as(value).doesNotContainKey(PhoneFix.K);
                var reading = PhoneNumberParser.takeOut(value, context);
                assertThat(reading.outcome()).as(value).isEqualTo(PhoneReading.Outcome.EMPTY);
                assertThat(reading.movedText()).as(value).isEqualTo(value);
            }
        }
    }

    @Test
    void shouldRetainLongExtensions_whenTakingANumberFromANote() {
        var context = PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION);
        for (String ext : List.of("12345678", "123456789", "1234567890")) {
            var reading = PhoneNumberParser.takeOut("Office +1 604-555-0123 x" + ext + " (Mom)", context);
            assertThat(reading.number().stored()).isEqualTo("+16045550123;ext=" + ext);
            assertThat(reading.movedText()).isEqualTo("Office Mom");
        }
        var international = PhoneNumberParser.takeOut("011 44 20 7946 0100 ext. 1234567890 (office)", context);
        assertThat(international.number().stored()).isEqualTo("+442079460100;ext=1234567890");
        assertThat(international.movedText()).isEqualTo("office");
    }

    @Test
    void shouldNotRemoveControlCharactersAroundALabelOrPreferenceMark() {
        var context = PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.FORM);
        for (String value : List.of("\t6045550123-22", "*\t6045550123", "6045550123\tx22", "6045550123 x22\n",
                "6045550123\t ex22", "1-800-555-01BC\u001C x12", "6045550123\t ext.")) {
            assertThat(PhoneNumberParser.read(value, context).outcome()).as(value).isEqualTo(PhoneReading.Outcome.REFUSED);
        }
    }

    @Test
    void shouldRefuseNonAsciiDigits_forArabicIndicAndOtherScripts() {
        for (String value : new String[] {"٦٠٤-٥٥٥-١٢٣٤", "६०४-५५५-१२३४"}) {
            PhoneReading r = PhoneNumberParser.read(value, FORM_PHONE);
            assertThat(r.outcome()).as(value).isEqualTo(PhoneReading.Outcome.REFUSED);
            assertThat(r.refusal()).as(value).isEqualTo(PhoneRefusal.NOT_A_NUMBER);
        }
        PhoneReading fullWidth = PhoneNumberParser.read("６０４－５５５－１２３４", FORM_PHONE);
        assertThat(fullWidth.outcome()).isEqualTo(PhoneReading.Outcome.NUMBER);
        assertThat(fullWidth.number().stored()).isEqualTo("+16045551234");
    }

    @Test
    void shouldRefuseOverlongInput_beforeAnyPatternRuns() {
        PhoneNumberParser.read("604-555-1234", FORM_PHONE); // load the classes and the library first
        StringBuilder built = new StringBuilder();
        while (built.length() < 10_000) {
            built.append("((604)) 555((").append(built.length() % 10).append(")))");
        }
        String value = built.substring(0, 10_000);
        long start = System.nanoTime();
        PhoneReading r = PhoneNumberParser.read(value, PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.MACHINE));
        long millis = (System.nanoTime() - start) / 1_000_000;
        assertThat(r.outcome()).isEqualTo(PhoneReading.Outcome.REFUSED);
        assertThat(r.refusal()).isEqualTo(PhoneRefusal.NOT_A_NUMBER);
        assertThat(millis).as("milliseconds to refuse 10,000 characters").isLessThan(50);

        PhoneReading out = PhoneNumberParser.takeOut(value, PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.MACHINE));
        assertThat(out.outcome()).isEqualTo(PhoneReading.Outcome.EMPTY);
        assertThat(out.movedText()).isEqualTo(PhoneNumberParser.fold(value));
        assertThat(out.number().isEmpty()).isTrue();
    }

    @Test
    void shouldApplyLengthLimitAfterFoldingAndKeepAsSentNoteBoundaries() {
        PhoneReadContext machine = PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.MACHINE);
        String outer = "\u202E\u00A0 ";
        String gap = "\u200E\u00A0 ".repeat(90);
        String scheme = "Ｔｅ\u200EＬ：";
        String number = "+16045550123";
        // Two collapsed gaps and the separator count. The scheme and its direction mark do not.
        int letters = PhoneNumberParser.MAX_INPUT_LENGTH - number.length() - 3;
        String note = "Ｎ\u200E" + "ｎ".repeat(letters - 1);
        String sent = scheme + number + gap + "/" + gap + note;
        String folded = PhoneNumberParser.fold(outer + sent + outer);
        assertThat(folded).isEqualTo(number + " / N" + "n".repeat(letters - 1));
        assertThat(folded).hasSize(PhoneNumberParser.MAX_INPUT_LENGTH);

        PhoneReading atLimit = PhoneNumberParser.read(outer + sent + outer, machine);
        assertThat(atLimit.refusal()).isEqualTo(PhoneRefusal.NOTE_BESIDE_NUMBER);
        assertThat(atLimit.digitCount()).isEqualTo(10);
        PhoneReading kept = PhoneNumberParser.takeOut(outer + sent + outer, machine);
        assertThat(kept.number().stored()).isEqualTo(number);
        assertThat(kept.movedText()).isEqualTo(note);

        String over = sent + "Ｘ";
        assertThat(PhoneNumberParser.fold(outer + over + outer)).isEqualTo(folded + "X");
        PhoneReading refused = PhoneNumberParser.read(outer + over + outer, machine);
        assertThat(refused.refusal()).isEqualTo(PhoneRefusal.NOT_A_NUMBER);
        assertThat(refused.digitCount()).isZero();
        PhoneReading moved = PhoneNumberParser.takeOut(outer + over + outer, machine);
        assertThat(moved.outcome()).isEqualTo(PhoneReading.Outcome.EMPTY);
        assertThat(moved.movedText()).isEqualTo(over);
        assertThat(moved.digitCount()).isZero();

        String tail = over + gap + "Ｆｉｎ";
        assertThat(PhoneNumberParser.fold(outer + tail + outer)).isEqualTo(folded + "X Fin");
        assertThat(PhoneNumberParser.takeOut(outer + tail + outer, machine).movedText()).isEqualTo(tail);
    }

    @Test
    void shouldReadPreferenceAndSeparateExtensionAcrossCollapsedInput() {
        PhoneReadContext patient = PhoneReadContext.of(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.MACHINE);
        String gap = "\u00A0\u200E".repeat(150);
        PhoneReading number = PhoneNumberParser.takeOut("＊" + gap + "604-555-0123", patient);
        assertThat(number.markedPreferred()).isTrue();
        assertThat(number.number().stored()).isEqualTo("+16045550123");
        assertThat(number.movedText()).isNull();
        ExtensionReading extension = PhoneNumberParser.readExtension("ｅｘｔ" + gap + "０２", PhoneRoute.MACHINE);
        assertThat(extension.digits()).isEqualTo("02");
        assertThat(PhoneNumberParser.readExtension("２".repeat(PhoneNumberParser.MAX_INPUT_LENGTH + 1),
                PhoneRoute.MACHINE).outcome()).isEqualTo(PhoneReading.Outcome.REFUSED);
    }

    @Test
    void shouldNeverChangeDigits_forGeneratedAcceptedInput() {
        Random random = new Random(20261210L);
        int accepted = 0;
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < 200_000; i++) {
            String value = i % 2 == 0 ? structured(random) : soup(random);
            PhoneReading r = PhoneNumberParser.read(value, FORM_PHONE);
            if (r.outcome() != PhoneReading.Outcome.NUMBER || r.fix() != null) {
                continue;
            }
            accepted++;
            String folded = PhoneNumberParser.fold(value);
            String extension = r.number().extension();
            String result = r.number().e164().substring(1);
            boolean ok = digitsAllowed(asciiDigits(folded), extension, result)
                    || (folded.contains("(0)")
                        && digitsAllowed(asciiDigits(folded.replaceFirst("\\(0\\)", "")), extension, result));
            if (!ok) {
                failures.add(value + " -> " + r.number().stored());
            }
        }
        assertThat(failures).isEmpty();
        assertThat(accepted).as("generated values read as a number").isGreaterThan(20_000);
    }

    @Test
    void shouldReadBack_forEveryLibraryExampleNumber() {
        Set<String> examples = libraryExamples();
        int tested = 0;
        for (String e164 : examples) {
            if (!PhoneNumber.isStoredShape(e164)) {
                continue;
            }
            for (String suffix : EXTENSION_SUFFIXES) {
                String stored = e164 + suffix;
                String shown = PhoneNumber.fromStored(stored).toString();
                PhoneReading r = PhoneNumberParser.read(shown, SETTER);
                assertThat(r.number().stored()).as(stored + " shown as " + shown).isEqualTo(stored);
                tested++;
            }
        }
        assertThat(tested).isGreaterThan(1_000);
        assertThat(examples).contains("+989601");
        assertThat(PhoneNumber.isStoredShape("+989601")).isFalse();
        assertThat(PhoneNumberParser.read("+989601", SETTER).outcome()).isEqualTo(PhoneReading.Outcome.REFUSED);
    }

    @Test
    void shouldBeStable_forStoredValues() {
        List<String> stored = new ArrayList<>(List.of("+16045551234", "+16045551234;ext=22", "+13101234",
                "+13101234;ext=007", "+442079460958;ext=22", "+6045551234", "+12575551234"));
        for (String e164 : libraryExamples()) {
            if (PhoneNumber.isStoredShape(e164)) {
                stored.add(e164);
                stored.add(e164 + ";ext=0042");
            }
        }
        for (String value : stored) {
            for (PhoneRoute route : PhoneRoute.values()) {
                PhoneReading r = PhoneNumberParser.read(value, PhoneReadContext.of(PhoneFieldKind.PHONE, route));
                assertThat(r.number().stored()).as(value + " on " + route).isEqualTo(value);
            }
        }
    }

    @Test
    void shouldNotFail_forRandomStoredShapes() {
        Random random = new Random(7148L);
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < 300_000; i++) {
            String value = randomStoredShape(random);
            if (!PhoneNumber.isStoredShape(value)) {
                failures.add("not the stored shape: " + value);
                continue;
            }
            PhoneNumber n = PhoneNumber.fromStored(value);
            String shown = n.toString();
            boolean ok = n.isShownAsStored()
                    ? shown.equals(value)
                    : value.equals(PhoneNumberParser.read(shown, SETTER).number().stored());
            if (!ok) {
                failures.add(value + " shown as " + shown);
            }
        }
        assertThat(failures).isEmpty();
    }

    @Test
    void shouldReportRange_withoutRefusing() {
        PhoneReading unknown = PhoneNumberParser.read("699-555-0123", FORM_PHONE);
        assertThat(unknown.outcome()).isEqualTo(PhoneReading.Outcome.NUMBER);
        assertThat(unknown.number().stored()).isEqualTo("+16995550123");
        assertThat(unknown.rangeRecognised()).isFalse();
        assertThat(PhoneNumberParser.read("604-555-1234", FORM_PHONE).rangeRecognised()).isTrue();
    }

    @Test
    void shouldDropLeftover_onEveryRoute() {
        String[] values = {"604-555-1234 ext", "604-877-6000, ex", "604 325-4116 loc", "604-555-1234 (ex",
            "604-770-2208 ,"};
        PhoneRoute[] routes = {PhoneRoute.FORM, PhoneRoute.MACHINE, PhoneRoute.CDS_IMPORT, PhoneRoute.CONVERSION,
            PhoneRoute.SETTER};
        for (String value : values) {
            for (PhoneRoute route : routes) {
                PhoneReading r = PhoneNumberParser.read(value, PhoneReadContext.of(PhoneFieldKind.PHONE, route));
                assertThat(r.outcome()).as(value + " on " + route).isEqualTo(PhoneReading.Outcome.NUMBER);
                assertThat(r.number().stored()).as(value + " on " + route).matches("\\+1[2-9][0-9]{2}[2-9][0-9]{6}");
                assertThat(r.leftoverDropped()).as(value + " on " + route).isTrue();
            }
        }
    }

    @Test
    void shouldReadExtensionField_forDigitsAndLabels() {
        for (String value : new String[] {"22", "x22", "ext. 22"}) {
            ExtensionReading r = PhoneNumberParser.readExtension(value, PhoneRoute.FORM);
            assertThat(r.outcome()).as(value).isEqualTo(PhoneReading.Outcome.NUMBER);
            assertThat(r.digits()).as(value).isEqualTo("22");
        }
        for (String value : new String[] {"n/a", ""}) {
            assertThat(PhoneNumberParser.readExtension(value, PhoneRoute.FORM).outcome()).as(value)
                    .isEqualTo(PhoneReading.Outcome.EMPTY);
        }
        assertThat(PhoneNumberParser.readExtension(null, PhoneRoute.FORM).outcome())
                .isEqualTo(PhoneReading.Outcome.EMPTY);
        for (String value : new String[] {"after 5pm", "5551234", "6045551234"}) {
            assertThat(PhoneNumberParser.readExtension(value, PhoneRoute.FORM).outcome()).as(value)
                    .isEqualTo(PhoneReading.Outcome.REFUSED);
        }
        assertThat(PhoneRefusal.EXTENSION_NOT_DIGITS.messageKey()).isEqualTo("phone.error.extensionNotDigits");
    }

    @Test
    void shouldReportZerosOrX_forThatPlaceholderOnly() {
        assertThat(PhoneNumberParser.read("000-000-0000", FORM_PHONE).zerosOrX()).isTrue();
        assertThat(PhoneNumberParser.read("xxx-xxx-xxxx", FORM_PHONE).zerosOrX()).isTrue();
        PhoneReading word = PhoneNumberParser.read("n/a", FORM_PHONE);
        assertThat(word.outcome()).isEqualTo(PhoneReading.Outcome.EMPTY);
        assertThat(word.zerosOrX()).isFalse();
    }

    @Test
    void shouldReportPlainAmbiguous_forPlainE164Only() {
        assertThat(PhoneNumberParser.read("+6045551234", FORM_PHONE).plainAmbiguous()).isTrue();
        assertThat(PhoneNumberParser.read("+60 4-555 1234", FORM_PHONE).plainAmbiguous()).isFalse();
    }

    @Test
    void shouldCountDigits_forDigitCountRefusal() {
        PhoneReading r = PhoneNumberParser.read("604-555-123", FORM_PHONE);
        assertThat(r.refusal()).isEqualTo(PhoneRefusal.DIGIT_COUNT);
        assertThat(r.digitCount()).isEqualTo(9);
        assertThat(PhoneNumberParser.read("9-604-555-1234", FORM_PHONE).digitCount()).isEqualTo(11);
        assertThat(PhoneNumberParser.read("1-604-555-123", FORM_PHONE).digitCount()).isEqualTo(9);
    }

    @Test
    void shouldNameEveryMessageKey_inCamelCase() {
        assertThat(PhoneRefusal.AREA_CODE_NEEDED.messageKey()).isEqualTo("phone.error.areaCodeNeeded");
        assertThat(PhoneRefusal.NOTE_BESIDE_NUMBER.messageKey()).isEqualTo("phone.error.noteBesideNumber");
        assertThat(PhoneRefusal.TWO_PREFERRED.messageKey()).isEqualTo("phone.error.twoPreferred");
    }

    /**
     * Rule 8's allowances: a leading 1 for North America; 011 before another country. The third,
     * a {@code (0)} after the country code, is tried by the caller only where {@code (0)} is typed,
     * so a bare trunk 0 (fix E) dropped without a fix would fail here.
     */
    private static boolean digitsAllowed(String typed, String extension, String result) {
        if (!typed.endsWith(extension)) {
            return false;
        }
        String number = typed.substring(0, typed.length() - extension.length());
        if (result.startsWith("1")) {
            return number.equals(result) || number.equals(result.substring(1));
        }
        return number.equals(result) || number.equals("011" + result);
    }

    private static String structured(Random random) {
        String number = random.nextInt(4) == 0 ? international(random) : northAmerican(random);
        StringBuilder out = new StringBuilder();
        if (random.nextInt(8) == 0) {
            out.append(pick(random, "Dr ", "T: ", "* ", "a", "1 ", "+"));
        }
        out.append(number);
        switch (random.nextInt(6)) {
            case 0 -> out.append(pick(random, " x", " ext. ", "#", ";ext=", ", ext ", " poste ", " loc ", "x"))
                    .append(random.nextInt(100_000));
            case 1 -> out.append(pick(random, " ext", ", ex", " loc", " (ex", " ,", " (mom)", " CELL", " 5", " *"));
            case 2 -> out.append(pick(random, " ", "-", "/", " or ")).append(northAmerican(random));
            default -> { }
        }
        return out.toString();
    }

    private static String northAmerican(Random random) {
        String area = (2 + random.nextInt(8)) + String.format("%02d", random.nextInt(100));
        String exchange = (random.nextInt(10)) + String.format("%02d", random.nextInt(100));
        String line = String.format("%04d", random.nextInt(10_000));
        String lead = pick(random, "", "", "", "1-", "+1 ", "1 ", "+1", "011 1 ");
        return switch (random.nextInt(7)) {
            case 0 -> lead + area + exchange + line;
            case 1 -> lead + "(" + area + ") " + exchange + "-" + line;
            case 2 -> lead + area + "." + exchange + "." + line;
            case 3 -> lead + area + " " + exchange + line;
            case 4 -> lead + area.substring(0, 2) + "-" + area.substring(2) + exchange + "-" + line;
            case 5 -> exchange + "-" + line;
            default -> lead + area + "-" + exchange + "-" + line;
        };
    }

    private static String international(Random random) {
        String cc = pick(random, "44", "33", "49", "61", "27", "60", "39", "852", "972", "41");
        StringBuilder national = new StringBuilder();
        int length = 7 + random.nextInt(5);
        for (int i = 0; i < length; i++) {
            national.append(i == 0 ? 1 + random.nextInt(9) : random.nextInt(10));
        }
        String prefix = pick(random, "+", "+", "011 ", "+ ", "", "00");
        String trunk = pick(random, "", "", "(0)", "0");
        String sep = pick(random, "", " ", "-");
        return prefix + cc + sep + trunk + national.substring(0, 2) + sep + national.substring(2);
    }

    private static String soup(Random random) {
        String[] tokens = {"0", "1", "2", "3", "4", "5", "6", "7", "8", "9", "604", "555", "1234", "310", " ", "-",
            ".", "(", ")", "/", "+", ",", ";", ":", "*", "x", "ext", "ext.", "#", "poste", "loc", "a", "CELL", "mom",
            "O", "l", "011", "+1", "٥", "６"};
        StringBuilder out = new StringBuilder();
        int length = 1 + random.nextInt(14);
        for (int i = 0; i < length; i++) {
            out.append(tokens[random.nextInt(tokens.length)]);
        }
        return out.toString();
    }

    private static String randomStoredShape(Random random) {
        StringBuilder out = new StringBuilder("+");
        switch (random.nextInt(3)) {
            case 0 -> out.append('1').append(2 + random.nextInt(8)).append(digits(random, 2))
                    .append(2 + random.nextInt(8)).append(digits(random, 6));
            case 1 -> out.append("1310").append(digits(random, 4));
            default -> out.append(2 + random.nextInt(8)).append(digits(random, 6 + random.nextInt(9)));
        }
        if (random.nextBoolean()) {
            out.append(";ext=").append(digits(random, 1 + random.nextInt(10)));
        }
        return out.toString();
    }

    private static String digits(Random random, int count) {
        StringBuilder out = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            out.append((char) ('0' + random.nextInt(10)));
        }
        return out.toString();
    }

    private static String pick(Random random, String... choices) {
        return choices[random.nextInt(choices.length)];
    }

    private static String asciiDigits(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** Every example number the library gives, for every region, type and non-geographic code, as E.164. */
    private static Set<String> libraryExamples() {
        PhoneNumberUtil util = PhoneNumberUtil.getInstance();
        Set<String> out = new LinkedHashSet<>();
        for (String region : util.getSupportedRegions()) {
            for (PhoneNumberType type : PhoneNumberType.values()) {
                Phonenumber.PhoneNumber example = util.getExampleNumberForType(region, type);
                if (example != null) {
                    out.add(util.format(example, PhoneNumberFormat.E164));
                }
            }
        }
        for (int code : util.getSupportedGlobalNetworkCallingCodes()) {
            Phonenumber.PhoneNumber example = util.getExampleNumberForNonGeoEntity(code);
            if (example != null) {
                out.add(util.format(example, PhoneNumberFormat.E164));
            }
        }
        return out;
    }
}
