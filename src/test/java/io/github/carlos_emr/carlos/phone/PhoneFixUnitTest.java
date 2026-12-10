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
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The typo fixes (spec "Fixing clear typos"): where each may be used, that they are used one at a
 * time, and that each changes only what its row of the second table allows. The examples
 * themselves are cases in {@code scripts/fixtures/phone/phone-number-cases.json}.
 */
@Tag("unit")
@DisplayName("PhoneFix")
class PhoneFixUnitTest {

    private static final PhoneRoute[] ROUTES = {PhoneRoute.FORM, PhoneRoute.ADD_PATIENT_FORM, PhoneRoute.MACHINE,
        PhoneRoute.CDS_IMPORT, PhoneRoute.CONVERSION, PhoneRoute.SETTER};
    private static final PhoneFieldKind[] KINDS = {PhoneFieldKind.PHONE, PhoneFieldKind.FAX,
        PhoneFieldKind.PATIENT_PHONE, PhoneFieldKind.EXTENSION};

    /** The clinic prefix OSCAR 19 ships, used wherever a test needs one. */
    private static final String PREFIX = "905-";

    @Test
    void shouldAllowEachFix_onlyWhereItsRowSays() {
        // One group per route, in the order of ROUTES: FORM, ADD_PATIENT_FORM, MACHINE, CDS_IMPORT,
        // CONVERSION, SETTER. In each group one mark per kind, in the order of KINDS: PHONE, FAX,
        // PATIENT_PHONE, EXTENSION. "1" allowed, "0" not.
        Map<PhoneFix, String> table = new EnumMap<>(PhoneFix.class);
        table.put(PhoneFix.A, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.B, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.C, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.D, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.E, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.G, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.H, "0000 0010 0000 0000 0010 0000");
        table.put(PhoneFix.I, "1011 1011 1011 1011 1011 0000");
        table.put(PhoneFix.J, "1111 1111 1111 1111 1111 0000");
        table.put(PhoneFix.K, "0000 0000 1111 1111 1111 0000");
        table.put(PhoneFix.L, "0000 0000 1111 1111 1111 0000");
        assertThat(table).hasSize(PhoneFix.values().length);
        for (PhoneFix fix : PhoneFix.values()) {
            String[] groups = table.get(fix).split(" ");
            for (int r = 0; r < ROUTES.length; r++) {
                for (int k = 0; k < KINDS.length; k++) {
                    boolean expected = groups[r].charAt(k) == '1';
                    assertThat(fix.allowedOn(ROUTES[r], KINDS[k])).as(fix + " on " + ROUTES[r] + ", " + KINDS[k])
                            .isEqualTo(expected);
                }
            }
        }
    }

    @Test
    void shouldNeverCombineTwoFixes_forGeneratedInput() {
        Random random = new Random(20261211L);
        Typo[] typos = Typo.values();
        List<String> failures = new ArrayList<>();
        int built = 0;
        int attempts = 0;
        while (built < 200_000) {
            attempts++;
            Typo first = typos[random.nextInt(typos.length)];
            Typo second = typos[random.nextInt(typos.length)];
            if (first == second) {
                continue;
            }
            Base base = Base.random(random);
            String once = first.apply(base.text(), base, random);
            String twice = once == null ? null : second.apply(once, base, random);
            if (twice == null) {
                continue;
            }
            built++;
            PhoneReadContext context = new PhoneReadContext(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.CONVERSION,
                    base.region() != null ? base.region() : pick(random, null, "GB", "ZA", "PH"), PREFIX, "604");
            PhoneReading r = PhoneNumberParser.read(twice, context);
            if (r.outcome() == PhoneReading.Outcome.NUMBER && r.fix() != null) {
                failures.add(first + "+" + second + ": " + twice + " -> " + r.number().stored() + " by " + r.fix());
            }
        }
        assertThat(failures).as("values read by one fix after two typos").isEmpty();
        assertThat(attempts).as("pairs tried").isLessThan(2_000_000);
    }

    /**
     * Whether the rules alone read a text as it stands. Only fix K's typo can land on such text (a
     * German mobile number without its {@code +49} is also a North American number), and that is
     * no typo, so the K typo is not made there.
     */
    private static boolean readsWithoutFix(String text, Base base) {
        PhoneReading r = PhoneNumberParser.read(text,
                new PhoneReadContext(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.CONVERSION, base.region(), PREFIX, null));
        return r.outcome() != PhoneReading.Outcome.REFUSED && r.fix() == null;
    }

    @Test
    void shouldUseNeither_whenTwoFixesDisagree() {
        // No value is read by both A and C: A's reading keeps no stray character, and C's keeps the
        // stray, which rule 5 refuses. C and K do meet: on a record in the Philippines, 639 is a
        // Saskatchewan area code to C and the Philippine country code to K.
        String value = "639-555-0123-45";
        PhoneReadContext philippines = new PhoneReadContext(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION, "PH", null,
                null);
        Map<PhoneFix, PhoneReading> readings = PhoneNumberParser.fixReadings(value, philippines);
        assertThat(readings.get(PhoneFix.C).number().stored()).isEqualTo("+16395550123;ext=45");
        assertThat(readings.get(PhoneFix.K).number().stored()).isEqualTo("+639555012345");

        PhoneReading r = PhoneNumberParser.read(value, philippines);
        assertThat(r.outcome()).isEqualTo(PhoneReading.Outcome.REFUSED);
        assertThat(r.fix()).isNull();

        PhoneReading noCountry = PhoneNumberParser.read(value,
                PhoneReadContext.of(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION));
        assertThat(noCountry.number().stored()).isEqualTo("+16395550123;ext=45");
        assertThat(noCountry.fix()).isEqualTo(PhoneFix.C);
    }

    @Test
    void shouldNameTheEarlierLetter_whenTwoFixesAgree() {
        PhoneReadContext homePhone = new PhoneReadContext(PhoneFieldKind.PATIENT_PHONE, PhoneRoute.CONVERSION, null,
                PREFIX, null);
        Map<PhoneFix, PhoneReading> readings = PhoneNumberParser.fixReadings("905-416-555-1234", homePhone);
        assertThat(readings.keySet()).containsExactly(PhoneFix.H, PhoneFix.L);

        PhoneReading r = PhoneNumberParser.read("905-416-555-1234", homePhone);
        assertThat(r.outcome()).isEqualTo(PhoneReading.Outcome.NUMBER);
        assertThat(r.number().stored()).isEqualTo("+14165551234");
        assertThat(r.fix()).isEqualTo(PhoneFix.H);
    }

    @Test
    void shouldChangeOnlyWhatTheFixAllows_forGeneratedInput() {
        Random random = new Random(7148_2026L);
        Map<PhoneFix, Integer> seen = new EnumMap<>(PhoneFix.class);
        List<String> failures = new ArrayList<>();
        for (int i = 0; i < 60_000; i++) {
            String value;
            Base base = Base.random(random);
            String region = base.region();
            if (i % 3 == 0) {
                value = soup(random);
                region = pick(random, null, "GB", "ZA", "HK", "PH");
            } else {
                Typo typo = Typo.values()[random.nextInt(Typo.values().length)];
                value = typo.apply(base.text(), base, random);
                if (value == null) {
                    continue;
                }
            }
            PhoneFieldKind kind = random.nextInt(4) == 0 ? PhoneFieldKind.FAX : PhoneFieldKind.PATIENT_PHONE;
            PhoneReadContext context = new PhoneReadContext(kind, PhoneRoute.CONVERSION, region,
                    kind == PhoneFieldKind.PATIENT_PHONE ? PREFIX : null, null);
            PhoneReading r = PhoneNumberParser.read(value, context);
            if (r.outcome() != PhoneReading.Outcome.NUMBER || r.fix() == null) {
                continue;
            }
            seen.merge(r.fix(), 1, Integer::sum);
            if (!changesOnlyWhatItMay(r.fix(), PhoneNumberParser.fold(value), r.number(), region)) {
                failures.add(r.fix() + ": " + value + " -> " + r.number().stored());
            }
        }
        assertThat(failures).isEmpty();
        for (PhoneFix fix : PhoneFix.values()) {
            assertThat(seen.getOrDefault(fix, 0)).as("values fixed by " + fix).isGreaterThan(200);
        }
    }

    @Test
    void shouldReadFixB_inAnExtensionField() {
        String[][] cases = {{"ex 22", "22"}, {"loc 22", "22"}, {"(x22)", "22"}, {"Ext #1", "1"}};
        for (String[] c : cases) {
            for (PhoneRoute route : new PhoneRoute[] {PhoneRoute.FORM, PhoneRoute.ADD_PATIENT_FORM,
                PhoneRoute.MACHINE, PhoneRoute.CDS_IMPORT, PhoneRoute.CONVERSION}) {
                ExtensionReading r = PhoneNumberParser.readExtension(c[0], route);
                assertThat(r.outcome()).as(c[0] + " on " + route).isEqualTo(PhoneReading.Outcome.NUMBER);
                assertThat(r.digits()).as(c[0] + " on " + route).isEqualTo(c[1]);
                assertThat(r.fix()).as(c[0] + " on " + route).isEqualTo(PhoneFix.B);
            }
            ExtensionReading setter = PhoneNumberParser.readExtension(c[0], PhoneRoute.SETTER);
            assertThat(setter.outcome()).as(c[0] + " on SETTER").isEqualTo(PhoneReading.Outcome.REFUSED);
            assertThat(setter.fix()).isNull();
        }
        ExtensionReading plain = PhoneNumberParser.readExtension("x22", PhoneRoute.CONVERSION);
        assertThat(plain.digits()).isEqualTo("22");
        assertThat(plain.fix()).as("a spelling rule 4 reads is no fix").isNull();
        assertThat(PhoneNumberParser.readExtension("loc 7785550123", PhoneRoute.CONVERSION).outcome())
                .as("a telephone number after a label is not an extension").isEqualTo(PhoneReading.Outcome.REFUSED);
    }

    @Test
    void shouldNotFollowAFix_withAnAreaCode() {
        PhoneReadContext withAreaCode = new PhoneReadContext(PhoneFieldKind.PHONE, PhoneRoute.CONVERSION, null, null,
                "604");
        PhoneReading r = PhoneNumberParser.read("555=1234", withAreaCode);
        assertThat(r.outcome()).isEqualTo(PhoneReading.Outcome.REFUSED);
        assertThat(r.fix()).isNull();
        assertThat(PhoneNumberParser.read("T: 555-1234", withAreaCode).outcome())
                .isEqualTo(PhoneReading.Outcome.REFUSED);
    }

    // ---- what each fix may change (the second table)

    private static boolean changesOnlyWhatItMay(PhoneFix fix, String folded, PhoneNumber number, String region) {
        String extension = number.extension();
        String result = number.e164().substring(1);
        String typed = digits(fix == PhoneFix.I ? keypad(folded) : folded);
        if (!typed.endsWith(extension)) {
            return false;
        }
        typed = typed.substring(0, typed.length() - extension.length());
        return switch (fix) {
            case A, B, C, G, I, J -> sameDigits(typed, result);
            case D -> typed.startsWith("00") && typed.substring(2).equals(result);
            case E -> oneZeroRemoved(typed, result) || (typed.startsWith("011") && oneZeroRemoved(typed.substring(3), result));
            case H -> clinicPrefixDropped(typed, result);
            case L -> sameProvinceAreaCodeDropped(typed, result);
            case K -> countryAdded(typed, result, region);
        };
    }

    /** Rule 8's own allowances: a leading 1 for North America, 011 before another country. */
    private static boolean sameDigits(String typed, String result) {
        return result.equals(typed) || (result.startsWith("1") && result.substring(1).equals(typed))
                || typed.equals("011" + result);
    }

    /** H: the digits dropped are the clinic prefix's own, and the rest are the number's. */
    private static boolean clinicPrefixDropped(String typed, String result) {
        String prefix = digits(PREFIX);
        return typed.startsWith(prefix) && sameDigits(typed.substring(prefix.length()), result);
    }

    /** L: the dropped area code is Canadian and names the same province as the number's own. */
    private static boolean sameProvinceAreaCodeDropped(String typed, String result) {
        if (typed.length() <= 3 || !result.startsWith("1") || result.length() != 11) {
            return false;
        }
        String dropped = CanadianAreaCodes.provinceOf(typed.substring(0, 3));
        return dropped != null && dropped.equals(CanadianAreaCodes.provinceOf(result.substring(1, 4)))
                && sameDigits(typed.substring(3), result);
    }

    private static boolean oneZeroRemoved(String typed, String result) {
        for (int i = 0; i < typed.length(); i++) {
            if (typed.charAt(i) == '0' && (typed.substring(0, i) + typed.substring(i + 1)).equals(result)) {
                return true;
            }
        }
        return false;
    }

    /** K: the result is the record's country code and the national number; typed with or without either, or a trunk 0. */
    private static boolean countryAdded(String typed, String result, String region) {
        if (region == null) {
            return false;
        }
        String cc = Integer.toString(PhoneNumberUtil.getInstance().getCountryCodeForRegion(region));
        if (!result.startsWith(cc)) {
            return false;
        }
        String national = result.substring(cc.length());
        return typed.equals(cc + national) || typed.equals(national) || typed.equals("0" + national);
    }

    /** ITU-T E.161 letters, outside a trailing extension label. */
    private static String keypad(String folded) {
        String text = folded.replaceAll("(?i)(?<=[ ,;])(?:;ext=|extension|extn|ext|xtn|xt|x|poste|#)\\.? ?(?=[0-9]+$)", "");
        StringBuilder out = new StringBuilder();
        String keys = "22233344455566677778889999";
        for (char c : text.toCharArray()) {
            char upper = Character.toUpperCase(c);
            out.append(upper >= 'A' && upper <= 'Z' ? keys.charAt(upper - 'A') : c);
        }
        return out.toString();
    }

    private static String digits(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= '0' && c <= '9') {
                out.append(c);
            }
        }
        return out.toString();
    }

    // ---- generated input

    /**
     * A valid number to make typos in: a North American number with a Canadian or toll-free area
     * code, written in one of the usual ways, or another country's number written with {@code +}.
     *
     * @param region the record's country for a number from another country, else null
     */
    private record Base(String text, String region, boolean northAmerican) {

        private static final String[] AREAS = {"604", "778", "250", "236", "416", "905", "647", "613", "403", "514",
            "800", "888", "877"};
        private static final String[] REGIONS = {"GB", "ZA", "AU", "HK", "IL", "DE", "FR", "CH", "PH", "NZ"};

        static Base random(Random random) {
            if (random.nextInt(4) == 0) {
                String region = REGIONS[random.nextInt(REGIONS.length)];
                PhoneNumberUtil util = PhoneNumberUtil.getInstance();
                PhoneNumberType type = random.nextBoolean() ? PhoneNumberType.FIXED_LINE : PhoneNumberType.MOBILE;
                Phonenumber.PhoneNumber example = util.getExampleNumberForType(region, type);
                return new Base(util.format(example, PhoneNumberFormat.INTERNATIONAL), region, false);
            }
            String area = AREAS[random.nextInt(AREAS.length)];
            String exchange = (2 + random.nextInt(8)) + String.format(Locale.ROOT, "%02d", random.nextInt(100));
            String line = String.format(Locale.ROOT, "%04d", random.nextInt(10_000));
            String lead = pick(random, "", "", "", "1-", "+1 ");
            String text = switch (random.nextInt(5)) {
                case 0 -> lead + area + exchange + line;
                case 1 -> lead + "(" + area + ") " + exchange + "-" + line;
                case 2 -> lead + area + "." + exchange + "." + line;
                case 3 -> lead + area + " " + exchange + " " + line;
                default -> lead + area + "-" + exchange + "-" + line;
            };
            return new Base(text, null, true);
        }
    }

    private static final Pattern GROUPED = Pattern.compile("(?:\\+?1[ .-])?\\(?[2-9][0-9]{2}\\)?[ .-]?[0-9]{3}[ .-][0-9]{4}");
    private static final Pattern UNBROKEN = Pattern.compile("(?:\\+?1)?[2-9][0-9]{9}");
    private static final Pattern SEPARATOR_BETWEEN_DIGITS = Pattern.compile("(?<=[0-9])[ .-](?=[0-9])");
    private static final Pattern TOLL_FREE = Pattern.compile("(.*8(?:00|33|44|55|66|77|88)\\)?[ .-]?)([0-9]{3})([ .-]?)([0-9]{4})");

    /** One kind of typo per fix: each turns a valid text into what that fix reads, or answers null where it cannot. */
    private enum Typo {
        A((text, base, r) -> {
            List<Integer> at = new ArrayList<>();
            Matcher m = SEPARATOR_BETWEEN_DIGITS.matcher(text);
            while (m.find()) {
                at.add(m.start());
            }
            String stray = pick(r, "=", "_", "`");
            if (at.isEmpty() || r.nextInt(4) == 0) {
                int i = 1 + r.nextInt(Math.max(1, text.length() - 1));
                return i < text.length() && Character.isDigit(text.charAt(i - 1)) && Character.isDigit(text.charAt(i))
                        ? text.substring(0, i) + stray + text.substring(i) : null;
            }
            int i = at.get(r.nextInt(at.size()));
            return text.substring(0, i) + stray + text.substring(i + 1);
        }),
        B((text, base, r) -> text + pick(r, " ex %s", " loc %s", " local %s", " (ext. %s)", " Ext #%s", " (x%s)",
                ", ex. %s").formatted(1 + r.nextInt(9999))),
        C((text, base, r) -> base.northAmerican() && GROUPED.matcher(text).matches()
                ? text + pick(r, "-", ", ", "; ", " ") + groupOf(r) : null),
        D((text, base, r) -> text.startsWith("+") ? "00" + text.substring(1) : null),
        E((text, base, r) -> {
            if (base.region() == null || !text.startsWith("+")
                    || !"0".equals(PhoneNumberUtil.getInstance().getNddPrefixForRegion(base.region(), true))) {
                return null;
            }
            String cc = Integer.toString(PhoneNumberUtil.getInstance().getCountryCodeForRegion(base.region()));
            int after = 1 + cc.length();
            return text.startsWith("+" + cc + " ") ? text.substring(0, after + 1) + "0" + text.substring(after + 1) : null;
        }),
        G((text, base, r) -> pick(r, "T: ", "Tel: ", "Ph: ", "Phone: ", "TEL: ", "ph: ", "PHONE:") + text),
        H((text, base, r) -> base.northAmerican() || text.startsWith("+") ? PREFIX + pick(r, "", " ") + text : null),
        I((text, base, r) -> {
            Matcher m = TOLL_FREE.matcher(text);
            if (!m.matches()) {
                return null;
            }
            String letters = "ABCDEFGHJKMNPRSTUVWYZ";
            StringBuilder seven = new StringBuilder(m.group(2) + m.group(4));
            int count = 1 + r.nextInt(7);
            for (int i = 0; i < count; i++) {
                seven.setCharAt(7 - 1 - i, letters.charAt(r.nextInt(letters.length())));
            }
            return m.group(1) + seven.substring(0, 3) + m.group(3) + seven.substring(3);
        }),
        J((text, base, r) -> UNBROKEN.matcher(text).matches() ? text + pick(r, "-", " ", ", ", ";") + groupOf(r) : null),
        K((text, base, r) -> {
            if (base.region() == null) {
                return null;
            }
            PhoneNumberUtil util = PhoneNumberUtil.getInstance();
            String cc = Integer.toString(util.getCountryCodeForRegion(base.region()));
            if (!text.startsWith("+" + cc + " ")) {
                return null;
            }
            String ndd = util.getNddPrefixForRegion(base.region(), true);
            String sep = pick(r, " ", "-", "");
            // A trunk 0 written already (typo E) makes dropping the + a second slip, never national style.
            int variant = text.substring(cc.length() + 2).startsWith("0") ? 0 : r.nextInt(3);
            java.util.function.UnaryOperator<String> drop = t -> {
                String rest = t.substring(1 + cc.length()).strip();
                return switch (variant) {
                    case 0 -> cc + sep + rest;
                    case 1 -> (ndd == null ? "" : ndd) + rest;
                    default -> "-" + rest;
                };
            };
            // Without its +, a number's digits can be another number as they stand (643 234 5678 is
            // North American); a slip in such a value is one slip in that other number.
            String dropped = drop.apply(base.text());
            return readsWithoutFix(dropped, base) || readsWithoutFix(digits(dropped), base) ? null : drop.apply(text);
        }),
        L((text, base, r) -> {
            if (!base.northAmerican() || !GROUPED.matcher(text).matches() || text.startsWith("1") || text.startsWith("+")) {
                return null;
            }
            String area = digits(text).substring(0, 3);
            String province = CanadianAreaCodes.provinceOf(area);
            if (province == null) {
                return null;
            }
            String lead = "BC".equals(province) ? pick(r, "604", "250", "778", "236") : pick(r, "416", "905", "647", "613");
            return CanadianAreaCodes.provinceOf(lead).equals(province) ? lead + pick(r, "-", " ", ".") + text : null;
        });

        private final TypoMaker maker;

        Typo(TypoMaker maker) {
            this.maker = maker;
        }

        String apply(String text, Base base, Random random) {
            return maker.make(text, base, random);
        }
    }

    @FunctionalInterface
    private interface TypoMaker {
        String make(String text, Base base, Random random);
    }

    private static String groupOf(Random random) {
        int length = 2 + random.nextInt(5);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < length; i++) {
            out.append((char) ('0' + random.nextInt(10)));
        }
        return out.toString();
    }

    private static String soup(Random random) {
        String[] tokens = {"0", "1", "2", "5", "7", "604", "416", "905", "555", "0123", "800", "00", "011", "+", "+1",
            " ", "-", ".", "(", ")", "=", "_", "`", ",", ";", ":", "#", "x", "ex", "loc", "Ext", "T:", "Fax:", "F:",
            "AROGA", "CELL", "mom", "27", "44", "852", "021", "913", "6660"};
        StringBuilder out = new StringBuilder();
        int length = 2 + random.nextInt(12);
        for (int i = 0; i < length; i++) {
            out.append(tokens[random.nextInt(tokens.length)]);
        }
        return out.toString();
    }

    @SafeVarargs
    private static <T> T pick(Random random, T... choices) {
        return choices[random.nextInt(choices.length)];
    }
}
