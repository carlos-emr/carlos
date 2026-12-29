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

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Unit tests for {@link SigParser}: every field of an answer, and every reason for having no quantity. Which quantity
 * a direction comes to is tested with the answer key, by the thousand.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigParser: the whole answer")
class SigParserUnitTest {

    private static final String EYE_DROPS = "OPHTHALMIC SOLUTION";
    private static final int LONGER_THAN_READ = 9_000;

    @Test
    void shouldReadDirectionsWithoutProductHints_whenProductIsNull() {
        String directions = "Take 1 tablet daily for 7 days";
        ParsedSig withoutProduct = SigParser.parse(directions, null);
        assertThat(withoutProduct).isEqualTo(SigParser.parse(directions, ProductContext.EMPTY));
        assertThat(withoutProduct.suggestedQuantity()).isEqualTo(7);
    }

    @Test
    void shouldDeclineRefillConfirmation_whenProductIsNull() {
        String directions = "Take 1 tablet daily for 90 days. Dispense 30 tablets with 2 refills.";
        BigDecimal fill = BigDecimal.valueOf(30);
        BigDecimal course = BigDecimal.valueOf(90);
        assertThat(SigParser.confirmsRefillOrder(directions, null, fill, 2, course)).isFalse();
        assertThat(SigParser.confirmsRefillOrder(directions, ProductContext.ofForm("TABLET"), fill, 2, course))
                .isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet with each meal on weekdays for 2 weeks   | TID 5 days weekly | 30",
            "Take 1 tablet on weekdays with each meal for 2 weeks   | TID 5 days weekly | 30",
            "Take 1 tablet with each meal except Sunday for 2 weeks | TID 6 days weekly | 36",
            "Take 1 tablet with each meal every other day x 14 days | TID every 2 days  | 21",
            "Take 1 tablet before each meal every day for 7 days    | TID               | 21",
            "Take 1 tablet every day with each meal for 7 days      | TID               | 21",
            "Take 1 tablet with each meal daily for 7 days          | TID               | 21",
            "Take 1 tablet with each meal TID on weekdays x 2 weeks | TID 5 days weekly | 30",
            "Take 1 tablet with each meal and at bedtime x 7 days   | QID               | 28",
            "Take 1 tablet with meals on weekdays x 2 weeks         | 5 days weekly     | 10",
            "Take 1 tablet BID with meals x 7 days                  | BID               | 14"
    })
    void shouldCountMealsOncePerTreatmentDay(String directions, String frequency, String quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm("TABLET"));

        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.suggestedQuantityText()).isEqualTo(quantity);
        assertThat(answer.noQuantityReason()).isNull();
    }

    @Test
    void shouldWithholdMealCountWhenTheSchedulesCannotBeCombined() {
        ParsedSig answer = SigParser.parse("1 tablet with each meal every 3 days for 2 weeks",
                ProductContext.ofForm("TABLET"));

        assertThat(answer.frequencyCode()).isEmpty();
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Take 6 tablets once daily x 4 weeks. NOT DAILY.",
            "NOT DAILY. Take 1 tab daily x 7 days",
            "Take 1 tablet twice daily x 7 days. Not BID.",
            "Take 1 tablet weekly x 4 weeks. NOT WEEKLY",
            "Take 1 tab once daily (not daily) x 7 days",
            "Take 1 tab daily x 7 days. Do not take every day",
            "Take 1 tab daily x 7 days. Avoid taking daily",
            "Take 1 tab daily x 7 days. Not to be taken daily",
            "Take 1 tab every 5 hours x 10 days. NOT DAILY",
            "Take 1 tab 7 days per week for 7 days. NOT DAILY",
            "Take 1 tab BID x 1 week. NOT DAILY",
            "Take 1 tab twice daily on Mondays x 4 weeks. Not BID",
            "Take 1 tablet every 6 hours x 7 days. Do not take every 4-6 hours",
            "Take 1 tablet BID x 7 days. Do not take BID-TID",
            "Take 1 tablet BID-TID x 7 days. Do not take BID",
            "Take 1 tablet 2 to 3 times daily x 7 days. Not BID",
            "Not BID. Take 1 tablet BID/TID x 7 days",
            "Take 1 tablet in the morning and 1 tablet at bedtime x 7 days. Do not take twice daily",
            "Take 1 tablet in the morning and 2 tablets at bedtime x 7 days. Do not take BID",
            "Take 1 tablet in the morning and 2 tablets at bedtime x 7 days. Not at bedtime",
            "Take 1 tablet daily x 7 days. Do not administer daily",
            "Take 1 tab at bedtime x 7 days. Not at bedtime",
            "Take 1 tablet daily x 7 days. Not every 24 hours",
            "Prendre un comprimé par jour pendant 7 jours. Pas chaque jour.",
            "Take 1 tablet daily x 7 days. Pas tous les jours."
    })
    void shouldBlockSaveAndClearFrequency_whenAWarningDeniesTheSchedule(String written) {
        ParsedSig answer = tablets(written);
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.FREQUENCY);
        assertThat(answer.frequencyCode()).isEmpty();
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.suggestionSites()).isZero();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Take 1 tab BID every other day x 14 days. NOT DAILY | 14",
            "Take 1 tablet daily on Mondays for 4 weeks. NOT DAILY | 4",
            "Take 1 tablet twice daily x 7 days. Not once daily | 14",
            "Take 1 tablet in the morning and 1 tablet at bedtime x 7 days. Not once daily | 14",
            "Take 1 tablet in the morning and 2 tablets at bedtime x 7 days. Not once daily | 21",
            "Take 1 tab once daily x 7 days if BP is high. Do not take daily if BP is low | 7",
            "Take 1 tab every 36 hours x 7 days. NOT DAILY | 5",
            "Take 1 tab daily x 7 days. Check BP weekly, not daily | 7",
            "Take 1 tab daily x 7 days. No daily BP checks | 7",
            "Take 1 tab in the morning x 7 days. Not at bedtime | 7",
            "Take 1 tablet once. NOT DAILY | 1",
            "Prendre un comprimé par semaine pendant 4 semaines. Pas tous les jours. | 4"
    })
    void shouldRetainTheCourse_whenTheWarningIsConsistent(String written, int expected) {
        ParsedSig answer = tablets(written);
        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.saveBlocker()).isNull();
    }

    @Test
    void shouldLeaveFrequencyMissing_whenThereIsOnlyAWarning() {
        ParsedSig answer = tablets("Take 1 tablet. NOT DAILY.");
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.NO_FREQUENCY);
        assertThat(answer.saveBlocker()).isNull();
    }

    @Test
    void shouldRetainLaterDoses_whenComparingWrittenCourses() {
        assertThat(SigParser.hasMultipleDosingSteps(null)).isFalse();
        assertThat(SigParser.hasMultipleDosingSteps("1 tab on Mondays x 4 weeks")).isFalse();
        assertThat(SigParser.needsWrittenRegimen("1 tab on Mondays x 4 weeks")).isTrue();
        assertThat(SigParser.needsWrittenRegimen("1 tab daily x 4 weeks")).isFalse();
        assertThat(SigParser.needsWrittenRegimen("1 tab daily then 2 daily")).isTrue();
        assertThat(SigParser.hasMultipleDosingSteps("1 tab daily for 5 days then stop")).isFalse();
        assertThat(SigParser.hasMultipleDosingSteps("1 tab daily for 5 days then half a tab daily")).isTrue();
        assertThat(SigParser.hasMultipleDosingSteps("1 tab daily followed by half a tab daily")).isTrue();
        assertThat(SigParser.hasMultipleDosingSteps("x".repeat(SigText.MAX_LENGTH + 1))).isTrue();
    }

    @Test
    void shouldFillEveryField_forAStandardDirection() {
        ParsedSig answer = tablets("Take 1-2 tabs PO BID prn x 2 weeks");

        assertThat(answer.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(answer.maxDose()).isEqualTo(ExactAmount.of(2));
        assertThat(answer.method()).isEqualTo("Take");
        assertThat(answer.route()).isEqualTo("PO");
        assertThat(answer.frequencyCode()).isEqualTo("BID");
        assertThat(answer.duration()).isEqualTo("2");
        assertThat(answer.durationUnit()).isEqualTo("W");
        assertThat(answer.durationSpecifiedByUser()).isTrue();
        assertThat(answer.prn()).isTrue();
        assertThat(answer.suggestedQuantity()).isEqualTo(56);
        assertThat(answer.noQuantityReason()).isNull();
        assertThat(answer.unreadText()).isEmpty();
        assertThat(answer.clarifications()).isEmpty();
        assertThat(answer.saveBlocker()).isNull();
        assertThat(answer.suggestionSites()).isEqualTo(1);
        assertThat(answer.pairedPlace()).isEmpty();
    }

    /** Every reason has a line here, except for directions that are too long. */
    @ParameterizedTest(name = "{0}: {1}")
    @CsvSource(delimiter = '|', value = {
        "NO_DOSE           | Use as discussed                                 | TABLET | ''     | ''",
        "NO_FREQUENCY      | Take 1 tablet for 7 days                         | TABLET | ''     | ''",
        "NO_LENGTH         | Take 1 tablet BID                                | TABLET | ''     | ''",
        "UNREAD_TEXT       | Take 1 tab 9 BID x 7 days                        | TABLET | ''     | 9",
        "UNREAD_TEXT       | Take 1 tab BID Xyzzy x 7 days                    | TABLET | ''     | Xyzzy",
        "TWO_READINGS      | Take 1 tab BID, 1 tab TID x 7 days               | TABLET | ''     | ''",
        "MAY_CHANGE        | Take 1 tab BID, increase as tolerated x 7 days   | TABLET | ''     | ''",
        "OVER_MAXIMUM      | Take 1 tab BID x 7 days, max 1 tab daily         | TABLET | ''     | ''",
        "MAXIMUM_UNCLEAR   | Take 1 tab BID x 7 days, max 10 mL daily         | TABLET | ''     | ''",
        "LENGTH_UNCLEAR    | Take 1 tab BID x 7 days for 2 weeks              | TABLET | ''     | ''",
        "TOO_SHORT         | Take 1 tab every 2 weeks for 7 days              | TABLET | ''     | ''",
        "DAYS_OFF          | Take 1 tab daily, not on dialysis days, x 7 days | TABLET | ''     | ''",
        "SITES_UNCLEAR     | Take 1 tab in the left eye BID x 7 days          | TABLET | ''     | ''",
        "STRENGTH          | Take 50 mg BID x 7 days                          | TABLET | 30.0mg | ''",
        "DOSE_FORM         | Take 1 puff BID x 7 days                         | TABLET | ''     | ''",
        "DOSE_FORM         | Take 1 tablet BID x 7 days                       | ''     | 250 mg/5 mL | ''",
        "DOSE_FORM         | Take 1 capsule daily x 7 days                    | ''     | 250 mg/5 mL | ''",
        "DOSE_FORM         | Take 1 lozenge daily x 7 days                    | ''     | 250 mg/5 mL | ''",
        "DOSE_FORM         | Apply 1 patch daily x 7 days                     | ''     | 250 mg/5 mL | ''",
        "DOSE_FORM         | Insert 1 suppository daily x 7 days              | ''     | 250 mg/5 mL | ''",
        "DOSE_FORM         | Apply 1 patch daily x 7 days                     | PATCH  | 250 mg/5 mL | ''",
        "DOSE_FORM         | Insert 1 suppository daily x 7 days              | SUPPOSITORY | 250 mg/5 mL | ''",
        "DOSE_FORM         | Take 250 mg daily x 7 days                       | TABLET | 250 mg/5 mL | ''",
        "STRENGTH_UNKNOWN  | Take 100-200 mcg BID x 7 days                    | TABLET | ''     | ''",
        "UNITS_DIFFER      | 1 tab BID x 7 days then 1 puff BID x 7 days      | ''     | ''     | ''",
        "DOSE_IN_UNITS     | Inject 12 units SC QHS x 30 days                 | ''     | ''     | ''",
        "IMPLAUSIBLE       | Take 400 tabs BID x 7 days                       | TABLET | ''     | ''",
        "STEP_INCOMPLETE   | Take 1 tab daily x 7 days then 1 tab BID         | TABLET | ''     | ''",
        "DISPENSED_DIFFERS | Take 1 tab daily x 7 days. Dispense 15 tablets.  | TABLET | ''     | ''"})
    void shouldSayWhy_whenThereIsNoQuantity(NoQuantityReason reason, String directions, String form, String strength,
            String unread) {
        ParsedSig answer = SigParser.parse(directions, new ProductContext(form, strength, "", "", false, ""));

        assertThat(answer.noQuantityReason()).isEqualTo(reason);
        assertThat(answer.unreadText()).isEqualTo(unread);
        assertThat(answer.suggestedQuantity()).isZero();
    }

    @Test
    void shouldNotRead_whatIsTooLong() {
        ParsedSig answer = tablets("Take 1 tab BID x 7 days" + " again".repeat(LONGER_THAN_READ / 6));

        assertThat(answer).isSameAs(ParsedSig.TOO_LONG);
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.TOO_LONG);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", "  ", "\n"})
    void shouldAnswerNothing_whenThereAreNoDirections(String blank) {
        assertThat(tablets(blank)).isSameAs(ParsedSig.EMPTY);
        assertThat(tablets(null)).isSameAs(ParsedSig.EMPTY);
        assertThat(ParsedSig.EMPTY.noQuantityReason()).as("a new card shows no reason").isNull();
    }

    /** What was read stays on the card when something else stands in the way of a quantity. */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID xyzzy x 7 days                 | 1 | 1 | BID | 7D",
        "Take 1 tab BID and as needed x 7 days         | 1 | 1 | BID | 7D",
        "Take 1 tab BID, increase as tolerated x 7 days | 1 | 1 | BID | 7D",
        "Take 1 tab BID, increase to TID if needed x 7 days | 1 | 1 | '' | 7D",
        "Take 1 tab daily x 7 days then 1 tab BID      | 1 | 1 | ''  | 0",
        "Take 1 tab qam and 2 tabs qhs x 7 days        | 0 | 0 | ''  | 7D",
        "Take 2 tabs daily x 3 days then 1 tab daily x 4 days | 2 | 2 | OD | 7D",
        "Take 12 units TID x 7 days                    | 0 | 0 | TID | 7D",
        "Take 1 puff TID x 7 days                      | 0 | 0 | TID | 7D",
        "Take 1 tab BID                                | 1 | 1 | BID | 0D",
        "Take 1 tab BID, 8 tabs                        | 1 | 1 | BID | 0D",
        "Take 1 tab now, then 1 tab BID x 7 days       | 1 | 1 | BID | 8D",
        "Take 2 tabs now, then 1 tab BID x 7 days      | 2 | 2 | ''  | 8D",
        "Take 1 tab prn, max TID x 10 days             | 1 | 1 | TID | 10D",
        "Take 1 tab prn, max 3 doses per week x 4 weeks | 1 | 1 | 3 times weekly | 4W",
        "Take 1 tab prn, max 3 tabs daily x 10 days    | 1 | 1 | ''  | 10D",
        "Take 1 tab weekly                             | 1 | 1 | Q1Week | 0W",
        "Take 1 tab monthly                            | 1 | 1 | Q1Month | 0M",
        "Take 1 tab x 7 days                           | 1 | 1 | ''  | 7D"})
    void shouldKeepWhatWasRead_whateverTheQuantity(String directions, String min, String max, String code,
            String length) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.minDose()).isEqualTo(ExactAmount.parse(min));
        assertThat(answer.maxDose()).isEqualTo(ExactAmount.parse(max));
        assertThat(answer.frequencyCode()).isEqualTo(code);
        assertThat(answer.duration() + answer.durationUnit()).isEqualTo(length);
    }

    /** The multiplier with which the card converts a typed length into a quantity; 0 when it must not. */
    @ParameterizedTest(name = "{0} -> {2} {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID                                    | TABLET              | 1 | ''",
        "Take 1 tab BID x 7 days                           | TABLET              | 1 | ''",
        "1 drop OU BID                                     | ''                  | 2 | eye",
        "2 drops in each ear BID x 7 days                  | OTIC SOLUTION       | 2 | ear",
        "2 sprays in each nostril daily x 30 days          | NASAL SPRAY         | 2 | nostril",
        "1 drop in the left eye BID x 7 days               | OPHTHALMIC SOLUTION | 1 | ''",
        "2 drops total BID OU x 7 days                     | OPHTHALMIC SOLUTION | 1 | ''",
        "2 drops total (1 in each eye) BID x 7 days        | OPHTHALMIC SOLUTION | 2 | eye",
        "1 drop right eye, 2 drops left eye BID x 7 days   | OPHTHALMIC SOLUTION | 0 | ''",
        "Take 1 tab daily x 3 days then 1 tab BID x 3 days | TABLET              | 0 | ''",
        "Take 1 tab qam and 2 tabs qhs x 7 days            | TABLET              | 0 | ''",
        "Take 1 tab BID x 7 days, max 4 tabs daily         | TABLET              | 0 | ''",
        "Take 1 tab BID x 7 days. Dispense 14 tablets      | TABLET              | 0 | ''",
        "Take 1 tab BID, 21 days on 7 days off x 84 days   | TABLET              | 0 | ''",
        "Take 1 tab x 3 doses                              | TABLET              | 0 | ''",
        "Take 1 tab once                                   | TABLET              | 0 | ''",
        "Take 1 tab BID xyzzy x 7 days                     | TABLET              | 0 | ''"})
    void shouldOfferAMultiplier_onlyWhenDoseAndFrequencySayAll(String directions, String form, int sites,
            String place) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(answer.suggestionSites()).isEqualTo(sites);
        assertThat(answer.pairedPlace()).isEqualTo(place);
    }

    @Test
    void shouldDistinguishAComplaintFromABrandOrBodyPart_beforeAnEyeDose() {
        assertThat(ComplaintWords.isComplaintInName("redness")).isTrue();
        assertThat(ComplaintWords.isComplaintInName("conjunctivitis")).isTrue();
        assertThat(ComplaintWords.isComplaintInName("eye")).isFalse();
        assertThat(ComplaintWords.isComplaintInName("dacudoses")).isFalse();
        assertThat(ComplaintWords.isComplaintInName("tobramycin")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop BID x 7 days in the left eye and the right",
        "1 drop in the right eye and left BID x 7 days",
        "Instiller une goutte 2 fois par jour pendant 7 jours dans l’œil gauche et le droit",
        "1 goutte dans l'oeil droit et le gauche matin et soir pendant 7 jours",
        "1 gtt L & R eyes BID x 7j",
        "1 gtt L. & R. eyes BID x 7j",
        "1 gtt R. & L. eyes BID x 7j",
        "1 drop Lt. and Rt. eyes BID x 7 days",
        "5 mg/2 mL OU 1 goutte BID x 7 jours",
        "1 gtt R & L eyes BID x 7j"
    })
    void shouldCountBothEyes_whenSidesShareAnOrgan(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.suggestedQuantity()).isEqualTo(28);
        assertThat(answer.route()).isEqualTo("OU");
        assertThat(answer.suggestionSites()).isEqualTo(2);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop OU BID (2 drops in each eye every 12 hours) x 7 days",
        "1 drop OU BID (2 drops OU QAM and 2 drops OU QHS) x 7 days",
        "2 drops split between both eyes BID (2 drops in each eye BID) x 7 days",
        "2 drops in each eye BID (2 drops split between both eyes BID) x 7 days",
        "2 drops total BID (2 drops in each eye) x 7 days",
        "2 drops split between both eyes BID. 2 drops in each eye BID x 7 days",
        "2 drops in each eye BID. 2 drops split between both eyes BID x 7 days"
    })
    void shouldBlockSaving_whenRestatedEyeDosesDisagreeOnTheAmountForBothEyes(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
        assertThat(answer.saveBlocker()).isIn(SigClarification.ALLOCATION, SigClarification.SEPARATE_EYES);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop OU BID (1 drop in each eye every 12 hours) x 7 days",
        "1 drop OU BID (1 drop OU QAM and 1 drop OU QHS) x 7 days",
        "2 drops split between both eyes BID (1 drop in each eye BID) x 7 days",
        "1 drop in each eye BID (2 drops split between both eyes BID) x 7 days",
        "1 drop in each eye BID (total 4 drops daily) x 7 days",
        "2 drops BID (2 drops split between both eyes BID) x 7 days"
    })
    void shouldCountTheDoseOnce_whenRestatedEyeDosesAgreeOnTheAmountForBothEyes(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.suggestedQuantity()).isEqualTo(28);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1 gtt L. or R. eyes BID x 7 days", "1 gtt L. or R. eyes BID x 7j"})
    void shouldNotTreatAnAlternativeAsBothEyes_whenTheSideAbbreviationsEndWithPeriods(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
        assertThat(answer.route()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop OD QAM and OS QHS x 7 days",
        "1 drop OD QAM, OS QAM and QHS x 7 days",
        "1 drop in the right eye in the morning and in the left eye in the evening for 7 days",
        "Instiller 1 goutte dans l'œil droit le matin et dans l'œil gauche le soir pendant 7 jours",
        "1 drop in left eye every day and right eye every other day for 2 weeks"
    })
    void shouldAskForSeparateEyeDoses_whenOneAmountHasDifferentSchedulesBySide(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.route()).isEmpty();
        assertThat(answer.frequencyCode()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop OS and OD x 7 days",
        "1 drop OS/OD x 7 days",
        "1 drop OS or OD x 7 days",
        "Instiller 1 goutte dans l’œil gauche et OD x 7 jours"
    })
    void shouldAskAboutOd_whenItEndsAnEyeListWithoutASchedule(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.OD);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.route()).isEmpty();
        assertThat(answer.frequencyCode()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 drop OS OD x 7 days                                          | OS | OD  | 7",
        "1 drop OS and OD BID x 7 days                                  | OU | BID | 28",
        "1 drop OD BID and OS BID x 7 days                              | OU | BID | 28",
        "Instiller 1 goutte dans l’œil gauche et OD BID x 7 jours       | OU | BID | 28",
        "1 drop OD QAM and 1 drop OS QHS x 7 days                       | OU | ''  | 14"
    })
    void shouldKeepExplicitEyeSchedules_whenTheSitesAreClear(String directions, String route, String frequency,
            int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.saveBlocker()).isNull();
        assertThat(answer.route()).isEqualTo(route);
        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 drop BID x 7 days in the left eye or the right",
        "1 goutte BID x 7 jours dans l'œil droit ou le gauche",
        "dans l'œil gauche ou droit 1 goutte matin et soir pendant 1 semaine",
        "instiller dans l'œil droit ou dans gauche 1 goutte matin et soir pendant 1 semaine"
    })
    void shouldWithholdQuantity_whenTheOtherEyeIsAnAlternative(String directions) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.route()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 gtt in L eye BID x 7j                                      | OS | 14",
        "1 goutte dans l oeil droit BID pendant 7 jours                | OD | 14",
        "1 drop BID x 7 days in the right eye then left eye for 3 days | OD | 20",
        "1 drop BID x 7 days in the left eye and right away            | OS | 14"
    })
    void shouldKeepTheOpeningEye_whenThereIsNoSharedDose(String directions, String route, int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.route()).isEqualTo(route);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 drop in right eye now then 1 drop in left eye QID for 7 days | OD | ''  | 29",
        "1 drop OU now then 1 drop OS BID x 7 days                      | OU | ''  | 16",
        "1 drop right eye now then 1 drop right eye BID and 1 drop left eye BID x 7 days | OD | '' | 29",
        "2 drops total OU now then 2 drops OU BID x 7 days              | OU | ''  | 58",
        "2 drops OU now then 2 drops total OU BID x 7 days              | OU | ''  | 32",
        "1 drop in left eye now then 1 drop OS BID x 7 days             | OS | BID | 15",
        "1 drop OU now then 1 drop in each eye BID x 7 days             | OU | BID | 30",
        "1 drop OU now then 1 drop right eye BID and 1 drop left eye BID x 7 days | OU | BID | 30",
        "2 drops total OU now then 2 drops total OU BID x 7 days        | OU | BID | 30"
    })
    void shouldUseTheLaterFrequency_onlyForTheSameOpeningDoseAndSites(String directions, String route,
            String frequency, int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));
        assertThat(answer.route()).isEqualTo(route);
        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Tobramycin in each eye 1 drop BID x 7 days",
        "Tobramycin in each eye - instill 1 drop BID x 7 days",
        "Tobramycin in each eye. 1 drop BID x 7 days",
        "Tobramycin for both eyes 1 drop BID x 7 days",
        "tobramycine pour chaque œil 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans chaque œil — 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et le droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et dans le droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche, et l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'oeil droit et dans l'oeil gauche une goutte matin et soir pendant 7 jours",
        "Tobramycin in both eyes 1 drop BID x 7 days",
        "Tobramycin 1 drop in both eyes BID x 7 days",
        "Tobramycin in both eyes: instill 1 drop BID x 7 days",
        "Tobramycin in both eyes, instil 1 drop BID x 7 days",
        "Tobramycin in both eyes place 1 drop BID x 7 days",
        "Tobramycin for use in both eyes 1 drop BID x 7 days",
        "Tobramycin right eye and left eye 1 drop BID x 7 days",
        "Tobramycin right eye + left eye 1 drop BID x 7 days",
        "tobramycine dans chaque œil 1 goutte matin et soir pendant 1 semaine",
        "tobramycine 1 goutte dans chaque œil matin et soir pendant 1 semaine",
        "tobramycine dans les deux yeux 1 goutte matin et soir pendant 1 semaine",
        "dacudoses en collyre dans chaque œil 1 goutte matin et soir pendant 1 semaine",
        "dacudoses en collyre dans chaque œil 1 application matin et soir pendant 1 semaine"
    })
    void shouldCountBothEyes_whenTheProductNamePrecedesTheDoseAndSite(String directions) {
        for (ProductContext product : List.of(ProductContext.EMPTY, ProductContext.ofForm(EYE_DROPS))) {
            ParsedSig answer = SigParser.parse(directions, product);

            assertThat(answer.suggestedQuantity()).isEqualTo(28);
            assertThat(answer.route()).isEqualTo("OU");
            assertThat(answer.suggestionSites()).isEqualTo(2);
            assertThat(answer.pairedPlace()).isEqualTo("eye");
            assertThat(answer.saveBlocker()).isNull();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "tobramycine dans l'œil gauche 1 goutte matin et soir pendant 1 semaine    | OS | 14",
        "tobramycine dans l'oeil droit 2 gouttes matin et soir pendant 7 jours    | OD | 28",
        "tobramycine dans l'œil gauche instiller 1 goutte matin et soir pendant 7 jours | OS | 14",
        "Tobramycin in the left eye 1 drop BID x 7 days                          | OS | 14",
        "Tobramycin in both eyes 2 drops total BID x 7 days                      | OU | 28",
        "Tobramycin for redness in both eyes 1 drop in the right eye BID x 7 days | OD | 14",
        "Tobramycin right eye and irritation 1 drop in the left eye BID x 7 days | OS | 14",
        "Tobramycin conjunctivitis in both eyes 1 drop in the right eye BID x 7 days | OD | 14",
        "Tobramycin not in both eyes. Instill 1 drop in the left eye BID x 7 days | OS | 14",
        "Tobramycin in both eyes. 1 drop in the right eye BID x 7 days           | OD | 14"})
    void shouldCountOnce_whenTheDoseIsUnilateralOrShared(String directions, String route, int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.route()).isEqualTo(route);
        assertThat(answer.suggestionSites()).isEqualTo(1);
        assertThat(answer.pairedPlace()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Tobramycin except in the right eye 1 drop BID x 7 days",
        "Tobramycin no application in both eyes 1 drop BID x 7 days",
        "Tobramycin discontinue in both eyes 1 drop BID x 7 days",
        "Tobramycin contraindicated for use in both eyes 1 drop BID x 7 days",
        "Tobramycin contra-indicated in both eyes 1 drop BID x 7 days",
        "Tobramycin right eye and right ear 1 drop BID x 7 days",
        "Tobramycin right ear and both eyes 1 drop BID x 7 days",
        "Tobramycin right ear or left eye 1 drop BID x 7 days",
        "Tobramycin hold in both eyes 1 drop BID x 7 days",
        "Tobramycin once daily in both eyes 1 drop BID x 7 days",
        "Tobramycin right eye or both eyes 1 drop BID x 7 days",
        "Tobramycin OU or OS 1 drop BID x 7 days",
        "Tobramycin right eye or left eye 1 drop BID x 7 days",
        "tobramycine dans l'œil gauche ou l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil droit ou les deux yeux 1 goutte matin et soir pendant 1 semaine",
        "tobramycine éviter de mettre dans les deux yeux 1 goutte matin et soir pendant 1 semaine"
    })
    void shouldWithholdTheEyeCount_whenTheLeadingSiteIsExcludedOrUncertain(String text) {
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isNotNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Eye L.T. 1 drop TID x 7 days",
        "tobramycine dans l'œil gauche ou droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche ou dans le droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et/ou l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et / l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche / l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche puis l'œil droit 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche et l'oreille droite 1 goutte matin et soir pendant 1 semaine",
        "tobramycine dans l'œil gauche 1 goutte dans l'œil droit matin et soir pendant 1 semaine",
        "dans l'œil gauche 1 goutte matin et soir pendant 1 semaine ne pas administrer"
    })
    void shouldWithholdQuantity_whenTheEyeSiteOrInstructionIsUnclear(String directions) {
        for (ProductContext product : List.of(ProductContext.EMPTY, ProductContext.ofForm(EYE_DROPS))) {
            ParsedSig answer = SigParser.parse(directions, product);

            assertThat(answer.suggestedQuantityText()).isEmpty();
            assertThat(answer.noQuantityReason()).isNotNull();
        }
    }

    @Test
    void shouldWithholdAnOphthalmicQuantity_whenBothNamedSitesAreEars() {
        String text = "Tobramycin right ear and left ear 1 drop BID x 7 days";
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm(EYE_DROPS));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isNotNull();
    }

    @Test
    void shouldKeepTheUpperBound_whenAsNeededPrecedesTheEyeSite() {
        String text = "Tobramycin as needed in both eyes 1 drop BID x 7 days";
        ParsedSig answer = SigParser.parse(text, ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isEqualTo(28);
        assertThat(answer.prn()).isTrue();
        assertThat(answer.atMost()).isTrue();
    }

    @Test
    void shouldRequireClarification_whenTheLeadingSiteConflictsWithALaterWarning() {
        ParsedSig answer = SigParser.parse("Tobramycin in both eyes 1 drop BID x 7 days not in the left eye",
                ProductContext.EMPTY);

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ORAL SOLUTION", "NASAL DROPS", "OTIC SOLUTION", "TABLET"})
    void shouldWithholdEyeDosesInEitherWordOrder_whenTheFormIsIncompatible(String form) {
        for (String text : List.of("Tobramycin in both eyes 1 drop BID x 7 days",
                "Tobramycin 1 drop in both eyes BID x 7 days", "Tobramycin in both eyes 1 application BID x 7 days")) {
            ParsedSig answer = SigParser.parse(text, ProductContext.ofForm(form));

            assertThat(answer.suggestedQuantity()).isZero();
            assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
            assertThat(answer.suggestionSites()).isZero();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 spray OU BID x 7 days              | NASAL SPRAY",
        "1 puff into both eyes BID x 7 days   | INHALER",
        "1 drop each ear BID x 7 days         | ORAL SOLUTION",
        "1 spray in each ear BID x 7 days     | NASAL SPRAY"
    })
    void shouldWithholdTheSiteMultiplier_whenTheProductExcludesEyesAndEars(String text, String form) {
        ParsedSig answer = SigParser.parse(text, ProductContext.ofForm(form));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.route()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
    }

    /** Questions the prescriber has to answer. For eye products contradictions and two-reading directions block saving. */
    @ParameterizedTest(name = "{0} -> {1}, saving blocked: {2}")
    @CsvSource(delimiter = '|', value = {
        "1 drop OD x 7 days                                  | OD              | true",
        "1 drop OS BID TID x 7 days                          | FREQUENCY       | true",
        "1 drop OU BID, then 1 drop OU daily x 7 days        | TAPER           | true",
        "1 drop OS q2h while awake x 7 days                  | ''              | false",
        "1 drop OU BID x 7 days, then 1 drop OU daily        | ''              | false",
        "1 drop OU BID x 7 days (20 drops)                   | COURSE          | true",
        "2-1 drops OU BID x 7 days                           | REVERSED_BOUNDS | true",
        "1 drop OU BID x 7 days                              | ''              | false",
        "1 drop OU BID xyzzy x 7 days                        | ''              | false",
        "1 drop OU BID and as needed x 7 days                | ''              | false",
        "1 drop OU BID x 7 days. Use an extra drop if needed | ''              | false",
        "1 drop OU BID, may repeat in 5 minutes, x 7 days    | ''              | false"})
    void shouldAskBeforeSaving_whenAnEyeDirectionIsUnclear(String directions, String question, boolean blocked) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(EYE_DROPS));

        assertThat(answer.clarifications()).extracting(SigClarification::name)
                .containsExactlyElementsOf(question.isEmpty() ? List.of() : List.of(question));
        assertThat(answer.saveBlocker() != null).isEqualTo(blocked);
    }

    @ParameterizedTest(name = "{0} -> {1}, saving blocked: {2}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab daily x 30 days. Dispense 15 tablets. | DISPENSING      | true",
        "Take 2-1 tabs BID x 7 days                       | REVERSED_BOUNDS | true",
        "Take 1 tab BID, increase as tolerated x 7 days   | ''              | false",
        "Take 1 tab BID x 7 days then 1 tab daily         | ''              | false"})
    void shouldBlockTabletSave_onlyWhenContradictionPresent(String directions, String question, boolean blocked) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.clarifications()).extracting(SigClarification::name)
                .containsExactlyElementsOf(question.isEmpty() ? List.of() : List.of(question));
        assertThat(answer.saveBlocker() != null).isEqualTo(blocked);
    }

    /** The same direction for other products: the unit of the dose must be a unit of the product. */
    @ParameterizedTest(name = "{0}, {1} {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 500 mg BID x 7 days    | TABLET     | 500.0mg       | 14",
        "Take 500 mg BID x 7 days    | TABLET     | 250.0mg       | 28",
        "Take 500 mg BID x 7 days    | TABLET     | 1000 mg       | 7",
        "Take 500 mg BID x 7 days    | TABLET     | 300.0mg       | 0",
        "Take 500 mg BID x 7 days    | TABLET     | ''            | 0",
        "Take 500 mg BID x 7 days    | SUSPENSION | 250.0mg/5.0ml | 140",
        "Take 500 mg BID x 7 days    | SUSPENSION | ''            | 0",
        "Take 10 mL BID x 7 days     | SUSPENSION | 250.0mg/5.0ml | 140",
        "Take 10 mL BID x 7 days     | TABLET     | 250.0mg       | 0",
        "Take 1 tab BID x 7 days     | CREAM      | ''            | 0",
        "Take 1000 IU daily x 7 days | TABLET     | 25 mcg        | 0",
        "Take 1000 IU daily x 7 days | TABLET     | 1000 IU       | 7",
        "Take 1000 IU daily x 7 days | TABLET     | 1000 IU/25 mcg | 7",
        "Take 25 mcg daily x 7 days  | TABLET     | 0.025 mg      | 7",
        "Take 1000 IU (2 tabs) daily x 7 days | TABLET | 500 IU    | 14",
        "Take 1000 IU (2 tabs) daily x 7 days | TABLET | ''        | 14",
        "50 units (0.5 mL) SC QHS x 30 days   | SOLUTION | 100 units/mL | 15"})
    void shouldAnswerForTheProduct_forTheSameDirection(String directions, String form, String strength, int quantity) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "Vitamin D");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** An IU has no universal weight. A name alone cannot establish a conversion, even for vitamin D. */
    @ParameterizedTest(name = "{0}, {1} {2} {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 1000 IU daily x 7 days          | TABLET  | 25 mcg        | ''",
        "Take 1000 IU daily x 7 days          | TABLET  | 25 mcg        | Levothyroxine",
        "Take 1000 IU daily x 7 days          | TABLET  | 0.025 mg      | Levothyroxine",
        "Take 1000 units daily x 7 days       | CAPSULE | 25 mcg        | Vitamin D",
        "Take 1000 IU daily x 7 days          | TABLET  | ''            | Levothyroxine 25 mcg",
        "Take 1000 IU daily x 7 days          | TABLET  | 500 mg/25 mcg | ''",
        "Take 25 mcg daily x 7 days           | TABLET  | 1000 IU       | ''",
        "Take 1000 IU (2 tabs) daily x 7 days | TABLET  | 25 mcg        | ''",
        "Take 2 tabs (1000 IU) daily x 7 days | TABLET  | 25 mcg        | ''",
        "Take 1000 IU daily x 7 days. Dispense 7 tablets | TABLET | 25 mcg | ''",
        "Take 2 tabs (25 mcg) daily x 7 days  | TABLET  | 1000 IU       | ''"})
    void shouldWithholdDoseQuantityAndInverse_whenActivityAndMassCannotBeCompared(
            String directions, String form, String strength, String name) {
        ParsedSig answer = SigParser.parse(directions, new ProductContext(form, strength, "", "", false, name));

        assertThat(answer.minDose()).isEqualTo(ExactAmount.ZERO);
        assertThat(answer.maxDose()).isEqualTo(ExactAmount.ZERO);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.frequencyCode()).isEqualTo("OD");
        assertThat(answer.duration()).isEqualTo("7");
        assertThat(answer.saveBlocker()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Take 2 tablets daily as needed for 10 days, max 1 tablet per day. Dispense 20 tablets",
        "Take 2 tablets daily as needed, max 1 tablet daily. Dispense 20 tablets",
        "Take 2 tabs q6h PRN x 5 days max 500 mg/day. Dispense 40 tablets",
        "Take 1-2 tablets every 5 hours as needed for 5 days, max 9 tablets per 24 hours",
        "Take 1-2 tablets every 7 hours as needed for 7 days, max 7 tablets per 24 hours",
        "Take 1-2 tablets every 7 hours PRN for 7 days max 7 tablets daily, dispense 48 tablets"
    })
    void shouldWithholdAnUnachievablePrnTotal_evenWithAnExplicitDispenseCount(String text) {
        ProductContext product = new ProductContext("TABLET", "500 mg", "", "", false, "");
        ParsedSig answer = SigParser.parse(text, product);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1-2 tablets q5h PRN for 5 days max 8 tablets daily              | 40",
        "Take 2 tablets q5h PRN for 5 days max 9 tablets daily                | 40",
        "Take 1-2 tablets q5h PRN for 1 day max 9 tablets daily               | 9",
        "Take 1 tablet q4h PRN for 10 days max 4 tabs/day. Dispense 40 tabs   | 40",
        "Take 1-2 tabs q4-6h prn severe pain, max 8/24 hrs Disp: 20 tabs      | 20"
    })
    void shouldKeepAchievablePrnTotals_whenTheMaximumAllowsTheDose(String text, int expected) {
        assertThat(tablets(text).suggestedQuantity()).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Take 1 tab SL q5min x 3 doses max 2 tabs/day",
        "Take 1 tablet every 60 minutes x 4 doses max 3 tablets daily",
        "Take 1 tablet every 30 minutes x 2 hours max 3 tablets daily",
        "Take 1 tablet every 15 minutes x 4 doses max 3 tablets total",
        "Take 1 tablet every 30 minutes PRN x 4 doses max 3 tablets daily dispense 4 tablets"
    })
    void shouldCheckFiniteMinuteSchedulesAgainstTheMaximum(String text) {
        ParsedSig answer = tablets(text);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isIn(NoQuantityReason.OVER_MAXIMUM, NoQuantityReason.MAXIMUM_UNCLEAR);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab SL q5min x 3 doses max 3 tabs/day                         | 3",
        "Take 1 tablet every 60 minutes x 4 doses max 4 tablets daily         | 4",
        "Take 1 tablet every 30 minutes x 2 hours max 4 tablets daily         | 4",
        "Take 1 tablet every 15 minutes x 4 doses max 4 tablets total         | 4"
    })
    void shouldKeepTheCount_whenMinuteDosesExactlyMeetTheMaximum(String text, int expected) {
        assertThat(tablets(text).suggestedQuantity()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Inject 1 ampoule (4 mg) IV q6h PRN x 3 days max 8 mg/day       | SOLUTION | 4 mg/2 mL | 6   | ''",
        "Inject 1 ampoule (4 mg) IV q6h PRN x 3 days max 2 ampoules/day | SOLUTION | 4 mg/2 mL | 6   | ''",
        "Inject 2 mL IV q6h PRN x 3 days max 8 mg/day                   | SOLUTION | 4 mg/2 mL | 12  | mL",
        "Apply 1 pump (0.5 g) twice daily PRN x 7 days max 1 pump/day   | GEL      | ''        | 3.5 | g",
        "Apply 1 pump (0.5 g) twice daily PRN x 7 days max 0.5 g/day    | GEL      | ''        | 3.5 | g",
        "Apply 2 pumps (1 g) twice daily PRN x 7 days max 1 g/day       | GEL      | ''        | 7   | g",
        "Apply 1 pump (2 g) twice daily PRN x 7 days max 1 pump/day     | GEL      | ''        | 14  | g"
    })
    void shouldCompareTheCapInItsWrittenUnitAndDispenseInProductUnits(String text, String form, String strength,
                                                                      String quantity, String unit) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");
        ParsedSig answer = SigParser.parse(text, product);

        assertThat(answer.suggestedQuantityText()).isEqualTo(quantity);
        assertThat(answer.quantityUnit()).isEqualTo(unit);
        assertThat(answer.atMost()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "then repeat in left eye", "then repeat in the other eye", "then repeat for left eye",
        "then repeat on the other side", "then repeat OS", "then repeat in both eyes"
    })
    void shouldWithholdWhenARepeatNamesAnotherSite(String second) {
        ParsedSig answer = SigParser.parse("1 drop into right eye BID x 7 days " + second,
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.route()).isEmpty();
        assertThat(answer.suggestionSites()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.SITES_UNCLEAR);
    }

    @ParameterizedTest
    @ValueSource(strings = {"repeat x 3", "do not repeat in left eye", "then repeat BW"})
    void shouldKeepTheSingleSiteForRefillsNegationsAndMonitoring(String note) {
        ParsedSig answer = SigParser.parse("1 drop into right eye BID x 7 days " + note,
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(answer.suggestedQuantity()).isEqualTo(14);
        assertThat(answer.route()).isEqualTo("OD");
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "then hold for 7 days then take 1 tab daily for 21 days",
        "then hold x 7 days, repeat x 2",
        "then stop for 7 days then take 1 tab daily for 21 days",
        "then 7 days off then take 1 tab daily for 21 days"
    })
    void shouldWithholdDurationAndQuantity_whenAPauseBetweenStepsIsNotAccountedFor(String pause) {
        ParsedSig answer = tablets("Take 1 tab daily for 21 days " + pause);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.duration()).isEqualTo("0");
        assertThat(answer.noQuantityReason()).isIn(NoQuantityReason.LENGTH_UNCLEAR, NoQuantityReason.DAYS_OFF);
    }

    @Test
    void shouldWithholdWhenABareMaximumCouldReferToPumpsOrGrams() {
        ParsedSig answer = SigParser.parse("Apply 1 pump (0.5 g) twice daily PRN x 7 days max 1 per day",
                ProductContext.ofForm("GEL"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "1 tablet q6h PRN x 7 days max 10 tablets per course                            | 10",
        "2 tablets q6h PRN x 7 days max 11 tablets per course                           | 10",
        "1 tablet q6h PRN x 7 days max 10 tablets per course, max 1 tablet per day      | 7",
        "1 tablet q6h PRN x 7 days max 1 tablet per day, max 10 tablets per course      | 7"
    })
    void shouldCapAnExplicitCourseLimitInWholeDoses(String text, int expected) {
        ParsedSig answer = tablets(text);
        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.atMost()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "1 tablet q6h PRN x 7 days max 10 tablets",
        "1 tablet q6h x 7 days max 10 tablets per course",
        "1 tablet q6h PRN x 7 days max 1 tablet per course x 2 cycles"
    })
    void shouldNotInferACourseWindowOrReduceARequiredDose(String text) {
        assertThat(tablets(text).suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldRejectExcessPumps_evenWhenTheEquivalentWeightIsSmaller() {
        ParsedSig answer = SigParser.parse("Apply 1 pump (0.5 g) twice daily x 7 days max 1 pump per day",
                ProductContext.ofForm("GEL"));

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Instill 1 drop in right eye PRN x 7 days max 3 mg per day     | OPHTHALMIC SOLUTION | 1 mg/mL",
        "Inject 1 ampoule IV q6h PRN x 3 days max 8 mg/day              | SOLUTION            | 4 mg/mL"
    })
    void shouldNotAssumeOneMillilitrePerCount(String text, String form, String strength) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");
        assertThat(SigParser.parse(text, product).suggestedQuantityText()).isEmpty();
    }

    @Test
    void shouldWithholdQuantity_whenAMaximumInUnitsCannotBeComparedToMass() {
        ProductContext tablet = new ProductContext("TABLET", "25 mcg", "", "", false, "");
        ParsedSig answer = SigParser.parse("Take 1 tab daily x 7 days, max 1000 IU daily", tablet);

        assertThat(answer.maxDose()).isEqualTo(ExactAmount.ONE);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(answer.suggestionSites()).isZero();
    }

    /** A number without a unit counts tablets, unless it may as well be an amount of the drug. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Take 2 daily x 30 days         | 5mg       | 60",
        "Take 1/2 daily x 30 days       | 0.5mg     | 15",
        "Take 1 1/2 daily x 30 days     | 3mg       | 45",
        "Take half daily x 30 days      | 0.5mg     | 15",
        "Take 0.5 daily x 30 days       | 25mg      | 15",
        "Take 0.5 daily x 30 days       | ''        | 15",
        "Take 0.5 tab daily x 30 days   | 0.5mg     | 15",
        "Take 0.5 daily x 30 days       | 0.5mg     | 0",
        "Take 0.25 daily x 30 days      | 0.5mg     | 0",
        "Take 2.5 daily x 30 days       | 5mg       | 0",
        "Take 0.125 daily x 30 days     | 0.125mg   | 0",
        "Take 0.1 daily x 30 days       | 100mcg    | 0",
        "Take 12.5 daily x 30 days      | 25mg      | 0",
        "Take 0.5-1 daily x 30 days     | 0.5mg     | 0",
        "Take 1/5 daily x 28 days       | 1mg 5mcg  | 0",
        "Take 1/5 tab daily x 30 days   | 5mg       | 6",
        "Take 10 daily x 30 days        | 20mg      | 0",
        "Take 10 daily x 30 days        | 10mg      | 0",
        "Take 10 daily x 30 days        | 1mg       | 300",
        "Take 5 BID x 30 days           | ''        | 0",
        "Take 12 daily x 30 days        | 3mg       | 0",
        "Take 8 weekly x 4 weeks        | 2.5mg     | 32",
        "Take 6 daily x 7 days          | ''        | 42"})
    void shouldNotCountANumber_thatMayBeAnAmountOfDrug(String directions, String strength, int quantity) {
        ProductContext product = new ProductContext("TABLET", strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** An amount of drug or a count in brackets says what a bare number means. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Take 2 (500 mg) BID x 7 days                | 250mg       | 28",
        "Take two (500 mg total) BID x 7 days        | 250mg       | 28",
        "Take 2 (250 mg each) BID x 7 days           | 250mg       | 28",
        "Take 5 (50 mg) daily x 30 days              | 10mg        | 150",
        "Take 1.5 (7.5 mg) daily x 7 days            | 5mg         | 11",
        "Take 1 (one tablet) BID x 7 days            | 250mg       | 14",
        "Take 1 (875/125 mg) BID x 7 days            | 875mg 125mg | 14",
        "Take 2 (500 mg) on day 1 then 1 (250 mg) daily x 4 days | 250mg | 6",
        "Take 2 (500 mg) BID x 7 days                | 100mg       | 0",
        "Take 1 (500 mg) BID x 7 days                | 250mg       | 0",
        "Take 1 (two tablets) BID x 7 days           | 250mg       | 0"})
    void shouldBelieveANumber_whenTheBracketAgrees(String directions, String strength, int quantity) {
        ProductContext product = new ProductContext("TABLET", strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** A time without a dose of its own is a second dose only when {@code and} says so. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab AM, PM x 30 days                                    | 60",
        "Every morning 1 tab and at bedtime x 30 days                   | 60",
        "AM 1 tab, PM x 30 days                                         | 0",
        "qam 1 tab, qhs x 30 days                                       | 0",
        "Take 1 tab weekly in the morning, same day each week x 4 weeks | 4",
        "Take 1 tab every 4 weeks, same day each month x 12 weeks       | 3",
        "Take 1 tab weekly, same date each month x 12 weeks             | 0",
        "Take 1-2 tabs BID depending on pain x 10 days                  | 40",
        "Take 1-2 tabs BID depending on weight x 10 days                | 0"})
    void shouldNotCount_whenTheTimesLeaveADoubt(String directions, int quantity) {
        assertThat(SigParser.parse(directions, ProductContext.ofForm("TABLET")).suggestedQuantity())
                .isEqualTo(quantity);
    }

    /** Both amounts of a combination have to be those of the product, in any order. */
    @ParameterizedTest(name = "{0}, {1} {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab 50/1000 mg BID x 7 days   | TABLET  | 1000mg 50mg  | 14",
        "Take 1 tab 50/1000 BID x 7 days      | TABLET  | 50mg 1000mg  | 14",
        "Take 1 tab 50/500 mg BID x 7 days    | TABLET  | 1000mg 50mg  | 0",
        "Take 1 tab 50/500 BID x 7 days       | TABLET  | 50mg 1000mg  | 0",
        "Take 50/500 mg 1 tab BID x 7 days    | TABLET  | 50mg 1000mg  | 0",
        "5/325, 1-2 tabs q6h x 3 days         | TABLET  | 5mg 325mg    | 24",
        "10/325, 1-2 tabs q6h x 3 days        | TABLET  | 5mg 325mg    | 0",
        "2 puffs (250/25) BID x 30 days       | AEROSOL | 250mcg 25mcg | 120",
        "2 puffs (125/25) BID x 30 days       | AEROSOL | 250mcg 25mcg | 0",
        "Take 1 tab BID, BP goal 100/60, x 7 days | TABLET | 100mg 25mg | 14"})
    void shouldCompareBothStrengths_ofACombination(String directions, String form, String strength, int quantity) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** {@code /day divided BID} says that the amount is for the whole day. Without {@code /day} nobody knows. */
    @ParameterizedTest(name = "{0}, {1} {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "300 mg/day divided BID x 10 days                   | TABLET     | 150mg         | 20",
        "300 mg/day divided BID x 10 days                   | TABLET     | 300mg         | 10",
        "300 mg/day divided BID x 10 days                   | CAPSULE    | 300mg         | 0",
        "300 mg/day divided q12h x 10 days                  | SUSPENSION | 125 mg / 5 mL | 120",
        "300 mg/day in 3 divided doses x 10 days            | TABLET     | 100mg         | 30",
        "80 mg/kg/day (400 mg/day) divided BID x 10 days    | SUSPENSION | 200 mg / 5 mL | 100",
        "4 tabs daily divided morning and bedtime x 7 days  | TABLET     | ''            | 28",
        "3 tabs daily divided am, noon and hs x 7 days      | TABLET     | ''            | 21",
        "3 tabs daily divided BID x 7 days                  | TABLET     | ''            | 21",
        "300 mg divided BID x 10 days                       | TABLET     | 150mg         | 0",
        "300 mg BID divided x 10 days                       | TABLET     | 100mg         | 0"})
    void shouldShareOutTheAmountOfADay_amongItsDoses(String directions, String form, String strength, int quantity) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** A vial or a pen holds the whole volume of the strength; one written per millilitre says nothing about it. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "1 ampoule (300 mg) BID x 28 days                   | 300 mg / 5 mL  | 56",
        "1 nebule (5 mg) QID x 7 days                       | 2 mg / 1 mL    | 28",
        "1 nebule (5 mg) QID x 7 days                       | 2mg            | 28",
        "1 nebule (5 mg) QID x 7 days                       | 2.5 mg / 2.5 mL | 0",
        "2 pens (80 mg) SC every 2 weeks x 12 weeks         | 40 mg / 0.4 mL | 12",
        "2 pens (40 mg each) SC every 2 weeks x 12 weeks    | 40 mg / 0.4 mL | 12",
        "1 pen (80 mg) SC every 2 weeks x 12 weeks          | 40 mg / 0.4 mL | 0",
        "40 mg (1 pen) SC every 2 weeks x 12 weeks          | 40 mg / 0.4 mL | 6"})
    void shouldCountVialsAndPens_unlessTheirContentsDiffer(String directions, String strength, int quantity) {
        ProductContext product = new ProductContext("SOLUTION", strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest(name = "{0} with {1}")
    @CsvSource(delimiter = '|', value = {
        "1 vial (1000/500 mg)    | 1000 mg/10 mL",
        "1 vial (1000 mg/500 mg) | 1000 mg/10 mL",
        "1 vial (1 g/500 mg)     | 1000 mg/10 mL",
        "1 vial (1000/500 mg)    | 1000 mg/250 mg/10 mL",
        "1 vial (1000/1000 mg)   | 1000 mg/500 mg/10 mL",
        "10 mL (1000/500 mg)     | 1000 mg/10 mL"})
    void shouldWithholdQuantity_whenAnInjectionNamesAnAbsentIngredient(String dose, String strength) {
        ProductContext product = new ProductContext("SOLUTION FOR INJECTION", strength, "", "", false, "");
        ParsedSig answer = SigParser.parse("Inject " + dose + " IV q6h x 7 days", product);

        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);
    }

    @ParameterizedTest(name = "{0} with {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "1 vial (1000/500 mg)  | 1 g/500 mg/10 mL       | 28",
        "1 vial (1000/500 mg)  | 500 mg/1000 mg/10 mL   | 28",
        "1 vial (1 g/500 mg)   | 500 mg/1000 mg/10 mL   | 28",
        "1 vial (500 mg/1 g)   | 1000 mg/500 mg/10 mL   | 28",
        "1 vial (1000/1000 mg) | 1000 mg/1000 mg/10 mL  | 28",
        "10 mL (1000/500 mg)   | 500 mg/1000 mg/10 mL   | 280"})
    void shouldCountBothIngredients_inEitherOrderAndEquivalentMassUnits(String dose, String strength, int quantity) {
        ProductContext product = new ProductContext("SOLUTION FOR INJECTION", strength, "", "", false, "");

        assertThat(SigParser.parse("Inject " + dose + " IV q6h x 7 days", product).suggestedQuantity())
                .isEqualTo(quantity);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Inject 1 ampoule daily x 2 days then 300 mg daily x 3 days",
        "Inject 300 mg daily x 3 days then 1 ampoule daily x 2 days",
        "Inject 1 ampoule in the morning and 300 mg at bedtime x 3 days",
        "Inject 1 ampoule daily x 2 days then 300 mg daily x 3 days. Dispense 17"
    })
    void shouldWithholdQuantity_whenDosesResolveToCountsAndVolumes(String directions) {
        ProductContext solution = new ProductContext("SOLUTION", "300 mg/5 mL", "", "", false, "");
        ParsedSig answer = SigParser.parse(directions, solution);

        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.UNITS_DIFFER);
        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.suggestedQuantityText()).isEmpty();
        assertThat(answer.quantityUnit()).isEmpty();
        assertThat(answer.suggestionSites()).isZero();
    }

    @Test
    void shouldRejectDurationInference_whenAnOpenCourseMixesCountsAndVolumes() {
        ProductContext solution = new ProductContext("SOLUTION", "300 mg/5 mL", "", "", false, "");
        String directions = "Inject 1 ampoule daily x 2 days then 300 mg daily";

        assertThat(SigParser.lengthCoveredBy(directions, solution, BigDecimal.valueOf(17))).isNull();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days. Dispense 15 ampoules",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days. Dispense 15 g",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily. Dispense 15 g",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days (15 ampoules) then 300 mg daily x 2 days",
        "CREAM    | 1 %         | Apply 2 g daily x 3 days. Dispense 6 mL",
        "TABLET   | 5 mg        | Take 5 mg daily x 7 days. Dispense 7 mg",
        "TABLET   | 5 mg        | Take 5 mg daily. Dispense 7 mg",
        "TABLET   | 5 mg        | Take 5 mg daily. Dispense 7 g",
        "TABLET   | 5 mg        | Take 5 mg daily x 7 days. Dispense 7 g"
    })
    void shouldRejectDispenseCount_whenTheSameNumberMeasuresSomethingElse(String form, String strength,
            String directions) {
        ParsedSig answer = SigParser.parse(directions, new ProductContext(form, strength, "", "", false, ""));

        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);
        assertThat(answer.suggestedQuantityText()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "SOLUTION | 100 mg/5 mL | Take 100 mg daily x 3 days then 2.5 mL daily x 3 days | 22.5 | mL",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days. Dispense 15 mL | 15 | mL",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days. Dispense 15 | 15 | mL",
        "SOLUTION | 100 mg/5 mL | Take 10 mg daily x 3 days. Dispense 1.5 | 1.5 | mL",
        "SOLUTION | 0.3 mg/0.3 mL | Inject 0.3 mg IM as needed. Dispense 2 pens | 2 | ''",
        "SOLUTION | 300 mg/5 mL | Inject 300 mg daily x 3 days (15 mL) then 300 mg daily x 2 days | 25 | mL",
        "CREAM    | 1 %         | Apply 2 g daily x 3 days. Dispense 6 g | 6 | g",
        "ENEMA    | 4 g/60 mL   | Insert 1 PR daily x 7 days | 7 | ''",
        "ENEMA    | 4 g/60 mL   | Insert 60 mL PR daily x 7 days | 420 | mL",
        "SOLUTION | 300 mg/5 mL | Inject 1 ampoule daily x 2 days then 1 vial daily x 3 days | 5 | ''",
        "OPHTHALMIC SOLUTION | '' | 1 drop in the right eye and 2 in the other BID x 7 days | 42 | ''",
        "OTIC SOLUTION | 1 mg/mL | 1 drop in the right ear and 2 in the left ear BID x 7 days | 42 | ''",
        "TABLET | 5 mg | Take 5 mg daily x 3 days then 1 tablet daily x 2 days | 5 | ''"
    })
    void shouldAddDoses_whenTheyResolveToTheSameUnit(String form, String strength, String directions,
            String quantity, String unit) {
        ParsedSig answer = SigParser.parse(directions, new ProductContext(form, strength, "", "", false, ""));

        assertThat(answer.suggestedQuantityText()).isEqualTo(quantity);
        assertThat(answer.quantityUnit()).isEqualTo(unit);
    }

    /** Labels name the salt or the element, so an amount of the element alone is not compared with the strength. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "1 tab (65 mg elemental iron) daily x 30 days       | 300mg | 30",
        "150 mg elemental iron daily x 30 days              | 150mg | 0",
        "500 mg elemental calcium daily x 30 days           | 500mg | 0"})
    void shouldNotCompareAnElement_withTheStrength(String directions, String strength, int quantity) {
        ProductContext product = new ProductContext("TABLET", strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** A hand-typed drug has no strength on file; the one in its name counts, and its own numbers are no dose. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Take 1000 mg BID x 7 days          | Metformin 500 mg         | 28",
        "Take 2 tabs BID x 7 days           | Metformin 500 mg         | 28",
        "Take 1 Tylenol No. 3 QID x 7 days  | Tylenol No. 3            | 28",
        "Take 1 metformin tab BID x 7 days  | Metformin 500 mg         | 14",
        "Take 1 metformin tab BID x 7 days  | Atorvastatin             | 0"})
    void shouldUseTheName_ofTheProduct(String directions, String name, int quantity) {
        ProductContext product = new ProductContext("", "", "", "", false, name);

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** A change that needs a new prescription leaves this one as it is written. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab daily x 30 days. Follow up in 2 weeks to titrate         | 30",
        "Take 1 tab daily x 30 days. Review in 2 weeks to increase dose      | 30",
        "Take 1 tab daily x 30 days. INR clinic will adjust dose             | 30",
        "Take 1 tab daily x 30 days. Will increase dose at next visit        | 30",
        "Take 1 tab daily x 30 days. Dose may be increased if needed         | 0",
        "Take 1 tab daily x 30 days. Follow up in 2 weeks, may increase dose | 0",
        "Take 1 tab daily x 30 days. Plan to increase dose in 2 weeks        | 0"})
    void shouldCountAsWritten_whenThePrescriberChangesTheDoseLater(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** A change that is allowed or planned leaves the number of doses open. Advice to take less does not. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 30 days, may increase as tolerated          | 0",
        "Take 1 tab BID x 30 days. May double the dose if needed      | 0",
        "Take 1 tab BID x 30 days, increase after 1 week              | 0",
        "Take 1 tab BID x 30 days, may reduce if drowsy               | 60",
        "Take 1 tab BID x 30 days. Increase fluids                    | 60",
        "Take 1 tab BID x 30 days. Do not increase the dose           | 60",
        "Dose increase. Take 1 tab BID x 30 days                      | 60",
        "Increase to 2 tabs daily x 30 days                           | 60",
        "Take 1 to 3 tabs daily depending on pain x 10 days           | 30",
        "Take 1 to 3 tabs daily depending on blood sugar x 10 days    | 0"})
    void shouldNotCount_whenTheDoseMayGoUp(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** In French every word after the dose has to be known. In front of it stands the name of the drug. */
    @ParameterizedTest(name = "{0}, {1} -> {2} {3}")
    @CsvSource(delimiter = '|', value = {
        "1 co BID x 7 jours                                     | TABLET  | 14  | ''",
        "Zyxolan 5 mg 1 co BID x 7 jours                        | TABLET  | 14  | ''",
        "1 co BID x 7 jours selon avis                          | TABLET  | 14  | ''",
        "1 co die x 1 an                                        | TABLET  | 365 | ''",
        "1 co BID x 7 jours, commencer demain                   | TABLET  | 0   | commencer",
        "1 co BID x 7 jours, augmenter à 2 co                   | TABLET  | 0   | augmenter",
        "Commencer par 1 co die x 30 jours                      | TABLET  | 0   | Commencer",
        "1 bouffée BID, rincer la bouche, x 30 jours            | INHALER | 0   | rincer",
        "1 co BID x 7 jours ou plus                             | TABLET  | 0   | ''",
        "1 co au 4 heures x 5 jours                             | TABLET  | 0   | au"})
    void shouldCountAFrenchDirection_onlyWhenEveryWordIsKnown(String directions, String form, int quantity,
            String unread) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.unreadText()).isEqualTo(unread);
    }

    /** {@code OU} and {@code AU} look like French words, and the side stands behind the eye. */
    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "1 goutte OU BID x 7 jours                              | EYE DROPS | 28",
        "1 goutte BID OU x 7 jours                              | EYE DROPS | 28",
        "1 goutte ou 2 gouttes BID x 7 jours                    | EYE DROPS | 28",
        "1 goutte dans l'oeil gauche BID x 7 jours              | EYE DROPS | 14",
        "1 goutte dans l'oeil gauche ou droit BID x 7 jours     | EYE DROPS | 0",
        "1 drop in eye left BID x 7 days                        | EYE DROPS | 14",
        "4 gouttes AU BID x 7 jours                             | EAR DROPS | 112",
        "4 gouttes au coucher x 7 jours                         | EAR DROPS | 28"})
    void shouldReadThePlace_inAFrenchDirection(String directions, String form, int quantity) {
        assertThat(SigParser.parse(directions, ProductContext.ofForm(form)).suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "OU 1 goutte BID x 7 jours                             | OU | 2 | 28",
        "Instiller OU une goutte matin et soir pendant 7 jours | OU | 2 | 28",
        "5 mg/mL OU 2 drops BID x 7 jours                      | OU | 2 | 56",
        "Tobramycin OU 1 goutte BID x 7 jours                  | OU | 2 | 28",
        "Tobramycin 0.3% OU 1 gtt BID x 7 jours                | OU | 2 | 28",
        "1 drop OU BID x 7 jours                               | OU | 2 | 28",
        "1 drop OU 2 fois par jour x 7 jours                   | OU | 2 | 28",
        "1 drop ou 2 gouttes BID x 7 jours                     | '' | 1 | 28",
        "OU 1 ou 2 gouttes BID x 7 jours                       | OU | 2 | 56",
        "1 ou 2 gouttes BID x 7 jours                          | '' | 1 | 28",
        "une ou deux gouttes BID x 7 jours                     | '' | 1 | 28",
        "1 goutte ou 2 gouttes BID x 7 jours                   | '' | 1 | 28"
    })
    void shouldDistinguishBothEyesFromAFrenchDoseChoice(String directions, String route, int sites, int quantity) {
        ProductContext named = new ProductContext(EYE_DROPS, "", "", "", false, "Tobramycin");
        for (ProductContext product : List.of(ProductContext.EMPTY, ProductContext.ofForm(EYE_DROPS), named)) {
            ParsedSig answer = SigParser.parse(directions, product);
            assertThat(answer.route()).isEqualTo(route);
            assertThat(answer.suggestionSites()).isEqualTo(sites);
            assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
            assertThat(answer.saveBlocker()).isNull();
        }
    }

    /** The first step may be announced, and the change to the next one has many names. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Start with 2 tabs daily x 7 days, then 1 tab daily x 7 days                      | 21",
        "Begin with 2 tabs TID x 3 days, 1 tab TID x 3 days, then stop                    | 27",
        "Take 2 tabs daily x 7 days then drop to 1 tab daily x 7 days                     | 21",
        "Take 2 tabs daily x 7 days then go down to 1 tab once daily x 7 days             | 21",
        "Take 3 tabs daily x 5 days, then decrease by 1 tab every 5 days until finished   | 30",
        "Take 1 tab TID x 7 days, then decrease by 1 tab every 7 days until finished      | 0",
        "Take 2 tabs daily x 30 days, start with 1 tab daily x 7 days                     | 0",
        "Take 1 tab daily x 7 days, 2 tabs on day 1                                       | 0",
        "Take 2 tabs then 1 tab daily x 4 days                                            | 0"})
    void shouldAddUpTheSteps_whenEachIsWrittenInFull(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** What is written is the most that is used, as long as nothing larger is allowed. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1-2 tabs daily x 30 days, start with 1 tab                                  | 60",
        "Take 1-2 tabs daily x 30 days, start with 1 tab, increase to 2 if needed         | 60",
        "Take 1-2 tabs daily x 30 days, start with 1 tab, may increase to 3 tabs          | 0",
        "Take 2 tabs BID (may decrease to 1 tab BID) x 30 days                            | 120",
        "Take 2 tabs BID x 30 days, may decrease to 1 tab BID                             | 120",
        "Take 2 tabs BID (may increase to 3 tabs BID) x 30 days                           | 0",
        "Take 1 tab now, repeat in 12 hours                                               | 2",
        "Take 1 tab now, repeat q4h prn                                                   | 0"})
    void shouldCountTheMostThatIsUsed_whenTheDirectionsNameIt(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** {@code 10 daily} after {@code 15 mL BID} is 10 mL. After milligrams a small number may count tablets. */
    @ParameterizedTest(name = "{0}, {1} {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 15 mL BID x 7 days, then 10 daily x 7 days          | SYRUP  | ''    | 280",
        "Take 1 sachet BID x 3 days, then 1 daily x 7 days        | POWDER | ''    | 13",
        "Take 40 mg daily x 5 days, then 20 daily x 5 days        | TABLET | 20mg  | 15",
        "Take 40 mg daily x 5 days, then 20 daily x 5 days        | TABLET | 10mg  | 30",
        "Take 40 mg daily x 5 days, then 20 daily x 5 days        | TABLET | ''    | 0",
        "Take 4 mg daily x 7 days, then 2 daily x 7 days          | TABLET | 4mg   | 0",
        "Take 2 mg daily x 7 days, then 1 daily x 7 days          | TABLET | 1mg   | 21",
        "Take 2 tabs daily x 7 days, then 5 daily x 7 days        | TABLET | 5mg   | 0"})
    void shouldTakeTheUnitOfTheStepBefore_unlessItMayBeAnother(String directions, String form, String strength,
            int quantity) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");

        assertThat(SigParser.parse(directions, product).suggestedQuantity()).isEqualTo(quantity);
    }

    /** The schedule and the length are right, whatever is missing for the quantity. */
    @ParameterizedTest(name = "{0}, {1} -> {2} {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab daily x 30 days, may increase to 2 tabs daily | TABLET | OD  | 30D | 0",
        "Take 1 tab daily x 7 days, including weekends            | TABLET | OD  | 7D  | 7",
        "Apply BID x 2 weeks then daily x 2 weeks                 | CREAM  | BID | 28D | 0",
        "Apply BID x 2 weeks then daily x 2 weeks. Mitte 60 g     | CREAM  | BID | 28D | 60",
        "Apply BID x 2 weeks then daily x 2 weeks, 60 g           | CREAM  | BID | 28D | 60",
        "Dab on cold sore TID x 4 days                            | CREAM  | TID | 4D  | 0"})
    void shouldKeepFrequencyAndLength_withoutACountableDose(String directions, String form, String frequency,
            String length, int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.duration() + answer.durationUnit()).isEqualTo(length);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
    }

    /** One more tablet that is only taken when it is needed: nobody knows how many times. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
        "Take 1 tab now, take another tab if needed",
        "Take 1 tab now, a second tab in 2 hours if needed",
        "Take 1 tab now. If no relief in 2 hours, take another",
        "Take 1 tab now, repeat q4h prn",
        "Take 1 tab daily x 7 days, take a second tab if needed",
        "Take 1 tab daily x 7 days. A second tab can be taken if needed",
        "Take 1 tab BID x 7 days. If pain persists, use another dose",
        "Take 1 tab TID x 7 days. May take a 4th tab at bedtime",
        "Take 1 tab at bedtime x 14 days, may repeat once if not asleep"})
    void shouldNotCount_whenOneMoreDoseMayBeTaken(String directions) {
        ParsedSig answer = tablets(directions);

        assertThat(answer.suggestedQuantity()).isZero();
        assertThat(answer.noQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(answer.minDose()).as("the dose is saved").isEqualTo(ExactAmount.ONE);
    }

    /** {@code BID, second dose at 2 pm} is about one of the two; {@code another in 12 hours} is one more. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab BID x 7 days, second dose at 2 pm               | 14",
        "Take 1 tab TID x 7 days, 3rd dose at bedtime               | 21",
        "Take 1-2 tabs at bedtime x 7 days, second tab if needed    | 14",
        "Take 1 tab daily x 7 days. Do not take a second dose       | 7",
        "Take 1 tab daily x 7 days with another antibiotic          | 7",
        "Take 1 tab now and take a second tab in 2 hours            | 2",
        "Take 2 tabs now, another 2 tabs in 12 hours                | 4",
        "Take 1 tab in the morning and another at bedtime x 7 days  | 14",
        "Take 1 tab BID x 7 days, repeat x 1                        | 14",
        "Take 1 tab now, another in 2 hours if needed. Disp 6       | 6"})
    void shouldTellOneMoreDose_fromOneThatIsCounted(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** An amount at the end that no single day needs is what the pharmacy gives. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab at bedtime prn, 10 tabs only                  | 10",
        "Take 1 tab at bedtime prn, 5 tabs only                   | 5",
        "Take 1 tab at bedtime prn, only 5 tabs                   | 5",
        "Take 1 tab q6h prn pain, 12 tabs                         | 12",
        "Take 1 tab BID prn, 2 tabs                               | 0"})
    void shouldTakeTheAmountAtTheEnd_forTheAmountToDispense(String directions, int quantity) {
        assertThat(tablets(directions).suggestedQuantity()).isEqualTo(quantity);
    }

    /** Nobody can tell from the directions how much is in a tube or an inhaler, so it is no dose and no count. */
    @ParameterizedTest(name = "{0} -> {2} {3}")
    @CsvSource(delimiter = '|', value = {
        "Apply BID x 7 days, 1 tube                                      | CREAM   | 0 | BID | 0",
        "Apply BID. 2 large tubes please                                 | CREAM   | 0 | BID | 0",
        "2 puffs QID x 25 days, 2 inhalers                               | AEROSOL | 2 | QID | 200",
        "2 puffs QID x 25 days. 2 inhalers: 1 for home, 1 for school     | AEROSOL | 2 | QID | 200",
        "2 puffs QID prn. Dispense 2 inhalers, one for school            | AEROSOL | 2 | QID | 0",
        "2 puffs QID prn. 2 inhalers pls (1 for school)                  | AEROSOL | 2 | QID | 0",
        "Drink 1 bottle TID x 7 days                                     | LIQUID  | 1 | TID | 21"})
    void shouldKeepTheDose_besideContainersToDispense(String directions, String form, String dose, String frequency,
            int quantity) {
        ParsedSig answer = SigParser.parse(directions, ProductContext.ofForm(form));

        assertThat(answer.maxDose()).isEqualTo(ExactAmount.parse(dose));
        assertThat(answer.frequencyCode()).isEqualTo(frequency);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest(name = "{0}, {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "1 drop BID 7 days left eye                               | OPHTHALMIC SOLUTION | 14",
        "1 drop in 1 eye BID x 7 days                             | OPHTHALMIC SOLUTION | 14",
        "1 cm ribbon to lower lid OU QID x 5 days                 | OPHTHALMIC OINTMENT | 40",
        "Take 1 tab every 3rd night x 30 days                     | TABLET              | 10",
        "Drink 1 can TID x 30 days                                | LIQUID              | 90",
        "Instill 1 drop QID x 7 days shake well both eyes         | OPHTHALMIC SOLUTION | 56",
        "Take 50% of a tab BID x 7 days                           | TABLET              | 7",
        "Take 1 tab BID x 7/7 days                                | TABLET              | 14",
        "Take 1 tab at 0800h and 2000h x 10/7                     | TABLET              | 20",
        "Take 1 tab on m, w, fri x 4 weeks                        | TABLET              | 12",
        "Take 1 tab q4 to 6h; x 7 days for sleep                  | TABLET              | 42",
        "Take 1 tab daily x 28 days, week on week off             | TABLET              | 14",
        "1 tab BID x 5 days, omit 9 days, 3 cycles                | TABLET              | 30",
        "Take 1 tab BID x 7 days. Shake well, prn                 | TABLET              | 14",
        "Take 1 tab daily x 30 days, Tylenol #30                  | TABLET              | 30",
        "Take 1 tab TID during menses x 3 months                  | TABLET              | 0",
        "Take 1 tab QD, from 14 weeks                             | TABLET              | 0",
        "4 drops OU BID x 7 days                                  | DROPS (OTIC)        | 0"})
    void shouldReadOtherWordings_ofPlaceIntervalAndUnit(String directions, String form, int quantity) {
        assertThat(SigParser.parse(directions, ProductContext.ofForm(form)).suggestedQuantity()).isEqualTo(quantity);
    }

    @Test
    void shouldReadPrn_afterNonConditionalNoteComma() {
        ParsedSig parsed = tablets("Take 1 tab q6h, avoid alcohol, prn x 5 days");

        assertThat(parsed.prn()).isTrue();
        assertThat(parsed.suggestedQuantity()).isEqualTo(20);
    }

    @Test
    void shouldRejectMismatchDispenseCount_forLargeHashNumberAfterUnknownWord() {
        ParsedSig parsed = tablets("Take 1 tab BID x 7 days. Brandxyz #30");

        assertThat(parsed.suggestedQuantity()).isZero();
        assertThat(parsed.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);
    }

    @Test
    void shouldWithholdUnknownStrengthDoses_unlessUnitsAreExplicit() {
        ParsedSig gabapentin = SigParser.parse("Gabapentin 900 mg TID x 30 days",
                new ProductContext("CAPSULE", "", "", "", false, "Gabapentin"));
        ParsedSig explicit = SigParser.parse("Take 2 x 500 mg BID x 7 days", ProductContext.ofForm("TABLET"));

        assertThat(gabapentin.suggestedQuantity()).isZero();
        assertThat(gabapentin.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH_UNKNOWN);
        assertThat(explicit.suggestedQuantity()).isEqualTo(28);
    }

    @ParameterizedTest(name = "{0} [{1} {2}] -> {3} {4}")
    @CsvSource(delimiter = '|', value = {
        "6.25 mL BID x 7 days                       | SUSPENSION | 400.0mg/57.0mg/5.0ml | 87.5  | mL",
        "7.5 ml q4-6h prn, max 5 doses/day x 3 days | SUSPENSION | 160.0mg/5.0ml        | 112.5 | mL",
        "Inject 0.5 mL IM x 1                       | SUSPENSION | ''                   | 0.5   | mL",
        "40 mg SC every 2 weeks x 12 weeks          | SOLUTION   | 40.0mg/0.8ml         | 4.8   | mL",
        "Inject 0.4 mL SC daily x 7 days            | SOLUTION   | 100.0mg/1.0ml        | 2.8   | mL",
        "Take 1/2 tab daily x 7 days                | TABLET     | 50mg                 | 4     | ''"})
    void shouldReturnExactVolumeText_forMeasuredFormsAndCeilingForCountedUnits(String directions, String form,
            String strength, String expectedText, String expectedUnit) {
        ParsedSig parsed = SigParser.parse(directions, new ProductContext(form, strength, "", "", false, ""));

        assertThat(parsed.suggestedQuantityText()).isEqualTo(expectedText);
        assertThat(parsed.quantityUnit()).isEqualTo(expectedUnit);
    }

    @Test
    void shouldNotMultiplyCountBehindStrength_orTreatDoseUnitAfterQuantityAsSupply() {
        ParsedSig withStrength = SigParser.parse("500 mg BID, 14 caps, 7 days",
                new ProductContext("CAPSULE", "500mg", "", "", false, ""));
        ParsedSig withoutStrength = SigParser.parse("500 mg BID, 14 caps, 7 days", ProductContext.ofForm("CAPSULE"));
        ParsedSig puff = SigParser.parse("Quantity: 1 puff", ProductContext.ofForm("AEROSOL"));
        ParsedSig teaspoon = SigParser.parse("Quantity: 1 teaspoon", ProductContext.ofForm("LIQUID"));
        ParsedSig wrongConc = SigParser.parse("Take 200 mg (100 mg/5 mL) daily x 5 days",
                new ProductContext("POWDER FOR SUSPENSION", "200mg", "", "", false, "ZITHROMAX 200MG/5ML"));

        assertThat(withStrength.suggestedQuantity()).isZero();
        assertThat(withoutStrength.suggestedQuantity()).isZero();
        assertThat(puff.suggestedQuantity()).isZero();
        assertThat(teaspoon.suggestedQuantity()).isZero();
        assertThat(wrongConc.suggestedQuantity()).isZero();
        assertThat(wrongConc.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);
    }

    @Test
    void shouldReportAtMostForAsNeeded_andSkippedDosingFragments() {
        ParsedSig prn = tablets("Take 1-2 tabs q4-6h prn, max 8 tabs daily x 5 days");
        ParsedSig withCheck = tablets("Take 1 tab BID x 7 days. Check BP twice weekly");
        ParsedSig plain = tablets("Take 1 tab BID x 7 days with food");

        assertThat(prn.suggestedQuantityText()).isEqualTo("40");
        assertThat(prn.atMost()).isTrue();
        assertThat(withCheck.suggestedQuantityText()).isEqualTo("14");
        assertThat(withCheck.skippedWords()).containsExactly("Check BP twice weekly");
        assertThat(plain.atMost()).isFalse();
        assertThat(plain.skippedWords()).isEmpty();
    }

    @Test
    void shouldAllowEyeAndEarSites_whenProductFormSupportsBothEyeAndEar() {
        ProductContext eyeEar = ProductContext.ofForm("SUSPENSION (EYE/EAR DROPS)");
        assertThat(SigParser.parse("4 drops R ear BID x 7 days", eyeEar).suggestedQuantity()).isEqualTo(56);
        assertThat(SigParser.parse("3-4 gtts AU TID x 10 days", eyeEar).suggestedQuantity()).isEqualTo(240);
        assertThat(SigParser.parse("1 drop OU BID x 7 days", eyeEar).suggestedQuantity()).isEqualTo(28);
        assertThat(SigParser.parse("4 drops R ear BID x 7 days", ProductContext.ofForm("OPHTHALMIC SOLUTION"))
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("1 drop OU BID x 7 days", ProductContext.ofForm("OTIC SOLUTION"))
                .suggestedQuantity()).isZero();
    }

    @Test
    void shouldHandleRealWorldFaersAuditEdgeCases_withoutCrashingOrMiscounting() {
        assertThat(SigParser.parse("1x 125/62.5", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("On day 2 to 3 of cycle 1", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("375 mg/m2 on Day 0 of cycle 1", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("30 millilitre per square metre (day 1)", ProductContext.EMPTY).suggestedQuantity())
                .isZero();
        assertThat(SigParser.parse("10 mg/kg, 1/week for 4 weeks", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("5 mg/kg, qd day 7 and 6", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("300 mg/m2, Q12H on days 1?2", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("8,MG,ONCE", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("2x25 mg per day after a further 9 days", ProductContext.EMPTY).suggestedQuantity())
                .isZero();
        assertThat(SigParser.parse("one today and one in 3 days", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Take 1 tab today and 1 tab in 3 days", ProductContext.EMPTY).suggestedQuantity())
                .isEqualTo(2);
        assertThat(SigParser.parse("Take ONE capsule DAILY for 4 weeks then once da...", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Time Interval: 0.33333333 days: take one 3 times/day", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Unknown dose, route unknown (Regimen #1)", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("0.5g,Single Dose",
                new ProductContext("Powder for injection", "", "", "", false, "PEMETREXED DISODIUM", false))
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("0.6 mL, bid (2/day), for 1 week", ProductContext.EMPTY).suggestedQuantityText())
                .isEqualTo("8.4");
        assertThat(SigParser.parse("0.3 milligram/sq. meter, qd (on days 1 and 8) (Course 3 and onward)",
                ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse(
                "1.3 milligram/sq. meter (four injections) (2 cycles) (within 2 weeks, at days 1, 4, 8, and 11)",
                ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(tablets("1 tab in the morning and evening before bed x 7 days").suggestedQuantity())
                .isEqualTo(14);
        assertThat(tablets("1 tab in the morning and evening at bedtime x 7 days").suggestedQuantity())
                .isEqualTo(14);
    }

    @Test
    void shouldHandleRound2FaersAuditEdgeCases_withoutCrashingOrMiscounting() {
        ProductContext combo = new ProductContext("Film-coated tablet", "", "", "", false,
                "COMBO 10 mg/2,5 mg, film-coated tablet", false);
        assertThat(SigParser.parse("0 mg/2,5 mg", combo).noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);
        ProductContext liquid = new ProductContext("LIQUID", "250 mg / 5 mL", "", "", false, "", false);
        assertThat(SigParser.parse("0 mg/5 mL daily x 7 days", liquid).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("0 tabs prn, max 4 tabs per day x 7 days", ProductContext.ofForm("TABLET"))
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Day 1 + 4", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("10 mg/kg, Day 1+8", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("1 and day 15 (day 1)", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("1 and on day 2", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("3 boxes of 100 mg", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("20 mg/kg/dose x 2 doses on DOL 1 and 2", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("10 mg/kg daily for 3 days from day -3 to -1", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse("10 mg/kg, every 6 weeks, w 0, 2, 6 weeks", ProductContext.EMPTY)
                .suggestedQuantity()).isZero();
        assertThat(SigParser.parse(
                "0.05% apply as directed topically once daily as needed for two weeks, 4 90 gm, 0 refills",
                ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse(
                "(pharmacy # 2 pre-filled with 3 ml per cassette at the pump rate of 35 mcl per hour)",
                ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse(
                "1,000 mg in sodium chloride 0.9 % 500 mL infusion, day 1 and day 15",
                ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(SigParser.parse(
                "(morning dose 15 ml, continuous dose 3.8 ml, extra dose 4.5 ml",
                ProductContext.ofForm("Intestinal gel")).suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tablet (120 mg) by mouth once daily around the same time each day after the first day.")
                .noQuantityReason()).isEqualTo(NoQuantityReason.NO_LENGTH);
        assertThat(tablets("Take 1 tablet daily after day 1").suggestedQuantity()).isZero();
        assertThat(SigParser.parse("2 puffs twice a day (200 dose)", ProductContext.EMPTY).suggestedQuantity()).isZero();
        assertThat(tablets("1 tablet by mouth 30 mins before CT scans. If anxious take 1 dose 1 hour later")
                .noQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(SigParser.parse("1 capsule daily for 14 days, then 7 days off, then repeat cycle",
                ProductContext.EMPTY).noQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(SigParser.parse("Take 1 capsule by mouth every day for 21 days, rest for 1 week and repeat cycle",
                ProductContext.EMPTY).noQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
    }

    @Test
    void shouldCapPrnStrengthAndDispensingUnitsSafely_withoutRawDoseMultiplication() {
        ProductContext tab500 = new ProductContext("TABLET", "500 mg", "", "", false, "");
        ProductContext tab2 = new ProductContext("TABLET", "2 mg", "", "", false, "");
        ProductContext cap200 = new ProductContext("CAPSULE", "200 mg", "", "", false, "");
        ProductContext combo = new ProductContext("TABLET", "325 mg / 5 mg", "", "", false, "");
        ProductContext pumpGel = new ProductContext("GEL", "12.5 mg", "", "", false, "");

        // Bare-number cap on a 1-tablet strength dose uses resolved 1 tab (never raw 500 * 4 * 5 = 10,000);
        // multi-tablet or range strength doses with bare-number caps are ambiguous and must withhold.
        assertThat(SigParser.parse("Take 500 mg q4h prn, max 4/day x 5 days", tab500).suggestedQuantity())
                .isEqualTo(20);
        assertThat(SigParser.parse("Take 1000 mg q4h prn, max 4/day x 5 days", tab500).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Take 500-1000 mg q4h prn, max 4/day x 5 days", tab500).suggestedQuantity())
                .isZero();
        // Strength-written PRN dose and mass cap convert through product strength in whole doses.
        ParsedSig tylenol = SigParser.parse("Take 500 mg-1 g PO q4-6h prn, max 3 g/day x 10 days", tab500);
        assertThat(tylenol.suggestedQuantity()).isEqualTo(60);
        assertThat(tylenol.atMost()).isTrue();
        ParsedSig halfTab = SigParser.parse("1 mg SL q4h prn, max 4 mg/day x 3 days", tab2);
        assertThat(halfTab.suggestedQuantity()).isEqualTo(6);
        assertThat(halfTab.atMost()).isTrue();
        // Weighed non-strength unit (pump) with mass cap resolves through product strength.
        assertThat(SigParser.parse("1 pump q4h prn, max 50 mg/day x 7 days", pumpGel).suggestedQuantity())
                .isEqualTo(28);
        // Non-splittable capsule floors fractional per-period cap to whole capsules (250/200 -> 1 cap/day * 4 = 4).
        assertThat(SigParser.parse("1 cap q4h prn, max 250 mg/day x 4 days", cap200).suggestedQuantity()).isEqualTo(4);
        // Safety withholds: unknown strength, multi-ingredient mass cap, non-PRN over-maximum, bilateral bare-number cap.
        assertThat(SigParser.parse("Take 500 mg q4h prn, max 4 g/day x 5 days", ProductContext.ofForm("TABLET"))
                .noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH_UNKNOWN);
        assertThat(SigParser.parse("Take 1 tab q4h prn, max 4 g/day x 5 days", combo).suggestedQuantity())
                .isEqualTo(30);
        assertThat(SigParser.parse("Take 1-2 tabs q4h prn, max 3 g/day x 5 days", combo).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(SigParser.parse("Take 1 tab q4h x 5 days, max 4 tabs/day", tab500).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("1 drop OU q4h prn, max 4/day x 5 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION")).suggestedQuantity()).isZero();
    }

    @Test
    void shouldCapEachDayInHalfTablets_beforeCheckingTheDispenseCount() {
        ProductContext tablet = new ProductContext("TABLET", "5 mg", "", "", false, "");
        String text = "Take 1/2 or 1 tablet every 6 hours PRN x 30 days, max 12 mg/day";
        ParsedSig answer = SigParser.parse(text, tablet);
        assertThat(answer.suggestedQuantity()).isEqualTo(60);
        assertThat(answer.atMost()).isTrue();
        assertThat(SigParser.parse(text + ". Dispense 60 tablets", tablet).saveBlocker()).isNull();
        assertThat(SigParser.parse(text + ". Dispense 72 tablets", tablet).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest(name = "{0} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "Take 1/2-1 tab q6h PRN x 30 days max 1 g/day      | TABLET     | 325 mg  | 90",
        "Take 2.5-5 mg q6h PRN x 30 days max 12 mg/day     | TABLET     | 5 mg    | 60",
        "Take 0.5-1 tab q6h PRN x 30 days max 12.5 mg/day  | TABLET     | 5 mg    | 75",
        "Take 1/4 or 1/2 tab q6h PRN x 30 days max 9 mg/day| TABLET     | 5 mg    | 53",
        "Take 1/3-1 tab q6h PRN x 30 days max 12 mg/day    | TABLET     | 5 mg    | 0",
        "Take 1/2-1 cap q6h PRN x 30 days max 12 mg/day    | CAPSULE    | 5 mg    | 0",
        "Take 0.5-1 mL q6h PRN x 30 days max 12 mg/day     | SUSPENSION | 5 mg/mL | 72"})
    void shouldRespectAvailableDoseIncrements_whenCappingRangedPrnDoses(String text, String form,
                                                                         String strength, int expected) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "");
        assertThat(SigParser.parse(text, product).suggestedQuantity()).isEqualTo(expected);
    }

    @Test
    void shouldIntersectMultiplePrnCaps_independentOfOrder() {
        assertThat(tablets("Take 1 tab q4h prn, max 4 tabs/day, max 10 tabs/week x 14 days").suggestedQuantity())
                .isEqualTo(20);
        assertThat(tablets("Take 1 tab q4h prn, max 10 tabs/week, max 4 tabs/day x 14 days").suggestedQuantity())
                .isEqualTo(20);
        assertThat(tablets("Take 1 tab q4h prn, max 4 tabs/day, max 12 tabs in 7 days x 7 days").suggestedQuantity())
                .isEqualTo(12);
        assertThat(tablets("Take 1 tab q4h prn, max 12 tabs in 7 days, max 4 tabs/day x 7 days").suggestedQuantity())
                .isEqualTo(12);
    }

    @Test
    void shouldCheckWrittenCountAgainstWholeDoses_whenDailyLimitNarrowsTheRange() {
        String text = "Take 2-3 tabs daily PRN max 2 tabs/day, max 5 tabs/week x 7 days";
        assertThat(tablets(text).suggestedQuantity()).isEqualTo(4);
        ParsedSig matching = tablets(text + ". Dispense 4 tablets");
        assertThat(matching.suggestedQuantity()).isEqualTo(4);
        assertThat(matching.saveBlocker()).isNull();
        assertThat(tablets(text + ". Dispense 5 tablets").saveBlocker()).isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 2-3 tabs q4h PRN max 5 tabs/week, max 2 tabs/day x 14 days | 8",
        "Take 2-3 tabs BID PRN on Mon Wed Fri max 2 tabs/day, max 5 tabs/week x 14 days | 8",
        "Take 2-3 tabs BID PRN 3 days a week max 2 tabs/day, max 5 tabs/week x 14 days | 8",
        "Take 2-3 tabs daily PRN max 3 tabs/day, max 5 tabs/week x 7 days | 5",
        "Take 3-4 tabs BID PRN on Mon Fri max 6 tabs/day, max 11 tabs/week x 7 days | 10",
        "Take 3-4 tabs BID PRN 2 days a week max 6 tabs/day, max 11 tabs/week x 7 days | 10",
        "Take 3-4 tabs BID PRN on Mon Wed Fri max 6 tabs/day, max 11 tabs/week x 7 days | 11",
        "Take 3-4 tabs BID PRN on Mon Fri max 6 tabs/day, max 11 tabs/week x 9 days starting Monday | 16",
        "Take 3-5 tabs daily PRN max 4 tabs/day, max 9 tabs/week x 7 days | 9"})
    void shouldRespectTheEffectiveDoseRange_whenCombiningPrnLimits(String text, int expected) {
        assertThat(tablets(text).suggestedQuantity()).isEqualTo(expected);
    }

    @Test
    void shouldApplyWholeDoseLimits_afterStrengthAndVolumeConversion() {
        ProductContext tablet = new ProductContext("TABLET", "500 mg", "", "", false, "");
        assertThat(SigParser.parse("Take 2-3 tabs q4h PRN max 1000 mg/day, max 2500 mg/week x 14 days", tablet)
                .suggestedQuantity()).isEqualTo(8);
        ProductContext liquid = ProductContext.ofForm("SUSPENSION");
        ParsedSig measured = SigParser.parse("Take 2.5-3 mL q4h PRN max 2.5 mL/day, max 6 mL/week x 14 days", liquid);
        assertThat(measured.suggestedQuantityText()).isEqualTo("10");
        assertThat(measured.quantityUnit()).isEqualTo("mL");
    }

    @Test
    void shouldCheckDispensingAgainstOnlyTreatmentDays_whenDailyPrnLimitApplies() {
        String text = "Take 1 tablet every 4 hours as needed on Monday, Wednesday and Friday for 2 weeks, "
                + "max 4 tablets per day";
        ParsedSig capped = tablets(text);
        assertThat(capped.suggestedQuantityText()).isEqualTo("24");
        assertThat(capped.atMost()).isTrue();
        assertThat(capped.calendarDependent()).isTrue();
        assertThat(capped.suggestionSites()).isZero();

        ParsedSig matching = tablets(text + ". Dispense 24 tablets");
        assertThat(matching.suggestedQuantity()).isEqualTo(24);
        assertThat(matching.saveBlocker()).isNull();
        ParsedSig excess = tablets(text + ". Dispense 36 tablets");
        assertThat(excess.suggestedQuantity()).isZero();
        assertThat(excess.saveBlocker()).isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tab q4h PRN on Mon Wed Fri max 4 tabs/day x 10 days starting Monday   | 20",
        "Take 1 tab q4h PRN on Mon Wed Fri max 4 tabs/day x 10 days starting Thursday | 16",
        "Take 1 tab q4h PRN on Mon Wed Fri max 4 tabs/day, max 15 tabs/week x 2 weeks | 24",
        "Take 1 tab q4h PRN on Mon Wed Fri max 10 tabs/week, max 4 tabs/day x 2 weeks | 20",
        "Take 1 tab q4h PRN 3 days a week max 4 tabs/day, max 15 tabs/week x 2 weeks  | 24",
        "Take 1 tab q4h PRN 3 days a week max 4 tabs/day, max 10 tabs/week x 2 weeks  | 20",
        "Take 1 tab BID PRN 5 days a week max 1 tab per day x 2 weeks                | 10",
        "Take 1 tab BID PRN 5 days a week alternate weeks max 1 tab/day x 8 weeks    | 20",
        "Take 1 tab BID PRN 5 days a week 3 weeks on 1 week off x 8 weeks max 1 tab/day | 30",
        "Take 1-2 tabs PRN twice weekly every other week max 1 tab/day, max 1 tab/week x 8 weeks | 4",
        "Take 1 tab BID PRN every other day max 1 tab per day x 2 weeks              | 7",
        "Take 1 tab q4h PRN 3 days on 4 days off max 4 tabs/day x 2 weeks            | 24",
        "Take 1-2 tabs BID PRN on weekdays max 3 tabs/day x 2 weeks                  | 30",
        "Take 2 tabs q4h PRN on Mon Wed Fri max 5 tabs/day x 2 weeks                 | 24",
        "Take 1-2 tabs every other day PRN max 1 tab per day x 7 days                | 4",
        "Take 1-2 tabs q36h PRN max 1 tab per day x 10 days                          | 7",
        "Take 1-2 tabs q48h PRN max 1 tab per day x 14 days                          | 7",
        "Take 1 tab q48h PRN max 1 tab/day, max 2 tabs/week x 10 days                | 4",
        "Take 1 tab every 2 days PRN max 2 tabs/week, max 1 tab/day x 10 days        | 4",
        "Take 1-2 tabs twice weekly PRN max 1 tab per day x 2 weeks                  | 4"})
    void shouldIntersectPrnLimitsWithTheSchedule_whenSomeDaysHaveNoDose(String text, int expected) {
        ParsedSig answer = tablets(text);
        assertThat(answer.suggestedQuantity()).isEqualTo(expected);
        assertThat(answer.atMost()).isTrue();
    }

    @Test
    void shouldUseResolvedUnits_whenCappingIntermittentPrnDoses() {
        ProductContext tablet = new ProductContext("TABLET", "500 mg", "", "", false, "");
        assertThat(SigParser.parse("Take 500 mg q4h PRN on Mon Wed Fri max 2 g/day x 2 weeks", tablet)
                .suggestedQuantity()).isEqualTo(24);
        ProductContext liquid = ProductContext.ofForm("SUSPENSION");
        ParsedSig measured = SigParser.parse("Take 2.5 mL q4h PRN on Mon Wed Fri max 10 mL/day x 2 weeks", liquid);
        assertThat(measured.suggestedQuantityText()).isEqualTo("60");
        assertThat(measured.quantityUnit()).isEqualTo("mL");
        assertThat(tablets("Take 1 tab q4h PRN on Mon Wed Fri max 4 tabs/day x 10 days")
                .suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tab q4h PRN 3 days a week max 4 tabs/day, max 25 tabs/month x 6 weeks")
                .suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tab q4h on Mon Wed Fri max 4 tabs/day x 2 weeks")
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @Test
    void shouldBoundPartialTrailingPeriods_forScheduledPrnAndWithholdUnscheduledPrn() {
        assertThat(tablets("Take 1 tab daily prn, max 4 tabs/week x 10 days").suggestedQuantity()).isEqualTo(7);
        assertThat(tablets("Take 1 tab q12h prn, max 4 tabs/week x 10 days").suggestedQuantity()).isEqualTo(8);
        assertThat(tablets("Take 1 tab q48h prn, max 4 tabs/week x 10 days").suggestedQuantity()).isEqualTo(5);
        assertThat(tablets("Take 1 tab q48h prn, max 2 tabs/week x 10 days").suggestedQuantity()).isEqualTo(4);
        assertThat(tablets("Take 1 tab prn, max 4 tabs/week x 14 days").suggestedQuantity()).isEqualTo(8);
        ParsedSig unscheduledPartial = tablets("Take 1 tab prn, max 4 tabs/week x 10 days");
        assertThat(unscheduledPartial.suggestedQuantity()).isZero();
        assertThat(unscheduledPartial.noQuantityReason()).isEqualTo(NoQuantityReason.NO_FREQUENCY);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Take 1-2 tablets every other day as needed for 14 days. Max 7 tablets weekly",
        "Take 1-2 tabs q48h PRN max 7 tabs/week x 14 days",
        "Take 1-3 tabs q48h PRN max 7 tabs/week, max 2 tabs/day x 14 days"})
    void shouldNotAssumeAFourthDoseFitsEveryWeek_whenIntervalsCrossWeeklyBoundaries(String text) {
        // Seven full doses would put four of them in a seven-day window. 2,2,2,1,2,2,2 fits.
        assertThat(tablets(text).suggestedQuantity()).isZero();
        assertThat(tablets(text + ". Dispense 13 tablets").saveBlocker()).isNull();
    }

    @Test
    void shouldKeepProvableTotals_whenAnIntervalCrossesWeeklyBoundaries() {
        assertThat(tablets("Take 1-2 tabs q48h PRN max 6 tabs/week x 14 days").suggestedQuantity()).isEqualTo(12);
        assertThat(tablets("Take 1-2 tabs q48h PRN max 8 tabs/week x 14 days").suggestedQuantity()).isEqualTo(14);
        assertThat(tablets("Take 1-2 tabs every 10 days PRN max 1 tab/week x 70 days").suggestedQuantity()).isEqualTo(7);
    }

    @Test
    void shouldCheckDispensingAgainstAttainableWholeDoses_whenWeeklyWindowsOverlap() {
        String text = "Take 2-3 tabs daily PRN max 4 tabs in any 7 days x 8 days";
        // Seven would require three on each end, leaving just one tablet for days 2-7.
        ParsedSig answer = tablets(text);
        assertThat(answer.suggestedQuantity()).isEqualTo(6);
        assertThat(answer.atMost()).isTrue();
        assertThat(tablets(text + ". Dispense 6 tablets").saveBlocker()).isNull();
        assertThat(tablets(text + ". Dispense 7 tablets").saveBlocker()).isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Take 2-3 tabs daily PRN max 4 tabs/week x 7 days | 4",
        "Take 2-3 tabs daily PRN max 4 tabs/week x 9 days | 8",
        "Take 2-3 tabs daily PRN max 4 tabs/week x 15 days | 10",
        "Take 3-4 tabs daily PRN max 6 tabs/week x 8 days | 9",
        "Take 2-3 tabs daily PRN max 4 tabs/month x 31 days | 6",
        "Take 2-3 tabs BID PRN max 4 tabs/week x 8 days | 8",
        "Take 2-3 tabs q48h PRN max 4 tabs/week x 8 days | 6",
        "Take 2-3 tabs every other day PRN max 4 tabs/week x 10 days | 8",
        "Take 2-3 tabs BID PRN max 4 tabs/week, max 3 tabs/day x 8 days | 6",
        "Take 2-3 tabs BID PRN max 3 tabs/day, max 4 tabs/week x 8 days | 6",
        "Take 2-3 tabs daily PRN on Mon Wed Fri max 4 tabs/week x 8 days starting Monday | 6"})
    void shouldFitRangedPrnDosesInEveryWindow_whenTheCourseEndsMidPeriod(String text, int expected) {
        assertThat(tablets(text).suggestedQuantity()).isEqualTo(expected);
    }

    @Test
    void shouldApplyRollingCapsInResolvedUnits_beforeRoundingTheFinalQuantity() {
        ProductContext tablet = new ProductContext("TABLET", "500 mg", "", "", false, "");
        assertThat(SigParser.parse("Take 2-3 tabs daily PRN max 2 g/week x 8 days", tablet)
                .suggestedQuantity()).isEqualTo(6);
        // Three doses of 1.25 mL (days 1, 2, 8) give more than two doses of 1.75 mL.
        ParsedSig liquid = SigParser.parse("Take 1.25-1.75 mL daily PRN max 2.5 mL/week x 8 days",
                ProductContext.ofForm("ORAL SOLUTION"));
        assertThat(liquid.suggestedQuantityText()).isEqualTo("3.75");
    }

    @Test
    void shouldWithholdQuantity_whenHourlyPatchRateIsComparedWithMassMaximum() {
        ProductContext fentanyl25 = new ProductContext("TRANSDERMAL PATCH", "25 mcg/hr", "", "", false,
                "FENTANYL 25 MCG/HR");

        ParsedSig prnMassCap = SigParser.parse("Apply 1 patch PRN, max 100 mcg per day for 7 days", fentanyl25);
        assertThat(prnMassCap.suggestedQuantity()).isZero();
        assertThat(prnMassCap.noQuantityReason()).isEqualTo(NoQuantityReason.NO_FREQUENCY);

        ParsedSig dailyMassCap = SigParser.parse("Apply 1 patch daily for 30 days, max 50 mcg per day", fentanyl25);
        assertThat(dailyMassCap.suggestedQuantity()).isZero();
        assertThat(dailyMassCap.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        ParsedSig q3dMassCap = SigParser.parse("Apply 1 patch every 3 days for 30 days, max 100 mcg per day", fentanyl25);
        assertThat(q3dMassCap.suggestedQuantity()).isZero();
        assertThat(q3dMassCap.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Patch-count maxima (not hourly release-rate mass) remain countable.
        ParsedSig prnPatchCap = SigParser.parse("Apply 1 patch PRN, max 1 patch per day for 7 days", fentanyl25);
        assertThat(prnPatchCap.suggestedQuantity()).isEqualTo(7);
        assertThat(prnPatchCap.atMost()).isTrue();
    }

    @Test
    void shouldWithholdUnderDispensedFractionalVolumeOrWeight_whileAllowingWholeUnitCeiling() {
        ProductContext liquid = ProductContext.ofForm("ORAL SOLUTION");
        ProductContext cream = ProductContext.ofForm("CREAM");

        ParsedSig underMl = SigParser.parse("Take 1 mL once daily for 5 days, dispense 4.1 mL", liquid);
        assertThat(underMl.suggestedQuantity()).isZero();
        assertThat(underMl.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);

        ParsedSig tenthMl = SigParser.parse("Take 1 mL once daily for 1 day, dispense 0.1 mL", liquid);
        assertThat(tenthMl.suggestedQuantity()).isZero();
        assertThat(tenthMl.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);

        ParsedSig underGram = SigParser.parse("Apply 1 g once daily for 5 days, dispense 4.5 g", cream);
        assertThat(underGram.suggestedQuantity()).isZero();
        assertThat(underGram.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);

        ParsedSig underTab = tablets("Take 1 tab once daily for 5 days, dispense 4.5 tabs");
        assertThat(underTab.suggestedQuantity()).isZero();
        assertThat(underTab.noQuantityReason()).isEqualTo(NoQuantityReason.DISPENSED_DIFFERS);

        // Rounding up a fractional course total to the next whole mL still agrees with the pharmacy count.
        ParsedSig roundedUpMl = SigParser.parse("Take 0.5 mL once daily for 5 days, dispense 3 mL", liquid);
        assertThat(roundedUpMl.suggestedQuantityText()).isEqualTo("3");
        assertThat(roundedUpMl.noQuantityReason()).isNull();

        ParsedSig exactMl = SigParser.parse("Take 1 mL once daily for 5 days, dispense 5 mL", liquid);
        assertThat(exactMl.suggestedQuantityText()).isEqualTo("5");
        assertThat(exactMl.noQuantityReason()).isNull();
    }

    @Test
    void shouldEnforceCrossStepCourseMaxima_forStrengthUnitsAndSlidingWindows() {
        ProductContext tab500 = new ProductContext("TABLET", "500 mg", "", "", false, "");

        ParsedSig strengthOver = SigParser.parse(
                "Take 500 mg daily x 4 days then 500 mg daily x 3 days. Max 3000 mg per week.", tab500);
        assertThat(strengthOver.suggestedQuantity()).isZero();
        assertThat(strengthOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig strengthWithin = SigParser.parse(
                "Take 500 mg daily x 4 days then 500 mg daily x 2 days. Max 3000 mg per week.", tab500);
        assertThat(strengthWithin.suggestedQuantity()).isEqualTo(6);
        assertThat(strengthWithin.noQuantityReason()).isNull();

        ParsedSig windowOver = tablets("Take 2 tabs TID x 3 days then 1 tab BID x 7 days. Max 20 tabs per week.");
        assertThat(windowOver.suggestedQuantity()).isZero();
        assertThat(windowOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig windowWithin = tablets("Take 1 tab BID x 3 days then 1 tab daily x 7 days. Max 14 tabs per week.");
        assertThat(windowWithin.suggestedQuantity()).isEqualTo(13);
        assertThat(windowWithin.noQuantityReason()).isNull();

        ParsedSig wholeCourseStrengthOver = SigParser.parse(
                "Take 500 mg daily x 4 days then 500 mg daily x 3 days. Max 3000 mg.", tab500);
        assertThat(wholeCourseStrengthOver.suggestedQuantity()).isZero();
        assertThat(wholeCourseStrengthOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Interior peak window starting at day 5 spans steps 2, 3 and 4 (2*4 + 2*3 + 3*1 = 17 > 16).
        ParsedSig interiorPeakOver = tablets(
                "Take 1 tab daily x 5 days then 4 tabs daily x 2 days then 3 tabs daily x 2 days then 1 tab daily x 6 days. Max 16 tabs per week.");
        assertThat(interiorPeakOver.suggestedQuantity()).isZero();
        assertThat(interiorPeakOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @Test
    void shouldCheckManyStepCourseMaximaWithinBudget_forLongMultiStepDirections() {
        String manySteps = "Take 1 tab daily x 1 day then ".repeat(150) + "1 tab daily x 1 day. Max 8 tabs per week.";
        ParsedSig parsed = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> tablets(manySteps));
        assertThat(parsed.suggestedQuantity()).isEqualTo(151);
        assertThat(parsed.noQuantityReason()).isNull();
    }

    @Test
    void shouldHandleMultiStepMaximumEdgeCases_withPrnCapsAcrossUnits() {
        ProductContext tab50 = new ProductContext("TABLET", "50 mg", "", "", false, "");
        ProductContext patch25 = new ProductContext("TRANSDERMAL PATCH", "25 mcg/hr", "", "", false,
                "FENTANYL 25 MCG/HR");
        ProductContext cream = ProductContext.ofForm("CREAM");
        ProductContext liquid = ProductContext.ofForm("ORAL SOLUTION");

        // Multi-step ONE_DOSE max (skips cross-step window check; per-step check applies).
        assertThat(tablets("Take 1 tab daily x 3 days then 1 tab daily x 3 days. Max 2 tabs per dose.")
                .suggestedQuantity()).isEqualTo(6);

        // Multi-step bare large number without unit -> MAXIMUM_UNCLEAR.
        ParsedSig noUnit = tablets("Take 1 tab daily x 3 days then 1 tab daily x 3 days. Max 100 per day.");
        assertThat(noUnit.suggestedQuantity()).isZero();
        assertThat(noUnit.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Multi-step calendar-dependent weekday schedule across steps.
        ParsedSig calOver = tablets(
                "Take 1 tab Mon Wed Fri x 1 week then 2 tabs Mon Wed Fri x 1 week. Max 5 tabs per week.");
        assertThat(calOver.suggestedQuantity()).isZero();
        assertThat(calOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Multi-step bare unstated max with strength doses (7 doses vs 14 tabs -> ambiguous).
        ParsedSig bareAmbig = SigParser.parse(
                "Take 100 mg daily x 4 days then 100 mg daily x 3 days. Max 10 per week.", tab50);
        assertThat(bareAmbig.suggestedQuantity()).isZero();
        assertThat(bareAmbig.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Multi-step with an initial once dose followed by daily maintenance.
        ParsedSig onceThenDaily = tablets("Take 2 tabs once then 1 tab daily x 6 days. Max 7 tabs per week.");
        assertThat(onceThenDaily.suggestedQuantity()).isZero();
        assertThat(onceThenDaily.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Multi-step where cross-step unit is not comparable (hourly patch mass max).
        ParsedSig patchMulti = SigParser.parse(
                "Apply 1 patch daily x 4 days then 1 patch daily x 3 days. Max 100 mcg per week.", patch25);
        assertThat(patchMulti.suggestedQuantity()).isZero();
        assertThat(patchMulti.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Multi-step with explicit dose counts (e.g. x 2 doses) and zero-length steps.
        assertThat(tablets("Take 1 tab daily x 2 doses then 1 tab daily x 2 doses. Max 5 tabs per week.")
                .suggestedQuantity()).isEqualTo(4);
        assertThat(tablets("Take 1 tab x 2 doses then 1 tab x 2 doses. Max 5 tabs.")
                .suggestedQuantity()).isEqualTo(4);

        // A PRN interval allows spacing the doses across the partial trailing week.
        ParsedSig everyTwoDaysPrn = tablets("Take 1 tab every 2 days PRN x 10 days, max 2 tabs per week");
        assertThat(everyTwoDaysPrn.suggestedQuantity()).isEqualTo(4);
        assertThat(everyTwoDaysPrn.atMost()).isTrue();

        // ProductDoseResolver PRN caps in grams, mL, counted, and bare unstated units.
        ParsedSig creamGramCap = SigParser.parse("Apply 1 g q6h PRN x 7 days, max 3 g per day", cream);
        assertThat(creamGramCap.suggestedQuantityText()).isEqualTo("21");
        assertThat(creamGramCap.atMost()).isTrue();

        ParsedSig liquidMlCap = SigParser.parse("Take 5 mL q4h PRN x 5 days, max 20 mL per day", liquid);
        assertThat(liquidMlCap.suggestedQuantityText()).isEqualTo("100");
        assertThat(liquidMlCap.atMost()).isTrue();

        ParsedSig liquidWrongCap = SigParser.parse("Take 5 mL q4h PRN x 5 days, max 2 tabs per day", liquid);
        assertThat(liquidWrongCap.suggestedQuantity()).isZero();

        ParsedSig tabUnstatedCap = tablets("Take 1 tab q4h PRN x 5 days, max 4 per day");
        assertThat(tabUnstatedCap.suggestedQuantity()).isEqualTo(20);
        assertThat(tabUnstatedCap.atMost()).isTrue();

        ParsedSig creamDoseCap = SigParser.parse("Apply 2 g q6h PRN x 5 days, max 2 doses per day", cream);
        assertThat(creamDoseCap.suggestedQuantityText()).isEqualTo("20");
        assertThat(creamDoseCap.atMost()).isTrue();

        ParsedSig creamCountedCap = SigParser.parse("Apply 2 g q6h PRN x 5 days, max 2 apps per day", cream);
        assertThat(creamCountedCap.suggestedQuantity()).isZero();
    }

    @Test
    void shouldDetectInteriorCrossStepWindowPeak_whenEveryThreeDaysMeetsDailyStep() {
        // Window [12, 26) spans days 12 & 15 of step 1 (2*5=10) plus days 16..25 of step 2 (10*2=20) = 30 > 29.
        ParsedSig over = tablets(
                "Take 5 tabs every 3 days x 16 days, then take 2 tabs daily x 12 days, max 29 tabs per 2 weeks");
        assertThat(over.suggestedQuantity()).isZero();
        assertThat(over.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig exact = tablets(
                "Take 5 tabs every 3 days x 16 days, then take 2 tabs daily x 12 days, max 30 tabs per 2 weeks");
        assertThat(exact.suggestedQuantity()).isEqualTo(54);
        assertThat(exact.noQuantityReason()).isNull();
    }

    @Test
    void shouldEnforceMaxima_forCyclesRepeatsDoseCountStepsAndOpenLastStep() {
        // Multi-cycle total exceeds whole-course maximum (10 * 3 = 30 > 20).
        ParsedSig cyclesOver = tablets("Take 1 tab daily x 10 days x 3 cycles, max 20 tabs");
        assertThat(cyclesOver.suggestedQuantity()).isZero();
        assertThat(cyclesOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Repeat in 12 hours exceeds both whole-course and daily maxima, while repeat in 14 days respects weekly max.
        ParsedSig repeatCourseOver = tablets("Take 2 tabs once, repeat in 12 hours, max 3 tabs");
        assertThat(repeatCourseOver.suggestedQuantity()).isZero();
        assertThat(repeatCourseOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig repeatDailyOver = tablets("Take 2 tabs once, repeat in 12 hours, max 3 tabs per day");
        assertThat(repeatDailyOver.suggestedQuantity()).isZero();
        assertThat(repeatDailyOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig repeatTwoWeeksWithin = tablets("Take 2 tabs once, repeat in 14 days, max 3 tabs per week");
        assertThat(repeatTwoWeeksWithin.suggestedQuantity()).isEqualTo(4);
        assertThat(repeatTwoWeeksWithin.noQuantityReason()).isNull();

        // Zero-length doseCount-only multi-step course exceeds whole-course maximum (6 + 6 = 12 > 10).
        ParsedSig doseCountOver = tablets("Take 3 tabs x 2 doses then 3 tabs x 2 doses. Max 10 tabs.");
        assertThat(doseCountOver.suggestedQuantity()).isZero();
        assertThat(doseCountOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Open last step with explicit Dispense must not bypass completed-prefix cross-step maximum check.
        ParsedSig openLastStepOver = tablets(
                "Take 5 tabs daily x 2 days then 5 tabs daily x 2 days then 1 tab daily. Dispense 100 tablets. Max 15 tabs per week.");
        assertThat(openLastStepOver.suggestedQuantity()).isZero();
        assertThat(openLastStepOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
    }

    @Test
    void shouldValidateMaxima_forBareInhalersOneDoseSitesAndDrugIn() {
        ProductContext inhaler = new ProductContext("AEROSOL", "100 mcg", "", "", false, "SALBUTAMOL 100 MCG");
        assertThat(SigParser.parse("Inhale 200 mcg BID x 7 days, max 4 daily", inhaler).suggestedQuantity())
                .isEqualTo(28);
        assertThat(SigParser.parse("Inhale 200 mcg BID x 7 days, max 2 daily", inhaler).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(SigParser.parse("Inhale 200 mcg BID x 7 days, max 1 daily", inhaler).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // ONE_DOSE accounts for bilateral sites, parallel overlapping steps, and large bare numbers without unit.
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        assertThat(SigParser.parse("Instill 2 drops OU BID x 7 days, max 2 drops per dose", eyeDrops)
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("1 drop right eye BID x 7 days and 1 drop left eye BID x 14 days, max 1 drop per dose",
                eyeDrops).noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(tablets("Take 1 tab BID x 7 days, max 500 per dose").noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Discrete ampoule/vial must not divide strength by container volume; per-1-mL concentration stays unclear.
        ProductContext ampoule = new ProductContext("SOLUTION", "300 mg/5 mL", "", "", false, "AMIODARONE 300 MG/5 ML");
        assertThat(SigParser.parse("Inject 1 ampoule BID x 3 days, max 300 mg daily", ampoule).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        ProductContext perMl = new ProductContext("SOLUTION", "50 mg/mL", "", "", false, "DRUG 50 MG/ML");
        assertThat(SigParser.parse("Inject 1 vial BID x 3 days, max 300 mg daily", perMl).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // Combination strength doses check both ingredients rather than ignoring dose.second().
        ProductContext combo = new ProductContext("TABLET", "5 mg / 325 mg", "", "", false, "PERCOCET 5/325 MG");
        assertThat(SigParser.parse("Take 5/325 mg QID x 7 days, max 1000 mg daily", combo).noQuantityReason())
                .isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(SigParser.parse("Take 5/325 mg QID x 7 days, max 15 mg daily", combo).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("Take 5/325 mg QID x 7 days, max 4 g daily", combo).suggestedQuantity())
                .isEqualTo(28);
    }

    @Test
    void shouldMatchTimetableBetweenMost_whenQueryingTimetablePrefixAcrossRanges() {
        Timetable additive = Schedule.on(java.util.Set.of(java.time.DayOfWeek.MONDAY,
                java.time.DayOfWeek.WEDNESDAY, java.time.DayOfWeek.FRIDAY)).timetable();
        Timetable.Prefix addPref = additive.prefix(35, java.time.DayOfWeek.TUESDAY);
        assertThat(addPref).isNotNull();
        assertThat(addPref.isAdditive()).isTrue();
        for (int from = 0; from <= 35; from++) {
            for (int to = from; to <= 35; to++) {
                assertThat(addPref.mostBetween(from, to))
                        .isEqualTo(additive.between(from, to, java.time.DayOfWeek.TUESDAY).most());
            }
        }

        Timetable capped = Schedule.daysAWeek(5).timetable();
        Timetable.Prefix capPref = capped.prefix(35, java.time.DayOfWeek.MONDAY);
        assertThat(capPref).isNotNull();
        assertThat(capPref.isAdditive()).isFalse();
        assertThat(capPref.onDay(-1)).isZero();
        assertThat(capPref.onDay(35)).isZero();
        for (int from = 0; from <= 35; from++) {
            for (int to = from; to <= 35; to++) {
                assertThat(capPref.mostBetween(from, to))
                        .isEqualTo(capped.between(from, to, java.time.DayOfWeek.MONDAY).most());
            }
        }
        assertThat(additive.prefix(-1, java.time.DayOfWeek.MONDAY)).isNull();
        assertThat(additive.prefix(Timetable.LONGEST.wholeValue() + 1, java.time.DayOfWeek.MONDAY)).isNull();
        assertThat(additive.prefix(35, null)).isNull();
        assertThat(new Timetable(java.util.List.of(new int[0]), java.util.Set.of(), 0, 1)
                .between(0, 1, null).most()).isZero();
    }

    @Test
    void shouldHandleFractionalNonAdditiveAndSimultaneousMaxima_andPreviewEdgeCases() {
        // Fractional rolling windows (hours / half-day repeats) + non-comparable fractional check.
        assertThat(tablets("Take 1 tab now, then 1 tab in 12 hours, then 1 tab q6h x 2 days, max 3 tabs daily")
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(tablets("Take 1 tab now, then 1 tab in 12 hours, then 1 tab q12h x 2 days, max 4 tabs daily")
                .suggestedQuantity()).isEqualTo(6);
        assertThat(tablets("Take 1 tab now, then 1 tab in 12 hours, then 1 tab q12h x 2 days, max 5 mL daily")
                .noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(tablets("Take 1 tab now, then 1 tab in 12 hours, then 1 tab every 2 days x 4 days, max 3 tabs daily")
                .suggestedQuantity()).isEqualTo(4);

        // Non-additive block-capped ActiveDose across steps (active window advancing, break, continue).
        assertThat(tablets("Take 1 tab 3 times weekly x 4 weeks then 1 tab daily x 2 weeks, max 5 tabs weekly")
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(tablets("Take 1 tab 3 times weekly x 4 weeks then 1 tab 3 times weekly x 2 weeks, max 5 tabs weekly")
                .suggestedQuantity()).isEqualTo(18);
        assertThat(tablets("Take 1 tab x 3 doses then 1 tab daily x 3 days, max 2 tabs daily")
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // Simultaneous ONE_DOSE checks: parallel eyes, disjoint times, disjoint weekdays, DOSE unit, non-comparable.
        ProductContext eye = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        assertThat(SigParser.parse("1 drop right eye BID x 7 days and 2 drops left eye BID x 7 days, max 2 drops per dose", eye)
                .noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(tablets("1 tab in the morning x 7 days and 1 tab at bedtime x 7 days, max 1 tab per dose")
                .suggestedQuantity()).isEqualTo(14);
        assertThat(tablets("1 tab on Mondays x 4 weeks and 1 tab on Tuesdays x 4 weeks, max 1 tab per dose")
                .suggestedQuantity()).isEqualTo(8);
        assertThat(tablets("1 tab BID x 7 days then 1 tab daily x 7 days, max 5 mL per dose")
                .noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        assertThat(tablets("1 tab BID x 7 days then 1 tab daily x 7 days, max 1 dose per dose")
                .suggestedQuantity()).isEqualTo(21);

        // Volume-measured suspension, combination second ingredient, and rectal enema concentration.
        ProductContext susp = new ProductContext("ORAL SUSPENSION", "250 mg / 5 mL", "mg/5mL", "", false, "AMOX");
        assertThat(SigParser.parse("Take 10 mL TID x 7 days, max 1000 mg daily", susp).noQuantityReason())
                .isEqualTo(NoQuantityReason.OVER_MAXIMUM);
        assertThat(SigParser.parse("Take 5 mL TID x 7 days, max 1000 mg daily", susp).suggestedQuantity())
                .isEqualTo(105);
        ProductContext unknownCombo = new ProductContext("TABLET", "", "", "", false, "TYLENOL 3");
        assertThat(SigParser.parse("Take 5/325 mg PO QID x 7 days, max 1000 mg daily", unknownCombo).noQuantityReason())
                .isEqualTo(NoQuantityReason.STRENGTH);
        ProductDoseResolver unknownResolver = new ProductDoseResolver(
                unknownCombo, ProductForm.of(unknownCombo), ProductStrength.NONE, SigReading.EMPTY, doubt -> {});
        assertThat(unknownResolver.drugIn(
                Dose.ofCombination(ExactAmount.of(5), ExactAmount.of(325), DoseUnit.MILLIGRAM),
                null, DoseUnit.MILLIGRAM, 1)).isEqualTo(ExactAmount.of(325));
        ProductContext enema = new ProductContext("RECTAL ENEMA", "100 mg / 60 mL", "mg/60mL", "", false, "MESALAMINE");
        assertThat(SigParser.parse("Insert 1 enema PR daily x 7 days, max 200 mg daily", enema).suggestedQuantity())
                .isEqualTo(7);

        // ConditionParser hold/skip edge cases & CourseCalculator repeat edge cases.
        assertThat(tablets("Take 1 tab daily x 7 days. Skip next week.").suggestedQuantity()).isEqualTo(7);
        assertThat(tablets("Hold the next dose. Take 1 tab daily x 7 days.").noQuantityReason())
                .isEqualTo(NoQuantityReason.UNREAD_TEXT);
        assertThat(tablets("Take 1 tab daily x 7 days. May skip tomorrow.").suggestedQuantity()).isEqualTo(7);
        assertThat(tablets("Take 1 tab daily x 7 days. Hold next dose before surgery.").suggestedQuantity())
                .isEqualTo(7);
        assertThat(tablets("Take 1 tab daily x 7 days. Skip 2 doses.").noQuantityReason())
                .isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(tablets("Take 1 tab daily x 7 days. Hold next 2 doses.").noQuantityReason())
                .isEqualTo(NoQuantityReason.MAY_CHANGE);
        assertThat(tablets("Take 1 tab daily x 5 days, repeat").suggestedQuantity()).isEqualTo(5);
        assertThat(tablets("Take 1 tab daily x 3 days, repeat x 50000 cycles").noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);

        // CourseCalculator conflicting weekday start days across sequential steps.
        assertThat(tablets("Take 1 tab daily x 3 days starting Monday then 1 tab daily x 3 days starting Monday")
                .noQuantityReason()).isEqualTo(NoQuantityReason.DAYS_OFF);

        // SigDispense.dispenseAmount boundary, ranged-daily, hourly/multi-day override, and stored-direction edge cases.
        assertThat(SigDispense.dispenseAmount(null)).isNull();
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ZERO, 1, "OD", null, ExactAmount.of(7), "D", null, null))).isNull();
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.of(7), "X", null, null))).isNull();
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.of(50000), "D", null, null))).isNull();
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "on Mon and Wed", null, ExactAmount.of(7), "D", null, null))).isNull();
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "BID-TID", ExactAmount.of(2), ExactAmount.of(7), "D", null, null)))
                .isEqualTo(ExactAmount.of(14));
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "Q4H", ExactAmount.of(6), ExactAmount.of(2), "D", null, null)))
                .isEqualTo(ExactAmount.of(12));
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "Q2D", ExactAmount.fraction(1, 2), ExactAmount.of(6), "D", null, null)))
                .isEqualTo(ExactAmount.of(3));
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, null, ExactAmount.of(1), ExactAmount.of(7), "D", "", null)))
                .isEqualTo(ExactAmount.of(7));
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.of(7), "D", "a".repeat(9000), null)))
                .isEqualTo(ExactAmount.of(7));
        assertThat(SigDispense.dispenseAmount(new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.of(7), "D",
                "Take 2 tabs daily x 3 days then 1 tab daily x 4 days", ProductContext.ofForm("TABLET"))))
                .isEqualTo(ExactAmount.of(7));
    }

    @Test
    void shouldEvaluateCrossStepAndFractionalWindows_whenValidatingMaximumCourse() {
        ProductContext tablet = ProductContext.ofForm("TABLET");
        ProductDoseResolver resolver = new ProductDoseResolver(
                tablet, ProductForm.of(tablet), ProductStrength.NONE, SigReading.EMPTY, doubt -> {});
        MaximumDoseValidator validator = new MaximumDoseValidator(resolver);

        Dose oneTab = Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.TABLET, false);
        Dose zeroTab = Dose.of(ExactAmount.ZERO, ExactAmount.ZERO, DoseUnit.TABLET, false);
        Dose fiveMl = Dose.of(ExactAmount.of(5), ExactAmount.of(5), DoseUnit.MILLILITRE, false);
        Dose strengthDose = Dose.of(ExactAmount.of(500), ExactAmount.of(500), DoseUnit.MILLIGRAM, false);
        UnitCount oneUnit = new UnitCount(ExactAmount.ONE, ExactAmount.ONE);
        UnitCount zeroUnit = new UnitCount(ExactAmount.ZERO, ExactAmount.ZERO);
        Schedule once = Schedule.once();
        Schedule q12h = Schedule.everyHours(12);
        Schedule q2d = Schedule.rate(1, 2);
        Schedule q36h = Schedule.everyHours(36);
        Schedule every5Min = Schedule.everyMinutes(5, 5);
        Schedule capTable = Schedule.daysAWeek(3);

        SigPhrase.Maximum max5Weekly = new SigPhrase.Maximum(ExactAmount.of(5), DoseUnit.TABLET, 7);
        SigPhrase.Maximum max4Daily = new SigPhrase.Maximum(ExactAmount.of(4), DoseUnit.TABLET, 1);
        SigPhrase.Maximum max1Dose = new SigPhrase.Maximum(ExactAmount.ONE, DoseUnit.TABLET, SigPhrase.Maximum.ONE_DOSE);
        SigPhrase.Maximum max2Bare = new SigPhrase.Maximum(ExactAmount.of(2), DoseUnit.UNSTATED, SigPhrase.Maximum.ONE_DOSE);

        // Empty spans and over-LONGEST horizon return null cleanly.
        assertThat(validator.checkCourse(java.util.List.of(), ExactAmount.ONE, max4Daily, java.time.DayOfWeek.MONDAY))
                .isNull();
        SigReading.Step simpleStep = new SigReading.Step(
                java.util.List.of(new SigReading.TimedDose(oneTab, q2d, null, false)),
                null, 0, null, false, null);
        assertThat(validator.checkCourse(
                java.util.List.of(new MaximumDoseValidator.StepSpan(simpleStep, ExactAmount.ZERO,
                        Timetable.LONGEST.plus(ExactAmount.ONE), java.util.List.of(oneUnit))),
                Timetable.LONGEST.plus(ExactAmount.ONE), max4Daily, java.time.DayOfWeek.MONDAY)).isNull();

        // Integer sweep with staggered non-additive ActiveDoses: null-schedule doseCount, capped Timetable.Prefix,
        // rate-without-prefix, null dose, zero dose, and every-few-minutes skip -> exercises active window advancing,
        // break on future start, continue on ended active, and all ActiveDose.administrationsIn branches.
        SigReading.Step stepNullSched = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(null, q2d, null, false),
                        new SigReading.TimedDose(oneTab, every5Min, null, false),
                        new SigReading.TimedDose(zeroTab, q2d, null, false),
                        new SigReading.TimedDose(oneTab, null, null, false)),
                null, 2, null, false, null);
        SigReading.Step stepCapped = new SigReading.Step(
                java.util.List.of(new SigReading.TimedDose(oneTab, capTable, null, false)),
                null, 0, null, false, null);
        SigReading.Step stepQ36h = new SigReading.Step(
                java.util.List.of(new SigReading.TimedDose(oneTab, q36h, null, false)),
                null, 0, null, false, null);
        java.util.List<MaximumDoseValidator.StepSpan> staggered = java.util.List.of(
                new MaximumDoseValidator.StepSpan(stepNullSched, ExactAmount.ZERO, ExactAmount.of(3),
                        java.util.List.of(oneUnit, oneUnit, zeroUnit, oneUnit)),
                new MaximumDoseValidator.StepSpan(stepCapped, ExactAmount.of(1), ExactAmount.of(20),
                        java.util.List.of(oneUnit)),
                new MaximumDoseValidator.StepSpan(stepQ36h, ExactAmount.of(2), ExactAmount.of(4),
                        java.util.List.of(oneUnit)),
                new MaximumDoseValidator.StepSpan(stepQ36h, ExactAmount.of(14), ExactAmount.of(28),
                        java.util.List.of(oneUnit)));
        assertThat(validator.checkCourse(staggered, ExactAmount.of(28), max5Weekly, java.time.DayOfWeek.MONDAY))
                .isEqualTo(SigDoubt.OVER_MAXIMUM);
        assertThat(validator.checkCourse(staggered, ExactAmount.of(28),
                new SigPhrase.Maximum(ExactAmount.of(12), DoseUnit.TABLET, 7), java.time.DayOfWeek.MONDAY)).isNull();

        // Fractional sweep: wLen > totalDays clamping, null dose, null schedule with doseCount, every-few-minutes,
        // non-hourly multi-day schedule (localFrom/localTo), and non-comparable fractional dose.
        SigReading.Step fracStep1 = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(null, once, null, false),
                        new SigReading.TimedDose(oneTab, once, null, false),
                        new SigReading.TimedDose(oneTab, every5Min, null, false)),
                null, 0, null, false, null);
        SigReading.Step fracStep2 = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(oneTab, q2d, null, false),
                        new SigReading.TimedDose(oneTab, null, null, false),
                        new SigReading.TimedDose(fiveMl, q12h, null, false)),
                null, 1, null, false, null);
        java.util.List<MaximumDoseValidator.StepSpan> fractional = java.util.List.of(
                new MaximumDoseValidator.StepSpan(fracStep1, ExactAmount.ZERO, ExactAmount.fraction(1, 2),
                        java.util.List.of(oneUnit, oneUnit, oneUnit)),
                new MaximumDoseValidator.StepSpan(fracStep2, ExactAmount.fraction(1, 2), ExactAmount.fraction(7, 2),
                        java.util.List.of(oneUnit, oneUnit, oneUnit)));
        assertThat(validator.checkCourse(fractional, ExactAmount.fraction(7, 2), max5Weekly, java.time.DayOfWeek.MONDAY))
                .isEqualTo(SigDoubt.MAXIMUM_NOT_COMPARABLE);

        // ONE_DOSE simultaneous sweep: null dose, disjoint isOnce starts, null schedule, and bare strength dose mode.
        SigReading.Step onceStep0 = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(null, once, null, false),
                        new SigReading.TimedDose(oneTab, once, null, false),
                        new SigReading.TimedDose(oneTab, null, null, false)),
                null, 0, null, false, null);
        SigReading.Step onceStep1 = new SigReading.Step(
                java.util.List.of(new SigReading.TimedDose(oneTab, once, null, false)),
                null, 0, null, false, null);
        assertThat(validator.checkCourse(java.util.List.of(
                        new MaximumDoseValidator.StepSpan(onceStep0, ExactAmount.ZERO, ExactAmount.of(2),
                                java.util.List.of(oneUnit, oneUnit, oneUnit)),
                        new MaximumDoseValidator.StepSpan(onceStep1, ExactAmount.ONE, ExactAmount.of(2),
                                java.util.List.of(oneUnit))),
                ExactAmount.of(2), max1Dose, java.time.DayOfWeek.MONDAY)).isNull();

        SigReading.Step bareStrengthStep = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(strengthDose, q12h, null, false),
                        new SigReading.TimedDose(strengthDose, q12h, null, false)),
                null, 0, null, false, null);
        assertThat(validator.checkCourse(java.util.List.of(
                        new MaximumDoseValidator.StepSpan(bareStrengthStep, ExactAmount.ZERO, ExactAmount.of(2),
                                java.util.List.of(oneUnit, oneUnit))),
                ExactAmount.of(2), max2Bare, java.time.DayOfWeek.MONDAY)).isNull();

        // Period LCM cap in windowsIn (19 * 23 = 437 > MAX_PERIOD_SWEEP 366).
        SigReading.Step coprimeStep = new SigReading.Step(
                java.util.List.of(
                        new SigReading.TimedDose(oneTab, Schedule.rate(1, 19), null, false),
                        new SigReading.TimedDose(oneTab, Schedule.rate(1, 23), null, false)),
                null, 0, null, false, null);
        assertThat(validator.check(coprimeStep, java.util.List.of(oneUnit, oneUnit), max4Daily,
                java.time.DayOfWeek.MONDAY)).isNull();
    }

    @Test
    void shouldValidateAllCombinationIngredientsAndUnifiedMultiStepMaxima_forB1B3AndM7() {
        // B1: single-strength dose on combination tablet must check EVERY ingredient against a mass maximum.
        ProductContext percocet = new ProductContext("TABLET", "5 mg 325 mg", "", "", false, "PERCOCET 5/325");
        ParsedSig apapOverDailyMax = SigParser.parse("Take 15 mg PO Q4H PRN, max 4000 mg/day, x 5 days", percocet);
        assertThat(apapOverDailyMax.suggestedQuantity()).isZero();
        assertThat(apapOverDailyMax.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        ParsedSig bothOverMax = SigParser.parse("Take 15 mg PO Q4H x 5 days, max 50 mg/day", percocet);
        assertThat(bothOverMax.suggestedQuantity()).isZero();
        assertThat(bothOverMax.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig bothWithinMax = SigParser.parse("Take 5 mg PO BID x 5 days, max 4000 mg/day", percocet);
        assertThat(bothWithinMax.suggestedQuantity()).isEqualTo(10);
        assertThat(bothWithinMax.noQuantityReason()).isNull();

        // B1: single-strength dose on liquid combination suspension checks both ingredients.
        ProductContext amoxClav = new ProductContext("SUSPENSION", "250mg/62.5mg per 5 mL", "", "", false, "AMOX-CLAV");
        ParsedSig suspAmbigMax = SigParser.parse("Take 500 mg PO TID x 5 days, max 1000 mg/day", amoxClav);
        assertThat(suspAmbigMax.suggestedQuantity()).isZero();
        assertThat(suspAmbigMax.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        ParsedSig suspWithinMax = SigParser.parse("Take 500 mg PO BID x 5 days, max 2000 mg/day", amoxClav);
        assertThat(suspWithinMax.suggestedQuantityText()).isEqualTo("100");
        assertThat(suspWithinMax.noQuantityReason()).isNull();

        // M7: unified StepSpan engine checks zero-length doseCount-only steps and multi-step single-dose maxima.
        ParsedSig zeroLengthDailyOver = tablets("Take 3 tabs x 2 doses then 3 tabs x 2 doses. Max 5 tabs per day.");
        assertThat(zeroLengthDailyOver.suggestedQuantity()).isZero();
        assertThat(zeroLengthDailyOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        ParsedSig multiStepSingleDoseOver = tablets(
                "Take 1 tab daily x 3 days then 2 tabs q6h PRN x 3 days, max 1 tab per day");
        assertThat(multiStepSingleDoseOver.suggestedQuantity()).isZero();
        assertThat(multiStepSingleDoseOver.noQuantityReason()).isEqualTo(NoQuantityReason.OVER_MAXIMUM);

        // B3: extreme day numbers, overflowing period multiplications, and huge exponents fail closed without OOM/wrap.
        assertThat(tablets("Take 1 tab on day 2147483647").suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tab every 1000000000 weeks x 7 days").suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tab every 620000000 weeks x 7 days").suggestedQuantity()).isZero();
        assertThat(tablets("Take 1 tab every 500000000 months x 30 days").suggestedQuantity()).isZero();
        assertThat(SigDispense.durationCoveredBy("1e100000000", ExactAmount.ONE, "OD", "D")).isNull();
    }

    @Test
    void shouldEnforceWholeCourseAndMultiMaxima_whenParsingComplexCourses() {
        // 4a: bare whole-course max without unit must check the full course rather than 1-day rolling window.
        ParsedSig bareWholeCourse = tablets("Take 1 tab BID x 7 days, max 10");
        assertThat(bareWholeCourse.suggestedQuantity()).isZero();
        assertThat(bareWholeCourse.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);

        // 4b: simultaneous periodic PRN maxima use joint bottom-up DP (max 3/day + max 10/week over 10d = 19, not 20).
        ParsedSig jointPrn = tablets("Take 1 tab q4h PRN, max 3 tabs/day, max 10 tabs/week x 10 days");
        assertThat(jointPrn.suggestedQuantity()).isEqualTo(19);
        assertThat(jointPrn.atMost()).isTrue();
        ParsedSig jointPrn20 = tablets("Take 1 tab q4h PRN, max 4 tabs/day, max 10 tabs/week x 10 days");
        assertThat(jointPrn20.suggestedQuantity()).isEqualTo(20);
        // Non-periodic max (limit.days() == 0) still emits OVER_MAXIMUM on PRN when exceeded.
        ParsedSig nonPeriodicPrn = tablets("Take 1 tab q4h PRN, max 10 tabs x 10 days");
        assertThat(nonPeriodicPrn.suggestedQuantity()).isZero();
        assertThat(nonPeriodicPrn.noQuantityReason()).isEqualTo(NoQuantityReason.MAXIMUM_UNCLEAR);
        // Stack-safe at 3,660-day upper bound.
        ParsedSig longJointPrn = tablets("Take 1 tab q4h PRN, max 2 tabs/day, max 10 tabs/week x 3660 days");
        assertThat(longJointPrn.suggestedQuantity()).isEqualTo(5230);

        // 4c: 3-step taper with adjacent comma-separated restatement withholds quantity.
        ParsedSig threeStepDuplicate = tablets("Take 1 tab BID x 7 days, 2 tabs daily x 7 days, 1 tab daily x 7 days");
        assertThat(threeStepDuplicate.suggestedQuantity()).isZero();
        assertThat(threeStepDuplicate.noQuantityReason()).isEqualTo(NoQuantityReason.LENGTH_UNCLEAR);

        // 5b (D2 Option 1): multi-cycle with explicit daysOff includes rest days; unstated gap leaves duration 0.
        ParsedSig multiStepCyclesWithRest = tablets(
                "Take 1 tab BID x 5 days then 1 tab daily x 5 days, 4 days off x 3 cycles");
        assertThat(multiStepCyclesWithRest.suggestedQuantity()).isEqualTo(45);
        assertThat(multiStepCyclesWithRest.duration()).isEqualTo("42");
        assertThat(multiStepCyclesWithRest.durationUnit()).isEqualTo("D");

        ParsedSig unstatedGapCycles = tablets("Take 1 tab daily x 5 days x 3 cycles");
        assertThat(unstatedGapCycles.suggestedQuantity()).isEqualTo(15);
        assertThat(unstatedGapCycles.duration()).isEqualTo("0");

        // Open repeat (cycles == 0 && daysOff > 0) keeps single-step course duration.
        ParsedSig openRepeat = tablets("Take 1 tab daily x 21 days, 7 days off");
        assertThat(openRepeat.duration()).isEqualTo("21");
        assertThat(openRepeat.durationUnit()).isEqualTo("D");
    }

    private static ParsedSig tablets(String directions) {
        return SigParser.parse(directions, ProductContext.ofForm("TABLET"));
    }
}
