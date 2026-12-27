/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData.Prescription;
import io.github.carlos_emr.carlos.prescript.sig.NoQuantityReason;
import io.github.carlos_emr.carlos.prescript.sig.ParsedSig;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * Comprehensive unit tests for {@link RxUtil} direction parsing, schedule reconciliation,
 * intermittent courses, clinical SIG corpora, and ReDoS / algorithmic-complexity bounds.
 *
 * <p>Covers issues #7233 and #7223 alongside real-world ambulatory prescribing phrasing
 * (oral solids, liquids, inhalers, topicals, ophthalmic drops, injectables, tapers,
 * test supplies, monitoring notes, holds, modifications, and dispensing ceilings).</p>
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("RxUtil comprehensive SIG parsing and ReDoS safety")
class RxUtilComprehensiveParserUnitTest extends CarlosUnitTestBase {

    private static final String OPHTHALMIC_FORM = "OPHTHALMIC SOLUTION";

    private static Prescription parse(String directions) {
        return parse(directions, null, null);
    }

    /** A prescription for the given directions, product form and strength, with no quantity, route or unit name. */
    private static Prescription prescription(String sig, String form, String dosage) {
        var rx = new Prescription(0, null, 0);
        rx.setSpecial(sig);
        rx.setDrugForm(form);
        rx.setDosage(dosage);
        rx.setQuantity("0");
        rx.setRoute("");
        return rx;
    }

    /** What the parser reads in the given directions of a 500 mg tablet. */
    private static ParsedSig read(String sig) {
        return RxUtil.readStoredDirections(prescription(sig, "TABLET", "500.0mg"));
    }

    private static Prescription parse(String directions, String dosage, String drugForm) {
        var rx = new Prescription(0, "999998", 0);
        rx.setDosage(dosage);
        rx.setDrugForm(drugForm);
        rx.setSpecial(directions);
        RxUtil.instrucParser(rx);
        assertThat(rx.getSpecial()).isEqualTo(directions);
        return rx;
    }

    // -----------------------------------------------------------------------
    // 1. ReDoS & O(n^2) Algorithmic Safety
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("ReDoS and linear-time parser safety")
    class ReDoSAndComplexitySafety {

        @org.junit.jupiter.api.BeforeEach
        void warmUpParser() {
            parse("Take 1 tablet PO BID x 7 days");
        }

        /**
         * Long adversarial directions return within the budget. The inputs longer than
         * {@code SigText.MAX_LENGTH} are no longer parsed, so they now exercise only the length bound,
         * and the runs of spaces are collapsed before any scan; the scan tests are the families
         * repeated up to the bound in {@link WhitespaceRunsAndLengthBound}.
         */
        @ParameterizedTest(name = "adversarial case #{index}")
        @ValueSource(strings = {
                "describesDose_ifBpDaily",
                "hasSentenceBreak_poDots",
                "stripTrailingCommas_longCommas",
                "isTaperEndMarker_longDots",
                "doseHold_longModifiers",
                "shorthandDuration_longSpaces",
                "wordAmount_longSpaces",
                "dropCount_longSpaces",
                "unclosedMonitoringAside",
                "repeatedMeasurements",
                "intermittentStress",
                "repeatedDispenseLabels"
        })
        void shouldParseAdversarialInputsWithinBudget_withoutQuadraticOrExponentialBacktracking(String scenario) {
            String input = switch (scenario) {
                case "describesDose_ifBpDaily" -> "if BP daily ".repeat(4_000);
                case "hasSentenceBreak_poDots" -> "p.o. ".repeat(8_000) + "for BP daily for 7 days";
                case "stripTrailingCommas_longCommas" ->
                        "Take 1 tab daily x 2 days " + ",".repeat(30_000) + " then 1 tab daily x 2 days";
                case "isTaperEndMarker_longDots" ->
                        "Take 1 tab daily x 2 days then stop" + ".".repeat(30_000);
                case "doseHold_longModifiers" ->
                        "Take 1 tab BID x 7 days. Hold " + "the ".repeat(20_000) + "inhaler upright.";
                case "shorthandDuration_longSpaces" ->
                        "Take 1 tab BID x" + " ".repeat(30_000) + "1" + " ".repeat(30_000) + "!";
                case "wordAmount_longSpaces" ->
                        "Take" + " ".repeat(30_000) + "one" + " ".repeat(30_000) + "notafreq";
                case "dropCount_longSpaces" ->
                        "Instill 1 drop" + " ".repeat(30_000) + "total" + " ".repeat(30_000) + "x";
                case "unclosedMonitoringAside" ->
                        "Take 1 tab daily x 7 days " + "(check BP ".repeat(4_000);
                case "repeatedMeasurements" ->
                        "Take 1 tab PO daily x 7 days. " + "BP ".repeat(8_000);
                case "intermittentStress" ->
                        "Take 1 tab BID " + "5 days on, 2 days off ".repeat(2_000);
                case "repeatedDispenseLabels" ->
                        "Take 1 tab daily x 7 days. Qty:" + "1".repeat(30_000) + "X Repeats:" + "9".repeat(30_000) + "Y";
                default -> throw new IllegalArgumentException(scenario);
            };

            Prescription rx = assertTimeoutPreemptively(Duration.ofSeconds(5), () -> parse(input));
            assertThat(rx).isNotNull();
        }

        @Test
        void shouldRunStJoesPolicyInLinearTime_forLongDigitRuns() {
            String adversarial = "1".repeat(40_000) + "X " + "2".repeat(40_000) + "I.U.x";
            List<String> errors = assertTimeoutPreemptively(Duration.ofSeconds(1), () -> {
                List<String> list = new ArrayList<>();
                RxInstructionPolicy.applyStJoesPolicy(adversarial, list);
                return list;
            });
            assertThat(errors).isEmpty();
        }
    }

    /**
     * Whitespace normalisation and the length bound ({@code SigText}): a run of whitespace reads like
     * one separator, and directions longer than the bound are saved as written with nothing parsed.
     * The families repeated up to the bound are the scan tests; the longer inputs elsewhere in this
     * class exercise only the bound.
     */
    @Nested
    @DisplayName("whitespace runs and the length bound")
    class WhitespaceRunsAndLengthBound {

        @org.junit.jupiter.api.BeforeEach
        void warmUpParser() {
            read("Take 1 tab PO BID x 7 days with food");
        }

        /**
         * A run of 64,000 separators reads like one and returns within the budget. Two seconds is a
         * budget for a loaded build machine, not a scaling proof: the runs are collapsed before any
         * scan, and the 8,000-character bound is what caps the cost.
         */
        @ParameterizedTest(name = "separator #{index}")
        @ValueSource(strings = {"\n", "\r\n", "\t", " ", " \n"})
        void shouldParseARunLikeOneSeparator_withinTheBudget(String separator) {
            String tidy = "Take 1 tab PO BID x 7 days" + separator + "with food";
            String padded = "Take 1 tab PO BID x 7 days" + separator.repeat(64_000) + "with food";
            ParsedSig actual = assertTimeoutPreemptively(Duration.ofSeconds(2), () -> read(padded));
            assertThat(actual).isEqualTo(read(tidy));
        }

        /**
         * Each family repeated up to the length bound returns within the budget. Two seconds is a
         * budget for a loaded build machine, not a scaling proof: the 8,000-character bound is what
         * caps the cost.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "1 tab. ", "a.b.", "on ", "if SBP 100-110 or ", "(", "1,", "Take 1 tab BID. ", "then ", "hold ", "x 7 days ",
                "1-", "60, r: ", "am, 2.5 ", "1 pm ", "10 mg qhs, may ", "increase if needed "})
        void shouldParseWithinTheBudget_forEachFamilyAtTheLengthBound(String unit) {
            String sig = unit.repeat(8_000 / unit.length());
            assertTimeoutPreemptively(Duration.ofSeconds(2), () -> read(sig));
        }

        @Test
        void shouldLeaveEverythingUnread_whenDirectionsExceedTheBound() {
            String sig = "Take 1 tab PO BID x 7 days. " + "Counsel. ".repeat(1_000);
            Prescription rx = prescription(sig, "TABLET", "500.0mg");
            RxUtil.instrucParser(rx);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getRoute()).isEmpty();
            assertThat(rx.getQuantity()).isEqualTo("0");
            // Owner decision D3: saved as written, so nothing the parser adds may block the save.
            assertThat(rx.getPolicyViolations()).isEmpty();
            assertThat(RxUtil.eyeDirectionClarification(sig, prescription(sig, "TABLET", ""))).isNull();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }
    }

    // -----------------------------------------------------------------------
    // 2. Test Supplies vs. Separate Strip / Lancet Clauses (#7233)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("test supply separation vs primary supply prescriptions")
    class TestSupplySeparation {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet once only, use test strips for glucose daily for 7 days",
                "Take 1 tablet once only, use lancets for blood sugar twice daily for 7 days",
                "Take 1 tablet once only, use 1 test strip for glucose daily for 7 days",
                "Take 1 tablet once only, use glucometer for blood glucose daily for 7 days",
                "Take 1 tablet once only, use cuff for BP twice daily for 7 days",
                "Take 1 tablet once only, use blood glucose strips for blood sugar 4 times daily for 14 days",
                "Take 1 tablet once only and use test strips for glucose daily for 7 days"
        })
        void shouldNotBorrowTestSupplySchedule_whenMedicationHasNoFrequency(String directions) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEmpty();
            assertThat(rx.getDuration()).isEqualTo("0");
            assertThat(rx.getQuantity()).isEqualTo("1");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet BID x 7 days, use test strips for glucose QID x 30 days | BID | 7 | 14",
                "Take 1 tablet BID x 7 days, use 1 test strip for glucose QID x 30 days | BID | 7 | 14",
                "Take 1 tablet daily x 14 days, use lancets for blood sugar BID x 30 days | OD | 14 | 14",
                "Take 1 tablet daily x 7 days. Use test strips for glucose 4 times daily x 30 days. | OD | 7 | 7"
        })
        void shouldKeepMedicationSchedule_whenCommaJoinedTestSupplyClauseFollows(
                String directions, String frequency, String duration, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getDuration()).isEqualTo(duration);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "Use 1 test strip to check blood glucose 4 times daily x 30 days | QID | 1 | 1 | 120",
                "Use 1 to 2 test strips to check blood glucose twice daily x 7 days | BID | 1 | 2 | 28",
                "Use 1-2 lancets to test blood sugar twice daily for 14 days | BID | 1 | 2 | 56",
                "1 test strip for fasting blood glucose daily x 30 days | OD | 1 | 1 | 30",
                "Use 1 ketone strip to test urine ketone daily x 14 days | OD | 1 | 1 | 14"
        })
        void shouldPreservePrimaryTestSupplyDirections_includingWordRangeAmounts(
                String directions, String frequency, float min, float max, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getTakeMin()).isEqualTo(min);
            assertThat(rx.getTakeMax()).isEqualTo(max);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }
    }

    // -----------------------------------------------------------------------
    // 3. Held / Skipped / Modified Doses & Measurement Thresholds (#7233)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("held doses, dose modifications, and qualified thresholds")
    class HoldsModificationsAndThresholds {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. Hold for 2 days if dizzy.",
                "Take 1 tablet daily for 7 days. Hold for two days.",
                "Take 1 tablet daily for 7 days. Skip for one week if rash.",
                "Take 1 tablet daily for 7 days. Hold for a day before procedure.",
                "Take 1 tablet daily for 7 days. Hold for a week after surgery.",
                "Take 1 tablet daily for 7 days. Hold x 2 days before colonoscopy.",
                "Take 1 tablet daily for 7 days. Hold 24 hours before surgery.",
                "Take 1 tablet daily for 7 days. Omit next dose if HR < 60.",
                "Take 1 tablet daily for 7 days. Withhold if systolic BP < 100.",
                "Take 1 tablet daily for 7 days. Hold AM dose on day of surgery.",
                "Take 1 tablet daily for 7 days. Hold therapy if bleeding occurs.",
                "Take 1 tablet daily for 7 days. If dizzy, hold.",
                "Take 1 tablet daily for 7 days. Hold in morning before labs.",
                "Take 1 tablet daily for 7 days. Hold until INR < 3.0.",
                "Take 1 tablet daily for 7 days. Hold for SBP < 90.",
                "Take 1 tablet daily for 7 days. Hold for DBP < 50.",
                "Take 1 tablet daily for 7 days. Hold for systolic BP < 90.",
                "Take 1 tablet daily for 7 days. Hold tablet until INR is checked.",
                "Take 1 tablet daily for 7 days. Hold the dose in the morning.",
                "Take 1 tablet daily for 7 days. Hold it for 2 days.",
                "Take 1 tablet daily for 7 days. Hold the dose under 60 bpm.",
                "Take 1 tablet daily for 7 days. Hold tablet under the tongue until seen by the doctor.",
                "Take 1 tablet daily for 7 days. Hold tablets in the mouth if dizzy.",
                "Take 1 tablet daily for 7 days. If you miss a dose, skip it. Hold the next dose.",
                "Do not skip doses. Take 1 tablet daily for 7 days.",
                "Omit next dose if HR < 60. Take 1 tablet daily for 7 days.",
                "Hold next dose before bloodwork. Take 1 tablet daily for 7 days."
        })
        void shouldSupplyTheWrittenCourse_whenDirectionsHoldOrSkipADose(String directions) {
            // A held dose stays in the bottle: the course is supplied as written and never short, and
            // the hold is saved with the directions, as OSCAR 19 and CARLOS 2026.08 do.
            assertOneTabletDailyForAWeek(directions);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. Skip tomorrow.",
                "Skip tomorrow. Take 1 tablet daily for 7 days.",
                "Take 1 tablet daily for 7 days. Hold the next dose.",
                "Hold the next dose. Take 1 tablet daily for 7 days.",
                "Take 1 tablet daily for 7 days. Omit the first dose.",
                "Take 1 tablet daily for 7 days. Skip 2 doses."
        })
        void shouldWithholdQuantity_whenUnconditionalSkipOrHoldDropsASpecificDose(String directions) {
            var rx = parse(directions);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isIn(NoQuantityReason.MAY_CHANGE, NoQuantityReason.UNREAD_TEXT);
        }

        /** Days without a dose that come back every week make the course shorter, by how much is not written. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. Skip it on dialysis days.",
                "Take 1 tablet daily for 7 days, not on dialysis days.",
                "Take 1 tablet daily for 7 days. Do not take on days of dialysis."
        })
        void shouldWithholdQuantity_whenSomeDaysOfEveryWeekAreLeftOut(String directions) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo("OD");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.DAYS_OFF);
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. BP every morning. Skip on weekends."
        })
        void shouldWithholdQuantity_whenACheckOrTheDoseIsSkippedOnSomeDays(String directions) {
            assertNoFrequencyOrQuantity(directions);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. Do not take any extra doses.",
                "Take 1 tablet daily for 7 days. Do not take an extra dose.",
                "Take 1 tablet daily for 7 days. Do not take a double dose.",
                "Take 1 tablet daily for 7 days. Do not double the dose.",
                "Take 1 tablet daily for 7 days. Never take a double dose if you miss one.",
                "Take 1 tablet daily for 7 days. No extra doses.",
                "Take 1 tablet daily for 7 days. Do not skip any doses."
        })
        void shouldSupplyTheWrittenCourse_whenAdviceForbidsAnotherDose(String directions) {
            assertOneTabletDailyForAWeek(directions);
        }

        private void assertOneTabletDailyForAWeek(String directions) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo("OD");
            assertThat(rx.getTakeMin()).isEqualTo(1.0f);
            assertThat(rx.getTakeMax()).isEqualTo(1.0f);
            assertThat(rx.getDuration()).isEqualTo("7");
            assertThat(rx.getQuantity()).isEqualTo("7");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(1);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet daily for 7 days. Take 2 tablets if pain is severe.",
                "Take 1 tablet daily for 7 days. Take an extra tablet at bedtime if needed.",
                "Take 1 tablet daily for 7 days. Take an extra half tablet at bedtime.",
                "Take 1 tablet daily for 7 days. Take an extra one at bedtime.",
                "Take 1 tablet daily for 7 days, plus 1 tablet at bedtime.",
                "Take 1 tablet daily for 7 days. Check BP daily. BP at home >100, BID",
                "Take 1 tablet daily for 7 days. Check BP daily. BP at home > 100, daily for 14 days",
                "Take 1 tablet daily for 7 days. Check BP weekly. BP at home is greater than 140, BID",
                "Take 1 tablet daily for 7 days. Check BP weekly. BP sitting > 160, twice daily",
                "Take 1 tablet daily for 7 days. Check INR weekly. INR drops below 2.0, BID",
                "Take 1 tablet daily for 7 days. BP at home >100, take 2 tablets.",
                "Take 1 tablet daily for 7 days. Check pulse daily. HR > 100, BID.",
                "Take 1 tablet daily for 7 days. Check BP daily. SBP > 160, BID.",
                "Take 1 tablet daily for 7 days, HR < 60, BID.",
                "Take 1 tablet daily x 7 days (check BP, hold if dizzy, take 2 tablets)",
                "Take 1 tablet daily x 7 days (check BP, take 2 tablets, hold if dizzy)",
                "Take 1 tablet daily for 7 days. Hold at bedtime if sedated."
        })
        void shouldWithholdQuantity_whenDirectionsContainModifiedOrConditionalDose(String directions) {
            assertNoFrequencyOrQuantity(directions);
        }

        /** A direction whose dose is held, skipped, modified or conditional yields no schedule and no supply. */
        private void assertNoFrequencyOrQuantity(String directions) {
            assertNoQuantity(directions, "");
        }

        /** The directions hold one frequency only, and it is right whether or not the dose changes. */
        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet daily for 7 days. Check BP weekly. Increase dose to 2 tablets if BP > 140. | OD",
                "Take 1 tablet daily for 7 days. Increase to 2 tablets after 3 days. | OD",
                "Take 1 tablet daily for 7 days. Titrate to 2 tablets if tolerated. | OD",
                "Take 1 tablet daily for 7 days. Increase by 1 tablet if needed. | OD",
                "Take 1 tablet daily for 7 days. Double the dose if symptoms worsen. | OD",
                "Take 1 tablet daily for 7 days. Take an extra 5 mg before exercise. | OD",
                "Take 1 tablet daily for 7 days. Take an extra if pain persists. | OD",
                "Take 1 tablet daily for 7 days. Take an extra. | OD",
                "Take 1 tablet PO TID for 7 days with 5 additional tablets for breakthrough pain | TID"
        })
        void shouldKeepTheFrequency_whenOnlyTheDoseMayChange(String directions, String frequency) {
            assertNoQuantity(directions, frequency);
        }

        private void assertNoQuantity(String directions, String frequency) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0} -> {2}")
        @CsvSource(delimiter = '|', value = {
                "Inhale 2 puffs BID x 30 days. Hold breath for 10 seconds. | BID | 120",
                "Inhale 2 puffs BID x 30 days. Hold for 10 seconds after inhaling. | BID | 120",
                "Inhale 2 puffs BID x 30 days. Hold for 5-10 seconds. | BID | 120",
                "Take 1 tablet SL daily x 30 days. Hold under tongue until dissolved. | OD | 30",
                "Take 1 tablet SL daily x 30 days. Hold until dissolved. | OD | 30",
                "Take 15 mL PO BID x 7 days. Swish and hold for 30 seconds then spit. | BID | 210",
                "Take 1 tablet daily x 7 days. Check BP weekly. Take 30 min before breakfast. | OD | 7",
                "Take 1 tablet daily x 7 days. Check BP weekly. Take 1 hr before meals. | OD | 7",
                "Take 1 tablet daily x 7 days. Do not     skip doses. | OD | 7",
                "Take 1 tablet daily x 7 days. Don't skip doses. | OD | 7",
                "Take 1 tablet daily x 7 days. Avoid skipping doses. | OD | 7",
                "Take 1 tablet daily x 7 days. Do not double the dose. | OD | 7",
                "Take 1 tablet daily x 7 days. Do not take extra tablets. | OD | 7",
                "Take 1 tablet daily x 7 days. Never take an extra tablet. | OD | 7",
                "Take 1 tablet every 4 hr over 7 days | Q4H | 42",
                "Take 1 tablet BID x 7 days. Do not hold medication without calling clinic. | BID | 14",
                "Take 1 tablet BID x 7 days. Take with 1 glass of water. | BID | 14",
                "Take 1 tablet BID x 7 days. Take with 250 mL of water. | BID | 14",
                "Instill 1 drop in each eye BID x 7 days. Hold pressure on inner corner of eye for 1 minute. | BID | 28",
                "Take 1 tablet SL daily x 30 days. Hold tablet under the tongue until dissolved. | OD | 30",
                "Take 1 tablet SL daily x 30 days. Hold the tablet under your tongue until it dissolves. | OD | 30",
                "Take 1 tablet SL daily x 30 days. Hold until it has dissolved. | OD | 30",
                "Take 1 tablet daily x 30 days. Hold the tablet in your mouth for 30 seconds before swallowing. | OD | 30",
                "Take 1 tablet daily x 30 days. Hold tablet between cheek and gum. | OD | 30",
                "Inhale 2 puffs BID x 30 days. Hold the puff for 10 seconds. | BID | 120",
                "Instill 1 drop in each eye BID x 7 days. Hold the drop in the eye by closing it for 1 minute. | BID | 28",
                "Instill 1 drop in each eye BID x 7 days. Hold the drop in the eye for 1 minute after instilling. | BID | 28",
                "Take 1 tablet daily x 30 days. Take an extra glass of water. | OD | 30",
                "Take 1 tablet daily x 30 days. Take an extra 2 glasses of water. | OD | 30",
                "Take 1 tablet daily x 30 days. Use an extra method of contraception for 7 days. | OD | 30",
                "Take 1 tablet daily x 30 days. If you miss a dose, skip it and take the next dose at the usual time. | OD | 30",
                "Take 1 tablet daily x 30 days. If a dose is missed, skip the missed dose and resume the usual schedule. | OD | 30",
                "Take 1 tablet daily x 30 days. If you forget to take a dose, skip it. | OD | 30",
                "Take 1 tablet daily x 30 days. Skip the missed dose if it is almost time for the next one. | OD | 30"
        })
        void shouldPreserveQuantity_forNonDoseHoldAndAdministrationAdvice(
                String directions, String frequency, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getQuantity()).isEqualTo(quantity);
        }
    }

    // -----------------------------------------------------------------------
    // 4. Intermittent Schedules & Blank-Form Ophthalmic OU (#7223, #7233)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("intermittent schedules and blank-form ophthalmic OU")
    class IntermittentAndBlankFormOphthalmic {

        @ParameterizedTest(name = "{0} -> {1} ({2} {3})")
        @CsvSource(delimiter = '|', value = {
                "Instill 1 drop in each eye twice daily every other week for 4 weeks | 56 | 4 | W",
                "Instill 1 drop in each eye twice daily every other week for 2 weeks | 28 | 2 | W",
                "Instill 1 drop in each eye twice daily every other week for 14 days | 28 | 14 | D",
                "Instill 1 drop in each eye twice daily alternate weeks for 4 weeks | 56 | 4 | W",
                "Instill 1 drop OU twice daily for 5 days on, 2 days off for 4 weeks | 80 | 4 | W",
                "Instill 1 drop OU twice daily 5 days on 2 days off x 4 weeks | 80 | 4 | W",
                "Instill 1 drop OU twice daily 5 days on / 2 days off for 4 weeks | 80 | 4 | W",
                "Instill 1 drop OU twice daily 5 days on and 2 days off for 28 days | 80 | 28 | D",
                "Instill 1 drop OD daily 1 week on, 1 week off for 4 weeks | 14 | 4 | W"
        })
        void shouldCountOnlyTreatmentDays_forSupportedIntermittentOphthalmicSchedules(
                String directions, String expectedQuantity, String expectedDuration, String expectedUnit) {
            var rx = parse(directions, null, OPHTHALMIC_FORM);
            assertThat(rx.getQuantity()).isEqualTo(expectedQuantity);
            assertThat(rx.getDuration()).isEqualTo(expectedDuration);
            assertThat(rx.getDurationUnit()).isEqualTo(expectedUnit);
            assertThat(rx.isDurationSpecifiedByUser()).isTrue();
            assertThat(RxUtil.eyeDirectionClarification(directions, prescription(directions, OPHTHALMIC_FORM, ""))).isNull();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet twice daily every other week for 4 weeks | 28 | 4 | W",
                "Take 1 tablet PO daily 21 days on, 7 days off for 12 weeks | 63 | 12 | W",
                "Take 1 tablet PO daily 5 days on, 2 days off for 4 weeks | 20 | 4 | W",
                "Take 1 tablet PO daily 3 days on, 4 days off for 2 weeks | 6 | 2 | W",
                "Take 1 tablet daily for 3 weeks on, 1 week off x 12 weeks | 63 | 12 | W",
                "Take 1 tablet daily for 3 weeks on 1 week off x 12 weeks | 63 | 12 | W",
                "Take 1 tablet daily 21 days on / 7 days off x 12 weeks | 63 | 12 | W"
        })
        void shouldCountOnlyTreatmentDays_forSupportedIntermittentOralSchedules(
                String directions, String expectedQuantity, String expectedDuration, String expectedUnit) {
            var rx = parse(directions, "10 mg", "TABLET");
            assertThat(rx.getQuantity()).isEqualTo(expectedQuantity);
            assertThat(rx.getDuration()).isEqualTo(expectedDuration);
            assertThat(rx.getDurationUnit()).isEqualTo(expectedUnit);
            assertThat(rx.isDurationSpecifiedByUser()).isTrue();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Instill 1 drop OU twice daily for 0 days on, 2 days off for 4 weeks",
                "Instill 1 drop OU twice daily for 5 days on, 0 days off for 4 weeks"
        })
        void shouldClarifyAndWithholdQuantity_forUnsupportedOphthalmicIntermittentOrDaytimeSchedules(String directions) {
            var rx = parse(directions, null, OPHTHALMIC_FORM);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.eyeDirectionClarification(directions, prescription(directions, OPHTHALMIC_FORM, ""))).isNotBlank();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        /** S20: valid daytime-only ophthalmic schedules withhold quantity without blocking save. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Instill 1 drop in each eye every 2 hours during the day for 7 days",
                "Instill 1 drop OU Q2H during the day for 7 days",
                "Instill 1 drop OU Q4H daytime only for 7 days",
                "Instill 1 drop in each eye every 2 hours during daytime for 7 days"
        })
        void shouldWithholdQuantityWithoutBlockingSave_forDaytimeOnlyOphthalmicSchedules(String directions) {
            var rx = parse(directions, null, OPHTHALMIC_FORM);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.MAY_CHANGE);
            assertThat(RxUtil.eyeDirectionClarification(directions, prescription(directions, OPHTHALMIC_FORM, ""))).isNull();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0} saves {1}")
        @CsvSource(delimiter = '|', value = {
                "Instill 1 drop in each eye twice daily every other week | BID alternate weeks",
                "Instill 1 drop OU twice daily for 5 days on, 2 days off | BID 5 days of 7"
        })
        void shouldSaveTheCycleWithoutAQuantity_whenNoLengthIsWritten(String directions, String frequency) {
            var rx = parse(directions, null, OPHTHALMIC_FORM);
            assertThat(rx.getFrequencyCode()).isEqualTo(frequency);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(NoQuantityReason.NO_LENGTH);
            assertThat(RxUtil.eyeDirectionClarification(directions, rx)).isNull();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet every 2 hours during the day for 7 days",
                "Take 1 tablet Q2H daytime only for 7 days",
                "Take 1 tablet PO daily 5 days on, 2 days off",
                "Take 1 tablet daily 21 days on, 7 off",
                "Take 1 tablet daily x 2 weeks on/off"
        })
        void shouldWithholdQuantity_forUnsupportedOralIntermittentOrDaytimeSchedules(String directions) {
            var rx = parse(directions, "10 mg", "TABLET");
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isZero();
        }

        /**
         * After a course, "on" is usually a preposition. It opens an on/off cycle only when it ends
         * its phrase or the "off" half follows, so these directions keep their schedule and supply.
         * The two-step row has no suggestion site because a taper's first dose cannot describe the course.
         */
        @ParameterizedTest(name = "{0} -> {3}, qty {4}")
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet daily x 7 days on an empty stomach | 10 mg | TABLET | OD | 7 | 1",
                "Take 1 tablet daily for 2 weeks on waking | 10 mg | TABLET | OD | 14 | 1",
                "Take 1 tablet daily x 21 days on a 28 day cycle | 10 mg | TABLET | OD | 21 | 1",
                "Take 1 tablet daily x 3 weeks on. | 10 mg | TABLET | OD | 21 | 1",
                "Apply BID x 2 weeks on affected area | 1 % | CREAM | BID | 0 | 1",
                "Apply BID x 2 weeks on affected area, wash off after 10 minutes | 1 % | CREAM | BID | 0 | 1",
                "Apply 1 patch weekly x 4 weeks on the upper arm | '' | PATCH | Q1Week | 4 | 1",
                "Apply 1 patch daily x 2 weeks on the upper arm. Take off before showering. | '' | PATCH | OD | 14 | 1",
                "Take 1 tablet daily x 7 days on empty stomach then 2 tablets daily x 7 days | 10 mg | TABLET | OD | 21 | 0",
                "Instill 1 drop in each eye BID x 7 days on waking and at bedtime | 0.5 % | DROPS | BID | 28 | 2"
        })
        void shouldKeepSchedule_whenCourseIsFollowedByOrdinaryOnPhrase(
                String directions, String dosage, String drugForm, String expectedFrequency,
                String expectedQuantity, int expectedSites) {
            var rx = parse(directions, dosage, drugForm);
            assertThat(rx.getFrequencyCode()).isEqualTo(expectedFrequency);
            assertThat(rx.getQuantity()).isEqualTo(expectedQuantity);
            assertThat(rx.getPolicyViolations()).isEmpty();
            assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(expectedSites);
            assertThat(RxUtil.eyeDirectionClarification(directions, prescription(directions, drugForm, ""))).isNull();
        }

        @ParameterizedTest(name = "{0} (form={1}) -> qty {2}, sites {3}")
        @CsvSource(delimiter = '|', value = {
                "1 OU BID x 7 days                      | ''                  | 28 | 2",
                "1 OU BID x 7 days                      | OPHTHALMIC SOLUTION | 28 | 2",
                "1 O.U. BID x 7 days                    | ''                  | 28 | 2",
                "2 drops total OU BID x 7 days          | ''                  | 28 | 1",
                "2 drops OU in total BID x 7 days       | ''                  | 28 | 1",
                "1 OS BID x 7 days                      | ''                  | 14 | 1",
                "1 OU BID x 7 days                      |                     | 28 | 2"
        })
        void shouldHonorOuConsistently_acrossBlankAndOphthalmicDrugForms(
                String directions, String drugForm, String expectedQty, int expectedSites) {
            var rx = parse(directions, null, drugForm);
            assertThat(rx.getQuantity()).isEqualTo(expectedQty);
            assertThat(rx.getFrequencyCode()).isEqualTo("BID");
            assertThat(RxUtil.quantitySuggestionSites(rx)).isEqualTo(expectedSites);
            assertThat(RxUtil.eyeDirectionClarification(directions, prescription(directions, drugForm, ""))).isNull();
        }

        @Test
        void shouldNotMisinterpretFrenchNumericOu_asOphthalmicRoute() {
            var rx = parse("Prendre 1 ou 2 comprimes BID x 7 days", "500 mg", "TABLET");
            assertThat(rx.getRoute()).doesNotContainIgnoringCase("OU");
            assertThat(RxUtil.eyeDirectionClarification(rx.getSpecial(), rx)).isNull();
        }
    }

    // -----------------------------------------------------------------------
    // 4b. Dispensing counts written in a custom note
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("dispensing counts in custom notes and on product cards")
    class DispensingCountInCustomNote {

        private static final String DISPENSING_MESSAGE = "dispensing quantity";

        private static Prescription parseCustomNote(String directions) {
            var rx = new Prescription(0, "999998", 0);
            rx.setCustomNote(true);
            rx.setSpecial(directions);
            RxUtil.instrucParser(rx);
            assertThat(rx.getSpecial()).isEqualTo(directions);
            return rx;
        }

        /**
         * A custom note keeps no quantity, so a count written in it has nothing to disagree with.
         * A violation here would block the save with no quantity field to correct.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tab daily x 30 days. Dispense 60 tablets",
                "Take 1-2 tabs q4-6h prn x 5 days. Dispense 20 tablets",
                "Take 1 tablet BID for 7 days (dispense 7 tablets)"
        })
        void shouldNotFlagDispensingCount_whenDirectionsAreCustomNote(String directions) {
            var rx = parseCustomNote(directions);
            assertThat(rx.getPolicyViolations()).isEmpty();
            // The facade discards a custom note's quantity; the entity stores that as "0".
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tab daily x 30 days. Dispense 60 tablets",
                "Take 1-2 tabs q4-6h prn x 5 days. Dispense 20 tablets",
                "Take 1 tablet BID for 7 days (dispense 7 tablets)"
        })
        void shouldFlagDispensingCount_whenSameDirectionsAreOnProductCard(String directions) {
            var rx = parse(directions, "10 mg", "TABLET");
            assertThat(rx.getPolicyViolations()).anyMatch(message -> message.contains(DISPENSING_MESSAGE));
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /** Only the dispensing-count check is skipped: a custom note still gets its other clarifications. */
        @Test
        void shouldKeepOtherClarifications_whenCustomNoteIsAmbiguous() {
            var rx = new Prescription(0, "999998", 0);
            rx.setCustomNote(true);
            rx.setDrugForm(OPHTHALMIC_FORM);
            rx.setSpecial("Instill 1 drop OD x 7 days. Dispense 60 drops");
            RxUtil.instrucParser(rx);
            assertThat(rx.getPolicyViolations()).anyMatch(message -> message.contains("OD can mean"));
            assertThat(rx.getPolicyViolations()).noneMatch(message -> message.contains(DISPENSING_MESSAGE));
        }
    }

    // -----------------------------------------------------------------------
    // 5. Synthetic Clinical SIG Corpus (CARLOS-authored everyday clinical wordings)
    // -----------------------------------------------------------------------

    @Nested
    @DisplayName("synthetic clinical prescription SIG corpus")
    class ClinicalSigCorpus {

        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                // Oral solids & fractions
                "Take 1 tablet by mouth once daily for 30 days | OD | 1 | 1 | 30",
                "Take one capsule daily for 90 days | OD | 1 | 1 | 90",
                "Take 1-2 tablets by mouth every 6 hours as needed for pain for 5 days | Q6H | 1 | 2 | 40",
                "Take 1/2 to 1 tablet by mouth once daily for 14 days | OD | 0.5 | 1 | 14",
                "Take 1/2 tablet PO BID x 30 days | BID | 0.5 | 0.5 | 30",
                "Take 1 and 1/2 tablets PO daily for 10 days | OD | 1.5 | 1.5 | 15",
                "Take 2 capsules by mouth twice daily for 10 days | BID | 2 | 2 | 40",
                "1 tab PO Q8H x 7 days | Q8H | 1 | 1 | 21",
                "1 cap PO Q12H x 10 days | Q12H | 1 | 1 | 20",
                "1 tab PO QHS x 30 days | QHS | 1 | 1 | 30",
                "1 tab PO QAM x 30 days | QAM | 1 | 1 | 30",
                "Take 1 tablet by mouth once weekly for 12 weeks | Q1Week | 1 | 1 | 12",
                "Take 1 tablet by mouth twice weekly for 6 weeks | twice weekly | 1 | 1 | 12",
                "Take 1 tablet by mouth 3 times weekly for 4 weeks | 3 times weekly | 1 | 1 | 12",
                "Take 1 tablet by mouth every 2 weeks for 8 weeks | Q2Week | 1 | 1 | 4",
                "Take 1 tablet by mouth monthly for 6 months | Q1Month | 1 | 1 | 6",
                "Take 1 tablet by mouth 5 times a day for 7 days | 5 times daily | 1 | 1 | 35",
                "1 tab SL BID x 9 days | BID | 1 | 1 | 18",
                "Take 1 tablet PO BID x 5/7 | BID | 1 | 1 | 10",
                "Take 1 tablet PO daily x 2/52 | OD | 1 | 1 | 14",
                "Take 1 tablet PO daily x 1/12 | OD | 1 | 1 | 30",
                // Liquids, inhalers, nebulizers, topicals, injectables
                "Take 5 mL by mouth twice daily for 10 days | BID | 5 | 5 | 100",
                "Take 2.5 mL by mouth every 8 hours for 7 days | Q8H | 2.5 | 2.5 | 52.5",
                "Inhale 2 puffs by mouth twice daily for 30 days | BID | 2 | 2 | 120",
                "Inhale 1-2 puffs every 4 hours as needed for wheezing for 10 days | Q4H | 1 | 2 | 120",
                "Use 1 vial via nebulizer every 6 hours as needed for shortness of breath for 5 days | Q6H | 1 | 1 | 20",
                "Apply 2 g topically twice daily to affected area for 14 days | BID | 2 | 2 | 56",
                "Insert 1 suppository rectally QHS for 7 days | QHS | 1 | 1 | 7",
                "Instill 2 drops into both eyes twice daily for 14 days | BID | 2 | 2 | 112",
                // Multi-step tapers (prednisone / azithromycin / methylprednisolone style)
                "Take 2 tablets by mouth daily for 1 day then 1 tablet daily for 4 days | OD | 2 | 2 | 6",
                "Take 4 tablets by mouth once daily for 3 days then 3 tablets once daily for 3 days then 2 tablets once daily for 3 days then 1 tablet once daily for 3 days | OD | 4 | 4 | 30",
                "1 tab PO BID x 3 days then 1/2 tab PO BID x 3 days then 1/2 tab PO daily x 3 days | BID | 1 | 1 | 11",
                "Take 2 tabs daily x 5 days then 1 tab daily x 5 days then stop | OD | 2 | 2 | 15",
                // Word amount before non-abbreviated frequency
                "for one twice daily x 7 days | BID | 1 | 1 | 14"
        })
        void shouldParseStandardClinicalSigsAccurately(
                String directions, String frequency, float min, float max, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getFrequencyCode()).as(directions).isEqualToIgnoringCase(frequency);
            assertThat(rx.getTakeMin()).as(directions).isEqualTo(min);
            assertThat(rx.getTakeMax()).as(directions).isEqualTo(max);
            assertThat(rx.getQuantity()).as(directions).isEqualTo(quantity);
        }

        /**
         * A dose written in units or IU (insulin, heparin) is dispensed in mL, pens or vials, so a
         * total of units is not a dispense quantity. OSCAR 19 read the frequency, route and duration of
         * such a direction and left the dose and the quantity to the prescriber, whether or not a verb
         * such as Inject or Use opens it.
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "Inject 40 units subcut twice daily for 30 days | Inject | '' | BID | 30",
                "Inject 12 units QHS x 30 days | Inject | '' | QHS | 30",
                "Inject 10 units SC TID with meals x 30 days | Inject | SC | TID | 30",
                "Inject 4-6 units SC TID x 30 days | Inject | SC | TID | 30",
                "Inject 12 IU SC daily x 30 days | Inject | SC | OD | 30",
                "Inject 5000 units SC BID x 10 days | Inject | SC | BID | 10",
                "Use 12 units SC QHS x 30 days | Use | SC | QHS | 30",
                "12 units SC QHS x 30 days | '' | SC | QHS | 30",
                "20 IU QHS x 30 days | '' | '' | QHS | 30",
                "4-6 units SC TID x 30 days | '' | SC | TID | 30",
                "5000 units SC BID x 10 days | '' | SC | BID | 10"
        })
        void shouldLeaveDoseAndQuantityToPrescriber_forInjectedUnitDoses(
                String directions, String method, String route, String frequency, String duration) {
            var rx = parse(directions, "100.0unit/ml", "SOLUTION");
            assertThat(rx.getMethod()).as(directions).isEqualTo(method);
            assertThat(rx.getTakeMin()).as(directions).isZero();
            assertThat(rx.getTakeMax()).as(directions).isZero();
            assertThat(rx.getQuantity()).as(directions).isEqualTo("0");
            assertThat(rx.getPolicyViolations()).as(directions).isEmpty();
            assertThat(rx.getRoute()).as(directions).isEqualTo(route);
            assertThat(rx.getFrequencyCode()).as(directions).isEqualToIgnoringCase(frequency);
            assertThat(rx.getDuration()).as(directions).isEqualTo(duration);
        }

        /**
         * A stepped direction with a step written in units is saved as written, as OSCAR 19 saved
         * it. It is not refused for a missing dose, it gets no dose and no quantity, and its course
         * is the sum of the steps when every step states one. When one does not, the frequency stays
         * open too: that of the first step holds for its own days only.
         */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "10 units SC QHS x 7 days then 12 units SC QHS x 7 days | SC | QHS | 14 | D",
                "Inject 10 units SC QHS x 7 days then 12 units SC QHS x 7 days | SC | QHS | 14 | D",
                "Inject 10 units SC QHS x 7 days then inject 12 units SC QHS x 7 days | SC | QHS | 14 | D",
                "10 units SC QHS x 7 days, then 12 units SC QHS x 7 days, then 14 units SC QHS x 14 days | SC | QHS | 28 | D",
                "10 units SC QHS x 7 days then 12 units SC QHS | SC | '' | 0 | ''",
                "10 units SC QHS then 12 units SC QHS x 7 days | SC | '' | 7 | D",
                "10 units SC QHS x 7 days then 12 units SC QHS x 7 days then stop | SC | QHS | 14 | D"
        })
        void shouldSaveSteppedUnitDosesAsWritten_withoutDoseOrQuantity(
                String directions, String route, String frequency, String duration, String durationUnit) {
            var rx = parse(directions, "100.0unit/ml", "SOLUTION");
            assertThat(rx.getPolicyViolations()).as(directions).isEmpty();
            assertThat(rx.getTakeMin()).as(directions).isZero();
            assertThat(rx.getTakeMax()).as(directions).isZero();
            assertThat(rx.getQuantity()).as(directions).isEqualTo("0");
            assertThat(rx.getRoute()).as(directions).isEqualToIgnoringCase(route);
            assertThat(rx.getFrequencyCode()).as(directions).isEqualToIgnoringCase(frequency);
            assertThat(rx.getDuration()).as(directions).isEqualTo(duration);
            assertThat(rx.getDurationUnit()).as(directions).isEqualTo(durationUnit);
        }

        /** The dose of the first step is saved, as for any other taper, and the units withhold the quantity. */
        @Test
        void shouldSaveTheTabletDoseWithoutAQuantity_whenALaterStepIsInUnits() {
            var rx = parse("Take 1 tab po daily x 7 days then 20 units daily x 7 days", "500.0mg", "TABLET");
            assertThat(rx.getPolicyViolations()).isEmpty();
            assertThat(rx.getTakeMax()).isEqualTo(1f);
            assertThat(rx.getFrequencyCode()).isEqualTo("OD");
            assertThat(rx.getDuration()).isEqualTo("14");
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /**
         * A titration ("then increase by 2 units every 3 days") has no fixed total. It is saved as
         * written with no dose and no quantity instead of being refused for a missing dose.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Inject 10 units SC QHS x 1 week, then increase by 2 units every 3 days",
                "10 units SC QHS, then increase by 2 units every 3 days until fasting glucose is under 7"
        })
        void shouldSaveUnitTitrationAsWritten_withoutDoseOrQuantity(String directions) {
            var rx = parse(directions, "100.0unit/ml", "SOLUTION");
            assertThat(rx.getPolicyViolations()).as(directions).isEmpty();
            assertThat(rx.getTakeMin()).as(directions).isZero();
            assertThat(rx.getTakeMax()).as(directions).isZero();
            assertThat(rx.getQuantity()).as(directions).isEqualTo("0");
        }

        /** Nothing is injected SC into the right eye, so "OD" in a later step is once daily. */
        @Test
        void shouldReadOdAsOnceDaily_whenTheDoseIsInjected() {
            var rx = parse("10 units SC QHS x 7 days then 12 units OD x 7 days", "100.0unit/ml", "SOLUTION");
            assertThat(rx.getPolicyViolations()).isEmpty();
            assertThat(rx.getFrequencyCode()).isEqualTo("QHS");
            assertThat(rx.getDuration()).isEqualTo("14");
            assertThat(rx.getQuantity()).isEqualTo("0");
        }

        /**
         * A course with a step that has no dose, no schedule, no length or two readings gets no quantity, and the
         * card says why. 2026.08 refused to save such a direction; for a product that does not go into the eye the
         * reason beside the empty quantity is enough.
         */
        @ParameterizedTest(name = "{0} is withheld: {1}")
        @CsvSource(delimiter = '|', value = {
                "Take 2 tabs po daily x 7 days then 1 tab | STEP_INCOMPLETE",
                "Take 2 tabs po daily x 7 days then daily x 7 days | STEP_INCOMPLETE",
                "Take 2000 IU po daily x 7 days then 1000 IU daily | STRENGTH_UNKNOWN",
                "Take 10 units QHS x 7 days then 12 units QHS | DOSE_IN_UNITS",
                "10 units SC QHS x 7 days then , then 12 units SC QHS x 7 days | DOSE_IN_UNITS",
                "Instill 2 units in the right eye BID x 7 days then 1 unit in one eye BID x 7 days | DOSE_IN_UNITS"
        })
        void shouldSayWhyThereIsNoQuantity_whenAStepIsIncompleteEmptyOrAmbiguous(String directions,
                NoQuantityReason reason) {
            var rx = parse(directions);
            assertThat(rx.getQuantity()).isEqualTo("0");
            assertThat(rx.getNoQuantityReason()).isEqualTo(reason);
            assertThat(rx.getPolicyViolations()).isEmpty();
        }

        /** Counted injectable packages and volumes are still calculated; only unit doses are not. */
        @ParameterizedTest(name = "{0}")
        @CsvSource(delimiter = '|', value = {
                "Inject 1 vial SC every 2 weeks x 12 weeks | Q2Week | 1 | 6",
                "Inject 1 ampoule IM monthly x 3 months | Q1Month | 1 | 3",
                "Inject 0.5 mL IM weekly x 4 weeks | Q1Week | 0.5 | 2"
        })
        void shouldStillCalculateQuantity_forCountedInjectablePackagesAndVolumes(
                String directions, String frequency, float dose, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getMethod()).as(directions).isEqualToIgnoringCase("Inject");
            assertThat(rx.getFrequencyCode()).as(directions).isEqualToIgnoringCase(frequency);
            assertThat(rx.getTakeMax()).as(directions).isEqualTo(dose);
            assertThat(rx.getQuantity()).as(directions).isEqualTo(quantity);
        }

        /** Decision 3: PRN doses with a written daily maximum count up to that cap (at most). */
        @ParameterizedTest(name = "{0} -> at most {1}")
        @CsvSource(delimiter = '|', value = {
                "Take 1 tablet by mouth every 6 hours as needed maximum 2 tablets daily for 7 days | 14",
                "Take 1-2 tablets by mouth every 4 hours as needed not to exceed 6 tablets per day for 7 days | 42"
        })
        void shouldCapAsNeededQuantityAtWrittenMaximum_forClinicalPrnSigs(String directions, String quantity) {
            var rx = parse(directions);
            assertThat(rx.getQuantity()).as(directions).isEqualTo(quantity);
            assertThat(RxUtil.quantitySuggestionSites(rx)).as(directions).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet PO daily x 7 days then taper as directed"
        })
        void shouldWithholdAutoCalculatedQuantity_forComplexOrAmbiguousClinicalSigs(String directions) {
            var rx = parse(directions);
            assertThat(rx.getQuantity()).as(directions).isEqualTo("0");
            assertThat(RxUtil.quantitySuggestionSites(rx)).as(directions).isZero();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "Take 1 tablet by mouth once daily as directed",
                "Use as directed"
        })
        void shouldLeaveQuantityUnset_forOpenEndedAsDirectedSigs(String directions) {
            var rx = parse(directions);
            assertThat(rx.getQuantity()).as(directions).isEqualTo("0");
            assertThat(rx.isDurationSpecifiedByUser()).as(directions).isFalse();
        }
    }
}
