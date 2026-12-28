/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Directions put together from common wordings, with the quantity worked out from the parts and not by the parser.
 *
 * <p>The answer key holds directions as people wrote them. These tests cover the combinations that nobody happened to
 * write: every dose with every schedule, length, order and remark. A failure names the direction and both numbers; the
 * same seed always gives the same directions.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Generated directions with a known quantity")
class SigGeneratedDirectionsUnitTest {

    private static final int DIRECTIONS = 4_000;
    private static final int SHOWN = 20;

    /**
     * A piece of a direction.
     *
     * @param text  String the wording
     * @param value int half units for a dose, days for a length, and doses in four weeks for a schedule
     */
    private record Part(String text, int value) {
    }

    private record Step(Part dose, Part often, Part length) {

        private int halves() {
            return dose.value() * often.value() * length.value() / FOUR_WEEKS;
        }

        /** {@code 2 tabs daily x 7 days} after {@code 1 tab BID x 7 days} may be the same week again. */
        private boolean maySayAgain(Step before) {
            boolean comesToTheSame = length.value() == before.length.value()
                    && dose.value() * often.value() == before.dose.value() * before.often.value();
            boolean comparable = dose.value() == before.dose.value() || WHOLE_DAY.contains(often.text())
                    || WHOLE_DAY.contains(before.often.text());
            boolean morningAndNight = List.of(often.text(), before.often.text()).contains("every morning")
                    && (often.text().matches("qhs|at bedtime") || before.often.text().matches("qhs|at bedtime"));
            return comesToTheSame && comparable && !morningAndNight;
        }
    }

    private static final int FOUR_WEEKS = 28;

    /** Schedules after which the amount may be that of the whole day. */
    private static final Set<String> WHOLE_DAY = Set.of("daily", "once daily", "once a day", "every day", "OD", "qd");

    private static final List<Part> TABLETS = List.of(new Part("1 tab", 2), new Part("one tablet", 2),
            new Part("1 (one) tablet", 2), new Part("one (1) tab", 2), new Part("2 tabs", 4), new Part("two tablets", 4),
            new Part("1/2 tab", 1), new Part("half a tablet", 1), new Part("one-half tablet", 1), new Part("½ tab", 1),
            new Part("1 1/2 tabs", 3), new Part("1½ tablets", 3), new Part("one and a half tablets", 3),
            new Part("1.5 tabs", 3), new Part("1-2 tabs", 4), new Part("1 to 2 tablets", 4),
            new Part("one or two tablets", 4), new Part("3 tabs", 6), new Part("1", 2), new Part("two", 4));

    private static final List<Part> DAILY = List.of(new Part("daily", 28), new Part("once daily", 28),
            new Part("once a day", 28), new Part("every day", 28), new Part("OD", 28), new Part("qd", 28),
            new Part("BID", 56), new Part("b.i.d.", 56), new Part("twice daily", 56), new Part("two times a day", 56),
            new Part("2 times daily", 56), new Part("two (2) times daily", 56), new Part("every 12 hours", 56),
            new Part("q12h", 56), new Part("TID", 84), new Part("3 times a day", 84), new Part("three times daily", 84),
            new Part("3x/day", 84), new Part("every 8 hours", 84), new Part("q8h", 84), new Part("QID", 112),
            new Part("four times a day", 112), new Part("every 6 hours", 112), new Part("every 4-6 hours", 168),
            new Part("q4h", 168), new Part("at bedtime", 28), new Part("qhs", 28), new Part("every morning", 28),
            new Part("in the morning and at bedtime", 56), new Part("at 8 am and 8 pm", 56),
            new Part("with breakfast and supper", 56), new Part("TID and at bedtime", 112));

    private static final List<Part> NOT_DAILY = List.of(new Part("every other day", 14), new Part("every 2 days", 14),
            new Part("q2d", 14), new Part("once weekly", 4), new Part("weekly", 4), new Part("every week", 4),
            new Part("once a week", 4), new Part("twice weekly", 8), new Part("3 times a week", 12),
            new Part("three times per week", 12), new Part("every 2 weeks", 2), new Part("every Monday", 4),
            new Part("on Mon, Wed and Fri", 12), new Part("every Tuesday and Thursday", 8), new Part("on weekdays", 20),
            new Part("BID 5 days a week", 40), new Part("twice daily every other day", 28));

    private static final List<Part> ANY_LENGTH = List.of(new Part("x 7 days", 7), new Part("for 7 days", 7),
            new Part("x7d", 7), new Part("x 1 week", 7), new Part("for one week", 7), new Part("x 10 days", 10),
            new Part("for 10 days", 10), new Part("for ten (10) days", 10), new Part("x 2 weeks", 14),
            new Part("for 14 days", 14), new Part("x 2/52", 14), new Part("for a month", 30), new Part("x 1 month", 30),
            new Part("x 30 days", 30), new Part("x 30d", 30), new Part("for 3 months", 90), new Part("x 90 days", 90),
            new Part("for the next 5 days", 5), new Part("for a total of 21 days", 21));

    private static final List<Part> WHOLE_WEEKS = List.of(new Part("x 4 weeks", 28), new Part("for 28 days", 28),
            new Part("for four weeks", 28), new Part("x 28 days", 28), new Part("x 8 weeks", 56),
            new Part("for 56 days", 56), new Part("x 12 weeks", 84), new Part("for 84 days", 84));

    private static final List<String> VERBS = List.of("", "Take ", "take ", "Give ", "Sig: Take ", "Please take ");
    private static final List<String> ROUTES = List.of("", "", " PO", " po", " by mouth", " orally", " p.o.");

    /** Remarks that change nothing; none of them ends with a full stop. */
    private static final List<String> REMARKS = List.of("with food", "for pain", "for 2 separate infections",
            "as directed", "with a full glass of water", "for high blood pressure", "do not crush",
            "avoid alcohol", "finish all medication", "(for cough)", "may cause drowsiness", "on an empty stomach",
            "take with 1 glass of water", "follow up in 2 weeks", "do not take extra doses", "keep in the fridge",
            "if pain persists call your doctor", "swallow whole", "stop if rash");

    private final List<String> wrong = new ArrayList<>();
    private int counted;

    /**
     * Combine reviewed directions with independent remarks from the gate. The answer includes the reason
     * for withholding a quantity and distinguishes a clarification from a save blocker.
     */
    @ParameterizedTest(name = "{1} in {2}")
    @CsvSource(delimiter = '|', textBlock = """
            development | Take 1 tablet PO every 8 hours for 7 days. Dispense #7 tabs | %s. For pain in both knees
            development | Take 1 tab BID x 7 days. Disp 0.5 tab | %s. Take with food
            development | Take 1/2 tablet daily x 7 days, disp 1/2 tablet | %s. Take with food
            development | Take 1 tab BID x 7 days. Hold at night | %s (take with food)
            development | Take a single dose of 2 tabs | %s. For headache lasting 2 days
            blind-1 | Take 1 tablet with each meal for 30 days | %s, drink 2 litres of water daily
            blind-1 | Take 1 tablet with each meal for 30 days | Drink 2 litres of water daily. %s
            blind-1 | Take 1 tablet with each meal for 30 days | %s, drink 2 litres of water
            blind-1 | 1 tab BID | %s, for headache lasting 2 days
            blind-2 | 4 tabs as a single dose on empty stomach | %s, for headache lasting 2 days
            blind-2 | 2 tabs daily x 1 week then as discussed | %s. Stop if rash
            review-7327 | Take 2 tabs on day 0 and 1 tab on day 1 | %s, 2 refills
            review-7327 | q12h, 4 doses, 1 tab | %s, 2 refills
            review-7327 | q12h, 4 doses, 1 tab | %s. 2 refills
            review-7327 | 1 drop OD 5 days per week x 4 weeks | Check BP twice daily. %s
            review-7327 | 1 drop OD 5 days per week x 4 weeks | %s, drink 2 litres of water daily
            review-7327 | 1 drop BID for dry eyes x 30 days | %s. For pain in both knees
            review-7327 | 1 drop OS (14 drops total) | %s, for rash on both arms
            review-7327 | 1 tab, max 3 per day x 7 days | %s. If fever lasts more than 3 days call the clinic
            review-7327 | 1 tab, max 3 per day x 7 days | %s, for infection since 3 days
            review-7327 | 1 tab, max 3 per day x 7 days | %s. If fever persists, call the clinic
            review-7327 | 1 tab, max 3 per day x 7 days | %s. If pain lasts 3 hours, call the clinic
            review-7327 | 1 tab, max 3 per day x 7 days | %s. If pain continues for 30 minutes call the clinic
            review-7327 | 1 drop OD 5 days per week x 4 weeks | %s, drink plenty of water
            review-7327 | Take 1 tab BID x 7 days and | %s. Take with food
            review-7327 | Take 1 tab BID x 7 days then | %s. Take with food
            review-7327 | Take 1 tab BID x 7 days then | %s (avoid alcohol)
            review-7327 | Take 1 tab BID x 7 days and | %s, take with food
            tests-2026.08 | 1 drop OS x 7 days (14 drops total) | %s, for pain in both knees
            round-2 | apply sparingly to face od-bid prn, 30 g | %s (for headache lasting 2 days)
            round-2 | 0.3 mg IM outer thigh for anaphylaxis, call 911, may repeat in 5-15 min. 2 pens | %s, 2 refills
            round-2 | Test sugars QID while on prednisone x 14 days, 1 strip each time | %s, monitor INR weekly for 4 weeks
            round-3 | TEST SUGARS QID, 1 STRIP EACH TIME, 3 MONTH SUPPLY | %s, check BP twice daily
            """)
    void shouldKeepTheReviewedAnswer_whenAdviceHasItsOwnNumbers(String key, String original, String template)
            throws IOException {
        SigAnswerTable.Row row = SigAnswerTable.rows(SigAnswerTable.ROOT.resolve("answer-key").resolve(key + ".tsv"))
                .stream().filter(candidate -> candidate.directions().equals(original)).findFirst().orElseThrow();
        String directions = template.formatted(original);
        ParsedSig result = SigParser.parse(directions, row.product());
        assertThat(SigAnswerTable.Answer.of(result)).as(directions).isEqualTo(SigAnswerTable.Answer.expected(row));
    }

    @Test
    void shouldKeepTheSiteAmbiguous_forAPatchEvenWithoutAProductForm() {
        ParsedSig result = SigParser.parse("Apply 1 patch for pain in both knees daily x 14 days", ProductContext.EMPTY);
        assertThat(result.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
        assertThat(result.suggestedQuantityText()).isEmpty();
    }

    @ParameterizedTest(name = "then, {0}")
    @CsvSource(delimiter = '|', textBlock = """
            1 tab daily x 7 days | 21   | ''
            daily x 7 days       | 21   | ''
            stop                 | 14   | ''
            stop. Take with food | 14   | ''
            stop if rash         | none | UNREAD_TEXT
            for 3 days 1 tab daily | none | LENGTH_UNCLEAR
            """)
    void shouldRecogniseAnExplicitEnd_afterAPunctuatedStep(String continuation, String quantity, String reason) {
        ParsedSig result = SigParser.parse("1 tab BID x 7 days then, " + continuation, ProductContext.ofForm("TABLET"));
        assertThat(SigAnswerTable.quantityText(result)).isEqualTo(quantity);
        assertThat(SigAnswerTable.Answer.of(result).reasonCode()).isEqualTo(reason);
    }

    @ParameterizedTest(name = "after a complete course, {0}")
    @CsvSource(delimiter = '|', textBlock = """
            then re-evaluate                          | 14   | ''
            then re - evaluate                        | 14   | ''
            then switch to Tylenol. Avoid alcohol     | 14   | ''
            then switch to Tylenol as discussed       | none | UNREAD_TEXT
            and if pain                               | none | MAY_CHANGE
            and when in pain                          | none | MAY_CHANGE
            and if fever persists, call the clinic    | 14   | ''
            and if dizzy, call the clinic             | 14   | ''
            """)
    void shouldDistinguishAdditionalDosingFromFollowUpAdvice(String next, String quantity, String reason) {
        ParsedSig result = SigParser.parse("Take 1 tab BID x 7 days " + next, ProductContext.ofForm("TABLET"));
        assertThat(SigAnswerTable.quantityText(result)).isEqualTo(quantity);
        assertThat(SigAnswerTable.Answer.of(result).reasonCode()).isEqualTo(reason);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            x 10 days. Dispense 100 tablets | none | DISPENSED_DIFFERS
            x 10 days. Dispense 20 tablets  | none | DISPENSED_DIFFERS
            x 10 days. Dispense 30 tablets  | 30   | ''
            Dispense 100 tablets            | 100  | ''
            """)
    void shouldCompareAWrittenCountWithABoundedPrnMaximum(String suffix, String quantity, String reason) {
        ParsedSig result = SigParser.parse("Take 1 tab prn, max 3 per day, " + suffix, ProductContext.ofForm("TABLET"));
        assertThat(SigAnswerTable.quantityText(result)).isEqualTo(quantity);
        assertThat(SigAnswerTable.Answer.of(result).reasonCode()).isEqualTo(reason);
        assertThat(result.saveBlocker() != null).isEqualTo(!reason.isEmpty());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "1 drop OU now then 1 drop OD and 2 drops OS twice daily x 7 days | OPHTHALMIC SOLUTION | 44",
            "1 tab now then 1 tab QAM and 2 tabs QHS x 7 days                 | TABLET              | 22"
    })
    void shouldNotApplyALaterScheduleToTheOpeningDose_whenTheAmountsDiffer(String text, String form, int count) {
        ParsedSig result = SigParser.parse(text, ProductContext.ofForm(form));
        assertThat(result.suggestedQuantity()).isEqualTo(count);
        assertThat(result.frequencyCode()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "1 tab daily x 7 days and 1 extra tab if needed",
            "1 tab BID x 7 days, 1 tab extra if pain"
    })
    void shouldWithholdForAnUnboundedExtraDose(String text) {
        ParsedSig result = SigParser.parse(text, ProductContext.ofForm("TABLET"));
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.noQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
    }

    @Test
    void shouldNotBorrowAScheduleFollowingANewStepForTheSecondEye() {
        ParsedSig result = SigParser.parse("1 drop OD BID and OS then 1 drop OU BID x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.noQuantityReason()).isEqualTo(NoQuantityReason.STEP_INCOMPLETE);
    }

    @Test
    void shouldWithholdForAConflictingFraction_beforeAParentheticalRemark() {
        ParsedSig result = SigParser.parse("Take 1 tab BID x 7 days. Disp 0.5 tab (take with food)",
                new ProductContext("TABLET", "", "", "", false, ""));
        assertThat(result.suggestedQuantityText()).isEmpty();
        assertThat(result.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);
        // A parenthesis alone does not close an order for the separate save-time count check.
        assertThat(result.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take with food. ", "Avoid alcohol; ", "Check BP twice daily\n"})
    void shouldKeepAVolumeAsTheDose_whenAnUnrelatedSentenceComesFirst(String prefix) {
        ParsedSig volume = SigParser.parse(prefix + "250 mL, QD", ProductContext.EMPTY);
        assertThat(volume.suggestedQuantityText()).isEmpty();
        assertThat(volume.noQuantityReason()).isEqualTo(NoQuantityReason.NO_LENGTH);
    }

    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {1, 2, 3})
    void shouldComeToTheKnownQuantity_forOneStep(long seed) {
        Random random = new Random(seed);
        for (int n = 0; n < DIRECTIONS; n++) {
            Part dose = one(random, TABLETS);
            boolean daily = random.nextInt(4) > 0;
            Part often = one(random, daily ? DAILY : NOT_DAILY);
            Part length = one(random, daily && random.nextBoolean() ? ANY_LENGTH : WHOLE_WEEKS);
            String verb = one(random, VERBS);
            String text = verb + dose.text() + one(random, ROUTES) + " " + often.text() + " " + length.text();
            check(remarked(random, text), quantity(dose, often, length));
        }
        assertAllRight();
    }

    /** A schedule before the dose, a length before the schedule, or each part on a line of its own. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {4, 5})
    void shouldComeToTheKnownQuantity_inAnotherOrder(long seed) {
        Random random = new Random(seed);
        for (int n = 0; n < DIRECTIONS; n++) {
            Part dose = one(random, TABLETS.subList(0, TABLETS.size() - 2));
            Part often = one(random, DAILY);
            Part length = one(random, WHOLE_WEEKS);
            String route = one(random, ROUTES);
            String text = switch (random.nextInt(4)) {
                case 0 -> "Take " + dose.text() + route + " " + length.text() + " " + often.text();
                case 1 -> dose.text() + route + "\n" + often.text() + "\n" + length.text();
                case 2 -> ("Take " + dose.text() + route + " " + often.text() + ", " + length.text())
                        .toUpperCase(Locale.ROOT);
                default -> "Take " + dose.text() + route + ", " + often.text() + ", " + length.text() + ".";
            };
            check(text, quantity(dose, often, length));
        }
        assertAllRight();
    }

    /** The quantity of a taper is the sum of its steps. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {6, 7, 8})
    void shouldAddUpTheSteps_forATaper(long seed) {
        Random random = new Random(seed);
        List<String> links = List.of(" then ", ", then ", ". Then ", "; then ", ", ", "\nthen take ", ", followed by ");
        for (int n = 0; n < DIRECTIONS; n++) {
            String link = one(random, links);
            StringBuilder text = new StringBuilder(one(random, VERBS));
            int count = 2 + random.nextInt(3);
            List<Step> steps = new ArrayList<>();
            for (int k = 0; k < count; k++) {
                Step step = new Step(one(random, TABLETS.subList(0, TABLETS.size() - 2)), one(random, DAILY),
                        one(random, ANY_LENGTH.subList(0, ANY_LENGTH.size() - 1)));
                text.append(k == 0 ? "" : link).append(step.dose().text()).append(' ').append(step.often().text())
                        .append(' ').append(step.length().text());
                steps.add(step);
            }
            text.append(random.nextInt(3) == 0 ? " then stop" : "");
            boolean saidTwice = link.equals(", ") && IntStream.range(1, steps.size())
                    .anyMatch(i -> steps.get(i).maySayAgain(steps.get(i - 1)));
            int halves = steps.stream().mapToInt(Step::halves).sum();
            check(remarked(random, text.toString()), saidTwice ? 0 : (halves + 1) / 2);
        }
        assertAllRight();
    }

    /** Drops for one eye, both eyes, or a different number for each. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {9, 10})
    void shouldCountBothEyes_forDrops(long seed) {
        List<Part> drops = List.of(new Part("1 drop", 1), new Part("one drop", 1), new Part("2 drops", 2),
                new Part("2 gtts", 2), new Part("1-2 drops", 2), new Part("1 gtt", 1));
        List<Part> eyes = List.of(new Part("in the left eye", 1), new Part("OS", 1), new Part("in the right eye", 1),
                new Part("to the affected eye", 1), new Part("in both eyes", 2), new Part("OU", 2),
                new Part("in each eye", 2), new Part("to both eyes", 2), new Part("into the eyes", 2));
        List<Part> often = DAILY.stream().filter(part -> !part.text().equals("OD")).toList();
        Random random = new Random(seed);
        for (int n = 0; n < DIRECTIONS; n++) {
            Part drop = one(random, drops);
            Part eye = one(random, eyes);
            Part schedule = one(random, often);
            Part length = one(random, ANY_LENGTH);
            String verb = one(random, List.of("", "Instill ", "Put ", "Use "));
            String text = random.nextBoolean() ? verb + drop.text() + " " + eye.text() + " " + schedule.text()
                    : verb + drop.text() + " " + schedule.text() + " " + eye.text();
            check("OPHTHALMIC SOLUTION", text + " " + length.text(),
                    drop.value() * eye.value() * schedule.value() * length.value() / FOUR_WEEKS);
        }
        assertAllRight();
    }

    /** A schedule written twice is checked and never added up; two that differ give no quantity. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {12, 13})
    void shouldNotAddUpASchedule_thatIsWrittenTwice(long seed) {
        List<Part> rates = DAILY.stream().filter(part -> part.value() > FOUR_WEEKS && !part.text().startsWith("at ")
                && !part.text().startsWith("in ") && !part.text().startsWith("with ") && !part.text().contains("4")
                && !part.text().contains("and")).toList();
        Random random = new Random(seed);
        for (int n = 0; n < DIRECTIONS; n++) {
            Part dose = one(random, TABLETS.subList(0, TABLETS.size() - 2));
            Part often = one(random, rates);
            Part again = one(random, rates);
            Part length = one(random, ANY_LENGTH);
            String text = switch (random.nextInt(3)) {
                case 0 -> dose.text() + " " + often.text() + ", " + again.text() + " " + length.text();
                case 1 -> dose.text() + " " + often.text() + " (" + again.text() + ") " + length.text();
                default -> dose.text() + " " + often.text() + " " + length.text() + ". Take " + again.text() + ".";
            };
            check(text, often.value() == again.value() ? quantity(dose, often, length) : 0);
        }
        assertAllRight();
    }

    /** One word that nobody can explain, inside the direction, is enough to give no quantity. */
    @ParameterizedTest(name = "seed {0}")
    @ValueSource(longs = {11})
    void shouldGiveNoQuantity_whenAWordInsideIsUnknown(long seed) {
        Random random = new Random(seed);
        List<String> unknown = List.of("xyzzy", "qrs", "blorp", "7", "zz9");
        for (int n = 0; n < DIRECTIONS; n++) {
            Part dose = one(random, TABLETS.subList(0, TABLETS.size() - 2));
            Part often = one(random, DAILY);
            Part length = one(random, ANY_LENGTH);
            String word = " " + one(random, unknown) + " ";
            String text = "Take " + dose.text() + (random.nextBoolean() ? word + often.text() + " " : " " + often.text()
                    + word) + length.text();
            check(text, 0);
        }
        assertAllRight();
    }

    /** Walk each date independently of the parser. A dose goes in each eye twice per treatment day. */
    @Test
    void shouldCountOnlyNamedWeekdays_fromTheWrittenStart() {
        for (DayOfWeek start : DayOfWeek.values()) {
            for (DayOfWeek other : DayOfWeek.values()) {
                if (start == other) {
                    continue;
                }
                int drops = 0;
                for (int day = 1; day <= 20; day++) {
                    DayOfWeek today = start.plus(day - 1L);
                    if (today == start || today == other) {
                        drops += 4;
                    }
                    if (day >= 7) {
                        String pair = weekday(start) + "s and " + weekday(other) + "s";
                        String text = "1 drop OU BID on " + pair + " for " + day + " days";
                        check("OPHTHALMIC SOLUTION", text + " starting " + weekday(start), drops);
                        // A complete week holds both days regardless of the start. A partial week may not.
                        if (start.compareTo(other) < 0) {
                            check("OPHTHALMIC SOLUTION", text, day % 7 == 0 ? drops : 0);
                        }
                    }
                }
            }
        }
        assertAllRight();
    }

    /** Count scheduled dates independently, including partial weeks and limits in either order. */
    @Test
    void shouldApplyDailyAndWeeklyPrnLimits_onlyOnTreatmentDays() {
        Set<DayOfWeek> active = Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY);
        for (DayOfWeek start : DayOfWeek.values()) {
            int treated = 0;
            for (int days = 1; days <= 28; days++) {
                if (active.contains(start.plus(days - 1L))) {
                    treated++;
                }
                if (days >= 7) {
                    String text = "Take 1 tab q4h PRN on Mon Wed Fri ";
                    String length = " x " + days + " days starting " + weekday(start);
                    check(text + "max 4 tabs/day" + length, 4 * treated);
                    // A six-day remainder can contain all three treatment days.
                    int remainder = treated - 3 * (days / 7);
                    int weekly = 10 * (days / 7) + Math.min(10, 4 * remainder);
                    check(text + "max 4 tabs/day, max 10 tabs/week" + length, weekly);
                    check(text + "max 10 tabs/week, max 4 tabs/day" + length, weekly);
                }
            }
        }
        assertAllRight();
    }

    private static String weekday(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL, Locale.ENGLISH);
    }

    private static int quantity(Part dose, Part often, Part length) {
        return (dose.value() * often.value() * length.value() / FOUR_WEEKS + 1) / 2;
    }

    private static String remarked(Random random, String text) {
        String remark = one(random, REMARKS);
        return switch (random.nextInt(4)) {
            case 0 -> text + ". " + remark.substring(0, 1).toUpperCase(Locale.ROOT) + remark.substring(1) + ".";
            case 1 -> text + ", " + remark;
            case 2 -> text + " " + (remark.startsWith("(") ? remark : "(" + remark + ")");
            default -> text;
        };
    }

    private void check(String directions, int expected) {
        check("TABLET", directions, expected);
    }

    private void check(String form, String directions, int expected) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(form));
        counted++;
        if (answer.suggestedQuantity() != expected) {
            wrong.add("\"%s\": expected %d, got %d %s %s".formatted(directions, expected, answer.suggestedQuantity(),
                    answer.noQuantityReason(), answer.unreadText()));
        }
    }

    private void assertAllRight() {
        assertThat(wrong.stream().limit(SHOWN)).as("%d of %d directions", wrong.size(), counted).isEmpty();
    }

    private static <T> T one(Random random, List<T> choices) {
        return choices.get(random.nextInt(choices.size()));
    }
}
