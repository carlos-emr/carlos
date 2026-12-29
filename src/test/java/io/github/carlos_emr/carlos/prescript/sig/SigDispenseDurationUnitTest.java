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
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for saved-code dispensing calculations in {@link SigDispense} and {@link DispenseCountParser}: what the
 * prescription card and the printed footer work out from a saved prescription.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Dispensing: lengths and counts of a saved prescription")
class SigDispenseDurationUnitTest {

    private static final int COURSE_DAYS = 84;
    private static final String COURSE = "Take 1 tablet PO every 8 hours for 7 days. ";

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(value = {"D, 1", "w, 7", "' M ', 30", "Y, 0", "'', 0", ", 0"})
    void shouldKnowTheDays_inASavedUnitOfLength(String unit, double days) {
        assertThat(SigDispense.daysInDurationUnit(unit)).isEqualTo(days);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(value = {"OD, 1", "bid, 2", "TID, 3", "QID, 4", "Q4H, 6", "Q4-6H, 6", "Q1Week, 0.14285714285714285",
        "QHS, 1", "every 2 days, 0.5", "BID 3 days weekly, 0.8571428571428571", "stat, 0", "nonsense, 0", "'', 0", ", 0"})
    void shouldKnowTheDosesADay_forASavedCode(String code, double doses) {
        assertThat(SigDispense.dosesPerDay(code)).isEqualTo(doses);
    }

    @Test
    void shouldPreserveTheWeekdayRestriction_whenTheCodeAloneLosesIt() {
        ParsedSig named = parse("1 tab every Monday for 10 days starting Tuesday");
        ParsedSig weekly = parse("1 tab every week for 10 days");

        assertThat(named.frequencyCode()).isEqualTo(weekly.frequencyCode());
        assertThat(named.calendarDependent()).isTrue();
        assertThat(named.suggestedQuantity()).isOne();
        assertThat(named.suggestionSites()).isZero();
        assertThat(weekly.calendarDependent()).isFalse();
        assertThat(weekly.suggestedQuantity()).isEqualTo(2);
        assertThat(weekly.suggestionSites()).isOne();
    }

    @Test
    void shouldPermitWholeWeeksButNotPartialWeeks_whenConvertingFromARestrictedSchedule() {
        String base = "Take 1 tab on Mon and Tue";
        assertThat(parse(base).suggestionSites()).isOne();
        assertThat(parse(base + " for 14 days").suggestionSites()).isOne();
        assertThat(parse(base + " for 10 days").suggestionSites()).isZero();
        assertThat(parse(base + " for 10 days starting Monday").suggestionSites()).isZero();
    }

    @Test
    void shouldRequireCompletePeriodsForAWeekdayPattern_evenWithAFractionalDose() {
        String frequency = "BID 2 days weekly";
        ExactAmount dose = ExactAmount.parse("1/3");
        assertThat(SigDispense.wholeWeeksCoveredBy(new BigDecimal("4.0"), dose, frequency)).isEqualTo("3");
        assertThat(SigDispense.wholeWeeksCoveredBy(new BigDecimal("3.9"), dose, frequency)).isNull();
        assertThat(SigDispense.wholeWeeksCoveredBy(BigDecimal.ZERO, dose, frequency)).isNull();
        assertThat(SigDispense.wholeWeeksCoveredBy(BigDecimal.ONE, dose, "BID")).isNull();
    }

    /**
     * Every code that is saved for a direction means the same when it is read back, and it can be converted exactly
     * when the direction offers places to multiply by: the card asks {@link SigDispense} for a length only then.
     */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"daily", "once a day", "BID", "TID", "QID", "5 times daily", "every hour", "every 4 hours",
        "every 4-6 hours", "q6h", "q8h", "q12h", "every 5 hours", "every 36 hours", "every 72 hours", "every other day",
        "every 3 days", "every 10 days", "weekly", "twice weekly", "3 times a week", "every 2 weeks", "every 3 weeks",
        "every 4 weeks", "monthly", "every 3 months", "twice monthly", "on Mon, Wed and Fri", "on Sundays",
        "on weekdays", "5 days per week", "10 days per month", "at bedtime", "in the morning", "at noon", "at 8 am",
        "in the morning and at bedtime", "at 8 am and 8 pm", "at 8 am, noon and 8 pm", "with breakfast and supper",
        "BID on Mon and Thu", "TID every other day", "BID 5 days a week", "at bedtime every other day",
        "every other week", "BID every other week", "twice weekly every other week", "every other week on Monday",
        "weekly on Sunday", "1 to 2 times daily", "od-bid", "BID or TID", "2-3 times a week", "every 1-2 weeks",
        "21 days on, 7 days off", "BID 14 days on 7 days off", "days 1 to 5 of each month", "weekly 3 weeks on, 1 off",
        "TID and at bedtime"})
    void shouldReadASavedCodeBack_asTheSameSchedule(String words) {
        ParsedSig written = parse("Take 1 tab " + words + " x " + COURSE_DAYS + " days");
        ParsedSig saved = parse("1 tab " + written.frequencyCode() + " x " + COURSE_DAYS + " days");

        assertThat(written.suggestedQuantity()).isPositive();
        assertThat(saved.suggestedQuantity()).as("quantity for %s", written.frequencyCode())
                .isEqualTo(written.suggestedQuantity());
        assertThat(saved.frequencyCode()).isEqualTo(written.frequencyCode());

        String covered = SigDispense.durationCoveredBy(Integer.toString(written.suggestedQuantity()),
                ExactAmount.ONE, written.frequencyCode(), "D");
        assertThat(covered == null).as("no conversion").isEqualTo(written.suggestionSites() == 0);
        if (covered != null) {
            assertThat(Integer.parseInt(covered)).isBetween(COURSE_DAYS, COURSE_DAYS + 90);
        }
    }

    /**
     * Direct standalone decoding in {@link SigDispense#scheduleOf(String)} must agree with full phrase-grammar parsing
     * of {@code "1 tab " + code} across every distinct saved frequency code in the answer key.
     */
    @Test
    void shouldDecodeEverySavedFrequencyCodeDirectly_acrossEntireAnswerKey() throws IOException {
        Set<String> codes = new LinkedHashSet<>();
        for (Path file : SigAnswerTable.files("answer-key")) {
            for (SigAnswerTable.Row row : SigAnswerTable.rows(file)) {
                String code = row.get("frequency");
                if (code != null && !code.isBlank() && !SigAnswerTable.NONE.equals(code)) {
                    codes.add(code);
                }
            }
        }
        assertThat(codes).hasSizeGreaterThanOrEqualTo(100);
        for (String code : codes) {
            Schedule direct = SigDispense.scheduleOf(code);
            SigTokens tokens = SigParser.tokenize("1 tab " + code, ProductContext.ofForm("TABLET"),
                    ProductStrength.NONE);
            SigReading reading = SigStepComposer.compose(SigPhraseParser.parse(tokens, ProductForm.of("TABLET")));
            Schedule viaFullParse = reading.steps().size() == 1 ? reading.steps().getFirst().schedule() : null;
            Schedule expected = viaFullParse != null && viaFullParse.isConvertible() ? viaFullParse : null;
            if (expected == null) {
                assertThat(direct).as("non-convertible code '%s'", code).isNull();
            } else {
                assertThat(direct).as("convertible code '%s'", code).isNotNull();
                assertThat(direct.times()).as("times for '%s'", code).isEqualTo(expected.times());
                assertThat(direct.days()).as("days for '%s'", code).isEqualTo(expected.days());
                assertThat(direct.isHourly()).as("hourly for '%s'", code).isEqualTo(expected.isHourly());
                assertThat(direct.calendarDependent()).as("calendarDependent for '%s'", code)
                        .isEqualTo(expected.calendarDependent());
                assertThat(direct.code()).as("canonical code for '%s'", code).isEqualTo(expected.code());
            }
        }
    }

    @ParameterizedTest(name = "{0} of {1}, {2} -> {3} {4}")
    @CsvSource(value = {"30, 1, OD, 30, D", "30, 1, BID, 15, D", "28, 2, TID, 4, D", "12, 1, Q1Week, 12, W",
        "13, 1, Q1Week, 91, D", "5, 1, every 2 days, 10, D", "60, 1, OD, 2, M", "7, 0.5, OD, 14, D"})
    void shouldRoundALengthDown_whenAQuantityIsConverted(String quantity, String dose, String code, String length,
            String unit) {
        assertThat(SigDispense.durationCoveredBy(quantity, ExactAmount.parse(dose), code, unit))
                .isEqualTo(length);
        assertThat(SigDispense.durationCoveredBy(new BigDecimal(quantity), new BigDecimal(dose), code, unit))
                .isEqualTo(length);
    }

    @ParameterizedTest(name = "{0} -> {2} days")
    @CsvSource(delimiter = '|', value = {
        "Take 1 tablet twice daily for 3 doses   | 3 | 2",
        "Take 1 tablet every 8 hours for 5 doses | 5 | 2",
        "Take 1 tablet every 5 hours for 6 doses | 6 | 2",
        "Take 2 tablets TID x 2 doses            | 4 | 1",
        "Take 1 tablet BID x 4 doses             | 4 | 2"
    })
    void shouldIncludeTheLastTreatmentDay_whenTheNumberOfDosesIsWritten(String text, int quantity, String days) {
        assertThat(parse(text).suggestedQuantity()).isEqualTo(quantity);
        assertThat(SigParser.lengthCoveredBy(text, ProductContext.ofForm("TABLET"), BigDecimal.valueOf(quantity)))
                .isEqualTo(new SigParser.Length(days, "D"));
    }

    @Test
    void shouldStillEstimateWholeDaysOnly_whenTheDoseCountIsNotWritten() {
        assertThat(SigParser.lengthCoveredBy("Take 1 tablet every 8 hours", ProductContext.ofForm("TABLET"),
                BigDecimal.valueOf(5))).isEqualTo(new SigParser.Length("1", "D"));
    }

    /** A third of a tablet is stored as {@code 0.33333334}, which must not lose the last day. */
    @ParameterizedTest(name = "{0} of {1}, {2} -> {3} days")
    @CsvSource({"10, 0.33333334, OD, 30", "100, 0.33333334, TID, 100", "10, 0.6666667, OD, 15", "20, 0.7, OD, 28",
        "9.99, 0.33333334, OD, 29"})
    void shouldCoverTheWholeCourse_whenAStoredDoseIsRounded(String quantity, String dose, String code, String days) {
        assertThat(SigDispense.durationCoveredBy(new BigDecimal(quantity), new BigDecimal(dose), code, "D"))
                .isEqualTo(days);
    }

    @Test
    void shouldAnswerNothing_whenALengthCannotBeWorkedOut() {
        assertThat(SigDispense.durationCoveredBy("30", ExactAmount.ONE, "stat", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy("30", ExactAmount.ZERO, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy("30", ExactAmount.ONE, "OD", "")).isNull();
        assertThat(SigDispense.durationCoveredBy(null, ExactAmount.ONE, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy((BigDecimal) null, BigDecimal.ONE, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy(BigDecimal.TEN, BigDecimal.ZERO, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy("30 tabs", ExactAmount.ONE, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy("-30", ExactAmount.ONE, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy(new BigDecimal("-10"), BigDecimal.ONE, "OD", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy("0", ExactAmount.ONE, "OD", "D")).isEqualTo("0");
    }

    @Test
    void shouldRejectOversizedFrequencyCodes_inConstantTime() {
        String oversized = "x ".repeat(1_000);
        assertThat(SigDispense.dosesPerDay(oversized)).isZero();
        assertThat(SigDispense.durationCoveredBy("30", ExactAmount.ONE, oversized, "D")).isNull();
        assertThat(SigDispense.wholeWeeksCoveredBy(BigDecimal.TEN, ExactAmount.ONE, oversized)).isNull();
    }

    @Test
    void shouldKnowUnits_thatAStrengthCanBePer() {
        assertThat(SigDispense.isCountedForm("Tablet")).isTrue();
        assertThat(SigDispense.isCountedForm("puffs")).isTrue();
        assertThat(SigDispense.isCountedForm("mL")).isFalse();
        assertThat(SigDispense.isCountedForm(null)).isFalse();
    }

    // ---- a count written for the pharmacy

    /** The course above comes to 21 tablets; an order for 7 contradicts it and an order for 21 does not. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Mitte 7 tablets.", "Disp 7 tablets.", "Disp. 7 tablets.", "Qty 7 tablets.",
        "Qty: 7 tablets.", "Disp: 7 tablets.", "Quantity 7 tablets.", "Dispense: 7 tablets", "Dispense 7 tabs",
        "Dispense 7 tablets (no refills).", "Dispense 7 tablets total.", "Dispense 7 tablets with no refills.",
        "Dispense 7 tablets with 2 refills", "Dispense 7 tablets, no refills", "Dispense 7 tablets for 7 days"})
    void shouldFindAConflict_whenACompleteOrderSaysAnotherCount(String order) {
        assertThat(DispenseCountParser.conflicts(COURSE + order, new BigDecimal("21"), null)).isTrue();
        assertThat(DispenseCountParser.conflicts(COURSE + order, new BigDecimal("21.0"), "tabs")).isTrue();
        assertThat(DispenseCountParser.conflicts(COURSE + order, new BigDecimal("7.0"), null)).isFalse();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Mitte 7 tablets weekly.", "Dispense 7 tablets per week.", "Dispense 7 bottles",
        "Dispense 7", "Dispense 2 tablets for travel", "Disp #7 tabs", "Take with food.", ""})
    void shouldFindNoConflict_whenTheOrderSaysSomethingElse(String order) {
        assertThat(DispenseCountParser.conflicts(COURSE + order, new BigDecimal("21"), null)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Qty: 1/2 tablet", "Quantity: 0.5 tablet", "Quantity: half tablet"})
    void shouldNotBlockACourse_whenTheQuantityLabelIntroducesAFractionalDose(String dose) {
        String text = dose + ". Take daily for 60 days.";
        assertThat(SigParser.parse(text, ProductContext.ofForm("TABLET")).suggestedQuantity()).isEqualTo(30);
        assertThat(DispenseCountParser.conflicts(text, new BigDecimal("30"), null)).isFalse();
    }

    @Test
    void shouldStillCheckAnExplicitFractionalDispenseOrder() {
        assertThat(DispenseCountParser.conflicts("Dispense 1/2 tablet.", BigDecimal.ONE, null)).isTrue();
        assertThat(DispenseCountParser.conflicts("Dispense 7 tablets only per week", BigDecimal.TEN, null)).isFalse();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Take 1/2 tablet once. Dispense 1/2 tablet               | 0.5",
        "Take 1/2 tablet daily x 7 days. Dispense 3.5 tablets    | 3.5",
        "Take 1/2 tablet daily x 7 days. Dispense 3.5            | 3.5",
        "Take 1/2 tablet daily x 7 days. Dispense 4              | 4"})
    void shouldSuggestTheExactOrder_andRejectAnotherSingleFill(String text, String expected) {
        ProductContext tablet = ProductContext.ofForm("TABLET");
        ParsedSig parsed = SigParser.parse(text, tablet);
        assertThat(parsed.suggestedQuantityText()).isEqualTo(expected);
        assertThat(parsed.noQuantityReason()).isNull();
        BigDecimal suggested = new BigDecimal(parsed.suggestedQuantityText());
        assertThat(DispenseCountParser.conflicts(text, suggested, null)).isFalse();
        assertThat(SigParser.parse(text, tablet, suggested).saveBlocker()).isNull();
        assertThat(SigParser.parse(text, tablet, BigDecimal.TEN).saveBlocker())
                .isEqualTo(SigClarification.DISPENSING);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Take 1/3 tablet once. Dispense 1/3 tablet",
        "As directed. Dispense 0.0000001 tablet"})
    void shouldWithholdAnOrder_thatCannotBeShownExactly(String text) {
        ParsedSig parsed = parse(text);
        assertThat(parsed.suggestedQuantity()).isZero();
        assertThat(parsed.suggestedQuantityText()).isEmpty();
        assertThat(parsed.noQuantityReason()).isEqualTo(NoQuantityReason.UNCLEAR);
        assertThat(parsed.saveBlocker()).isNull();
    }

    @Test
    void shouldStillRoundUpAnInferredTabletSupply_andLeaveMeasuredQuantitiesOutOfCountChecks() {
        assertThat(parse("Take 1/2 tablet daily x 7 days").suggestedQuantityText()).isEqualTo("4");
        assertThat(parse("Take 1/3 tablet once").suggestedQuantityText()).isEqualTo("1");
        ParsedSig syrup = SigParser.parse("Take 3.5 mL once. Dispense 3.5",
                ProductContext.ofForm("SYRUP"), BigDecimal.TEN);
        assertThat(syrup.saveBlocker()).isNull();
        assertThat(syrup.suggestedQuantityText()).isEqualTo("3.5");
        assertThat(syrup.quantityUnit()).isEqualTo("mL");
    }

    @Test
    void shouldFindNoConflict_whenThereIsNothingToCompare() {
        String order = COURSE + "Dispense 7 tablets.";

        assertThat(DispenseCountParser.conflicts(order, new BigDecimal("21"), "mL")).as("another unit").isFalse();
        assertThat(DispenseCountParser.conflicts(order, null, "tabs")).as("no quantity").isFalse();
        assertThat(DispenseCountParser.conflicts(null, BigDecimal.TEN, "tabs")).as("no directions").isFalse();
        assertThat(DispenseCountParser.conflicts(order + " again".repeat(2_000), BigDecimal.TEN, "tabs"))
                .as("too long to read").isFalse();
    }

    @Test
    void shouldFindAConflict_whenOneOfSeveralOrdersDiffers() {
        assertThat(DispenseCountParser.conflicts("Dispense 21 tablets. Dispense 7 tablets.", new BigDecimal("21"),
                "tablets")).isTrue();
    }

    @Test
    void shouldFindAConflict_whenUnitIsBlank() {
        assertThat(DispenseCountParser.conflicts("Dispense 30 tablets", BigDecimal.TEN, "")).isTrue();
        assertThat(DispenseCountParser.conflicts("Dispense 30 tablets", BigDecimal.TEN, "   ")).isTrue();
        assertThat(DispenseCountParser.conflicts("Dispense 30 tablets", new BigDecimal("30"), "   ")).isFalse();
    }

    @Test
    void shouldEnforceLengthCoveredByGuards_whenComputingDurationPrecisionAndUnits() {
        // 5a: null product, customNote, and product with quantity unit fail closed cleanly.
        assertThat(SigParser.lengthCoveredBy("1 tab BID", null, BigDecimal.TEN)).isNull();
        ProductContext customNote = new ProductContext("TABLET", "", "", "", true, "NOTE");
        assertThat(SigParser.lengthCoveredBy("1 tab BID", customNote, BigDecimal.TEN)).isNull();
        ProductContext bottled = new ProductContext("SOLUTION", "", "", "bottle", false, "MED");
        assertThat(SigParser.lengthCoveredBy("5 mL BID", bottled, BigDecimal.TEN)).isNull();
        // 5a: biweekly weekday schedule uses 14-day LCM granularity.
        SigParser.Length biweekly = SigParser.lengthCoveredBy("1 tab on Mon, Wed and Fri every other week",
                ProductContext.ofForm("TABLET"), BigDecimal.valueOf(6));
        assertThat(biweekly).isEqualTo(new SigParser.Length("4", "W"));
        SigParser.Length biweeklySingle = SigParser.lengthCoveredBy("1 tab every 2 weeks on Monday",
                ProductContext.ofForm("TABLET"), BigDecimal.valueOf(6));
        assertThat(biweeklySingle).isEqualTo(new SigParser.Length("12", "W"));
        // 5a: cycles/daysOff rejected in lengthCoveredBy.
        assertThat(SigParser.lengthCoveredBy("1 tab daily, 7 days off",
                ProductContext.ofForm("TABLET"), BigDecimal.valueOf(28))).isNull();

        // 5d: exact terminating decimals up to 6 decimal places.
        ParsedSig fourDecimals = SigParser.parse("Take 0.0625 mL daily x 1 day",
                ProductContext.ofForm("ORAL SOLUTION"));
        assertThat(fourDecimals.suggestedQuantityText()).isEqualTo("0.0625");
        ParsedSig sixDecimals = SigParser.parse("Take 0.015625 mL daily x 1 day",
                ProductContext.ofForm("ORAL SOLUTION"));
        assertThat(sixDecimals.suggestedQuantityText()).isEqualTo("0.015625");

        // 5h: wholeWhenNearly caps rounding tolerance at 0.01 (never silently rounds 99999.95 -> 100000).
        assertThat(SigDispense.durationCoveredBy(new BigDecimal("99999.995"), BigDecimal.ONE, "OD", "D"))
                .isEqualTo("100000");
        assertThat(SigDispense.durationCoveredBy(new BigDecimal("99999.95"), BigDecimal.ONE, "OD", "D"))
                .isEqualTo("99999");
        assertThat(SigDispense.durationCoveredBy(new BigDecimal("9.999995"), BigDecimal.ONE, "OD", "D"))
                .isEqualTo("10");
        assertThat(SigDispense.durationCoveredBy(new BigDecimal("9.995"), BigDecimal.ONE, "OD", "D"))
                .isEqualTo("9");

        // 5g: expanded canonical dispensing unit normalization.
        assertThat(DoseUnit.comparableDispensingUnit("doses")).isEqualTo("dose");
        assertThat(DoseUnit.comparableDispensingUnit("teaspoonfuls")).isEqualTo("tsp");
        assertThat(DoseUnit.comparableDispensingUnit("tablespoonfuls")).isEqualTo("tbsp");
        assertThat(DoseUnit.comparableDispensingUnit("milliequivalents")).isEqualTo("meq");
        assertThat(DoseUnit.comparableDispensingUnit("millimoles")).isEqualTo("mmol");
        assertThat(DoseUnit.comparableDispensingUnit("strips")).isEqualTo("strip");
        assertThat(DoseUnit.comparableDispensingUnit("amp")).isEqualTo("ampoule");
        assertThat(DoseUnit.comparableDispensingUnit("ampules")).isEqualTo("ampoule");
        assertThat(DoseUnit.comparableDispensingUnit("ampoules")).isEqualTo("ampoule");
    }

    @Test
    void shouldFailClosedOnOutOfBoundsAmounts_acrossDurationWeeksAndDispenseConflicts() {
        BigDecimal huge = new BigDecimal("1E500");
        BigDecimal tiny = new BigDecimal("1E-500");
        BigDecimal minScale = BigDecimal.valueOf(1, Integer.MIN_VALUE);

        assertThat(SigParser.lengthCoveredBy("1 tab BID", ProductContext.ofForm("TABLET"), huge)).isNull();
        assertThat(SigParser.lengthCoveredBy("1 tab BID", ProductContext.ofForm("TABLET"), minScale)).isNull();

        assertThat(SigDispense.durationCoveredBy(huge, BigDecimal.ONE, "BID", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy(BigDecimal.TEN, tiny, "BID", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy(minScale, BigDecimal.ONE, "BID", "D")).isNull();
        assertThat(SigDispense.durationCoveredBy(BigDecimal.TEN, minScale, "BID", "D")).isNull();

        assertThat(SigDispense.wholeWeeksCoveredBy(huge, ExactAmount.ONE, "Q1Week")).isNull();
        assertThat(SigDispense.wholeWeeksCoveredBy(minScale, ExactAmount.ONE, "Q1Week")).isNull();

        assertThat(DispenseCountParser.conflicts("Take 1 tab BID x 7 days", huge, "tabs")).isFalse();
        assertThat(DispenseCountParser.conflicts("Dispense 30 tablets", huge, "tabs")).isTrue();
        assertThat(DispenseCountParser.conflicts("Dispense 30 tablets", minScale, "tabs")).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "once weekly for 1 year    | 312",
        "once weekly for 365 days  | 318",
        "every 7 days for 1 year   | 318",
        "every 26 weeks for 1 year | 12"
    })
    void shouldKeepTheWrittenCourse_whenPreviewingAnUnchangedDuration(String timing, int expected) {
        String directions = "Take 6 tablets " + timing;
        ParsedSig card = parse(directions);
        SigDispense.DispenseRequest preview = new SigDispense.DispenseRequest(
                card.maxDose(), card.suggestionSites(), card.frequencyCode(), null,
                ExactAmount.parse(card.duration()), card.durationUnit(), directions, ProductContext.ofForm("TABLET"));

        assertThat(card.suggestedQuantity()).isEqualTo(expected);
        assertThat(SigDispense.dispenseAmount(preview)).isEqualTo(ExactAmount.of(expected));
    }

    @Test
    void shouldUseTheEditedDuration_whenTheStoredCourseWasAYear() {
        SigDispense.DispenseRequest preview = new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "Q1Week", null, ExactAmount.of(28), "D",
                "Take 1 tablet weekly for 1 year", ProductContext.ofForm("TABLET"));

        assertThat(SigDispense.dispenseAmount(preview)).isEqualTo(ExactAmount.of(4));
    }

    @Test
    void shouldIgnoreDoubtfulStoredDirections_whenComputingLegacyDispenseAmount() {
        // Doubtful stored directions must not override the schedule basis for a fractional-day preview.
        SigDispense.DispenseRequest cleanQ24h = new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.parse("1.5"), "D",
                "Take 1 tab q24h", ProductContext.ofForm("TABLET"));
        SigDispense.DispenseRequest doubtfulQ24h = new SigDispense.DispenseRequest(
                ExactAmount.ONE, 1, "OD", null, ExactAmount.parse("1.5"), "D",
                "Take 1 tab q24h, increase as tolerated", ProductContext.ofForm("TABLET"));
        // Clean Q24H is hourly (1.5 days -> ceil = 2), whereas doubtful directions fall back to OD (daily rate = 1.5).
        assertThat(SigDispense.dispenseAmount(cleanQ24h).sameValue(ExactAmount.of(2))).isTrue();
        assertThat(SigDispense.dispenseAmount(doubtfulQ24h).sameValue(ExactAmount.parse("1.5"))).isTrue();
    }

    @Test
    void shouldMatchSimpleCatalogStrengthUnits_whenParsingAttachedSpacedAndConcentrationDosages() {
        // Attached-unit DrugRef monograph formats (e.g. from RxWriteScriptController.createNewRx) and spaced forms.
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "mg")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500 mg", "mg", "MG")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("1.0g", "g", "g")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("1.0g", "g", "gm")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("25.0mcg", "micg", "\u00B5g")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("875.0mg 125.0mg", "mg", "milligrams")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500 mg / 125 mg", "mg", "mg")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("1000.0unit", "units", "Units")).isTrue();

        // Concentrations (both attached and spaced), percentage strengths, hourly patches, and zero/mismatched units fail closed.
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("250.0mg/5.0ml", "mg", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("250 mg / 5 mL", "mg", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("100 units/mL", "units", "Units")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("100 units / mL", "units", "Units")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("25.0mcg/hr", "mcg", "mcg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("1%", "%", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("100%", "%", "g")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("0 mg", "mg", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("5 mg", "mg", "Units")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "g")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg ".repeat(1200), "mg", "mg")).isFalse();

        // Blank dosage falls back to catalogUnit; non-simple catalogUnit or doseUnit returns false.
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("", "micg", "\u00B5g")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit(null, "mg", "mg")).isTrue();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("", "mg/mL", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("", "%", "mg")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "mg/5mL")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "%")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "Tabs")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", "")).isFalse();
        assertThat(SigDispense.matchesSimpleCatalogStrengthUnit("500.0mg", "mg", null)).isFalse();

        assertThat(DoseUnit.strengthUnitOf("micg")).isEqualTo(DoseUnit.MICROGRAM);
        assertThat(DoseUnit.strengthUnitOf("tab")).isNull();
        assertThat(DoseUnit.strengthUnitOf("unknown")).isNull();
    }

    private static ParsedSig parse(String directions) {
        return SigParser.parse(directions, ProductContext.ofForm("TABLET"));
    }
}
