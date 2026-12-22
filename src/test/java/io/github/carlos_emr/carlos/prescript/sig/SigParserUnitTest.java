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

import io.github.carlos_emr.carlos.prescript.sig.ParsedSig.QuantityEligibility;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;

/**
 * Component unit tests for {@link SigParser}, {@link DoseParser}, {@link ScheduleParser},
 * {@link EyeSiteResolver}, and {@link DispenseCalculator}.
 *
 * @since 2026-12-15
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigParser, DoseParser, ScheduleParser, and EyeSiteResolver")
class SigParserUnitTest {

    private final SigParser parser = SigParser.DEFAULT;

    /** How the parse-time ratio of the taper test is measured; see that test. */
    private static final int TIMING_WARM_UP_PARSES = 20;
    private static final int TIMING_RUNS = 7;
    private static final int TIMING_ATTEMPTS = 5;
    private static final double TIMING_RATIO_LIMIT = 7.0;

    /**
     * Reads {@code text} as one step the way {@code SigParser} does: its eye sites as the lexer reads
     * them in {@code context}, its dosing clause, the eye-dose clause of its first taper segment, its
     * end marker and where its first sentence ends when a later sentence adds a dose.
     */
    private static SigStep step(String text, LexContext context) {
        SigClauseSplitter splitter = SigClauseSplitter.DEFAULT;
        List<SigToken> tokens = SigLexer.DEFAULT.tokenize(text, context);
        List<SigToken> eyeSites = tokens.stream()
                .filter(token -> token.kind() == SigToken.Kind.EYE_SITE).toList();
        String dosing = splitter.dosingClause(text);
        List<String> segments = splitter.splitTaperSteps(text);
        EyeSiteResolver.EyeDoseClause eyeDose = EyeSiteResolver.DEFAULT.eyeDoseClause(
                segments.size() == 1 ? dosing : splitter.dosingClause(segments.get(0)), eyeSites);
        return new SigStep(1, text, dosing, eyeDose, splitter.isTaperEndMarker(text),
                splitter.laterDoseSentenceBreak(dosing, tokens),
                splitter.laterDoseSentenceBreak(eyeDose.text(), tokens), eyeSites);
    }

    @Test
    void shouldParseStandardOralPrescriptionIntoCalculableAst() {
        ParsedSig sig = parser.parse("Take 1 tablet PO BID x 14 days", ProductContext.EMPTY);

        assertThat(sig.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
        assertThat(sig.method()).isEqualTo("Take");
        assertThat(sig.route()).isEqualTo("PO");
        assertThat(sig.frequencyCode()).isEqualTo("BID");
        assertThat(sig.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(sig.maxDose()).isEqualTo(ExactAmount.ONE);
        assertThat(sig.duration()).isEqualTo("14");
        assertThat(sig.durationUnit()).isEqualTo("D");
        assertThat(sig.durationSpecifiedByUser()).isTrue();
        assertThat(sig.suggestedQuantity()).isEqualTo(28);
        assertThat(sig.steps()).hasSize(1);
    }

    @Test
    void shouldConvertStrengthAndSumTaperStepsBeforeRounding() {
        ProductContext pred5 = new ProductContext("TABLET", "5.0mg", "", "", "", "", false);
        ParsedSig strength = parser.parse("Take 10 mg PO daily x 7 days", pred5);
        assertThat(strength.minDose()).isEqualTo(ExactAmount.parse("2"));
        assertThat(strength.suggestedQuantity()).isEqualTo(14);

        ParsedSig taper = parser.parse("Take 1 1/2 tabs daily x 3 days, then 1/2 tab daily x 3 days", ProductContext.EMPTY);
        assertThat(taper.tapered()).isTrue();
        assertThat(taper.steps()).hasSize(2);
        assertThat(taper.duration()).isEqualTo("6");
        assertThat(taper.durationUnit()).isEqualTo("D");
        assertThat(taper.suggestedQuantity()).isEqualTo(6);
    }

    @Test
    void shouldResolveOphthalmicBilateralAndBlankFormOu() {
        ParsedSig blankFormOu = parser.parse("1 drop OU BID x 10 days", ProductContext.EMPTY);
        assertThat(blankFormOu.route()).isEqualTo("OU");
        assertThat(blankFormOu.dispensingSites()).isEqualTo(2);
        assertThat(blankFormOu.suggestedQuantity()).isEqualTo(40);
        assertThat(parser.parse("1 drop OU BID", ProductContext.ofForm("")).suggestionSites()).isEqualTo(2);

        SigClarification odAmbiguous = parser.parse("Instill 1 drop OD x 7 days", ProductContext.ofForm("OPHTHALMIC SOLUTION")).saveBlocker();
        assertThat(odAmbiguous).isEqualTo(SigClarification.OD);
        assertThat(odAmbiguous.message()).contains("OD can mean right eye or once daily");
    }

    @Test
    void shouldCalculateIntermittentCyclesAndRefuseDaytimeHourly() {
        ParsedSig onOff = parser.parse("Take 1 tab daily 5 days on 2 days off x 4 weeks", ProductContext.EMPTY);
        assertThat(onOff.suggestedQuantity()).isEqualTo(20);
        assertThat(onOff.duration()).isEqualTo("4");
        assertThat(onOff.durationUnit()).isEqualTo("W");

        ParsedSig altWeek = parser.parse("Take 1 tab BID every other week x 4 weeks", ProductContext.EMPTY);
        assertThat(altWeek.suggestedQuantity()).isEqualTo(28);

        ParsedSig daytimeHourly = parser.parse("Instill 1 drop OS Q2H during daytime x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(daytimeHourly.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(daytimeHourly.suggestedQuantity()).isNull();
    }

    @Test
    void shouldSupplyTheWrittenCourse_whenAVitalSignHoldsADose() {
        ParsedSig hold = parser.parse("Take 1 tab daily x 30 days. Hold if SBP < 100.", ProductContext.EMPTY);
        assertThat(hold.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
        assertThat(hold.suggestedQuantity()).isEqualTo(30);
    }

    @Test
    void shouldWithholdQuantity_whenTheWrittenDispenseCountDisagrees() {
        ParsedSig conflict = parser.parse("Take 1 tab daily x 30 days. Dispense 15 tablets.", ProductContext.EMPTY);
        assertThat(conflict.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(conflict.suggestedQuantity()).isZero();
        assertThat(conflict.clarifications()).anyMatch(clarification -> clarification.message().contains("dispensing quantity"));
    }

    @Test
    @DisplayName("should read OU between two amounts as the French alternative, whatever its capitalization")
    void shouldReadOuAsAlternative_whenItJoinsTwoDoseAmounts() {
        ProductContext tablet = new ProductContext("TABLET", "500.0mg", "", "", "", "", false);
        for (String sig : List.of(
                "Take 1 ou 2 tabs PO daily x 10 days",
                "Take 1 OU 2 tabs PO daily x 10 days",
                "Take 1 Ou 2 tabs PO daily x 10 days",
                "Take one ou 2 tabs PO daily x 10 days")) {
            ParsedSig parsed = parser.parse(sig, tablet);

            assertThat(parsed.route()).as(sig).isEqualTo("PO");
            assertThat(parsed.dispensingSites()).as(sig).isEqualTo(1);
            assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.ONE);
            assertThat(parsed.maxDose()).as(sig).isEqualTo(ExactAmount.parse("2"));
            assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(20);
            assertThat(parser.parse(sig, ProductContext.ofForm("TABLET")).suggestionSites()).as(sig).isEqualTo(1);
            assertThat(parser.parse(sig, ProductContext.ofForm("TABLET")).saveBlocker()).as(sig).isNull();
        }

        ParsedSig blankForm = parser.parse("Take 1 OU 2 tabs daily x 10 days", ProductContext.EMPTY);
        assertThat(blankForm.route()).isEmpty();
        assertThat(blankForm.dispensingSites()).isEqualTo(1);
        assertThat(blankForm.suggestedQuantity()).isEqualTo(20);
    }


    @Test
    @DisplayName("should keep OU as both eyes when the number after it counts administrations or the product is ophthalmic")
    void shouldKeepBothEyes_whenOuIsNotBetweenTwoDoseAmounts() {
        for (String sig : List.of("1 OU 2 times daily x 7 days", "1 OU 2 x daily x 7 days")) {
            ParsedSig parsed = parser.parse(sig, ProductContext.EMPTY);

            assertThat(parsed.route()).as(sig).isEqualTo("OU");
            assertThat(parsed.frequencyCode()).as(sig).isEqualTo("BID");
            assertThat(parsed.dispensingSites()).as(sig).isEqualTo(2);
            assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(28);
        }

        ParsedSig ophthalmic = parser.parse("Instill 2 OU 3 times daily x 14 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));
        assertThat(ophthalmic.route()).isEqualTo("OU");
        assertThat(ophthalmic.minDose()).isEqualTo(ExactAmount.parse("2"));
        assertThat(ophthalmic.maxDose()).isEqualTo(ExactAmount.parse("2"));
        assertThat(ophthalmic.suggestedQuantity()).isEqualTo(168);

        // A number that is part of a name is not an amount, so OU after it is still both eyes.
        assertThat(parser.parse("Use vitamin B12 OU 2 drops daily", ProductContext.EMPTY).route()).isEqualTo("OU");
    }

    @Test
    @DisplayName("should read the first sentence's dose when a later verb sentence adds a dose")
    void shouldReadTheFirstDose_whenALaterSentenceAddsADose() {
        for (String form : List.of("TABLET", "CAPSULE")) {
            ParsedSig parsed = parser.parse("1 tab BID x 7 days. Use 2 puffs before exercise", ProductContext.ofForm(form));

            assertThat(parsed.minDose()).as(form).isEqualTo(ExactAmount.ONE);
            assertThat(parsed.maxDose()).as(form).isEqualTo(ExactAmount.ONE);
            assertThat(parsed.method()).as(form).isEmpty();
            assertThat(parsed.route()).as(form).isEmpty();
            assertThat(parsed.frequencyCode()).as(form).isEmpty();
            assertThat(parsed.duration()).as(form).isEqualTo("7");
            assertThat(parsed.durationUnit()).as(form).isEqualTo("D");
            assertThat(parsed.suggestedQuantity()).as(form).isNull();
            assertThat(parsed.eligibility()).as(form).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        }

        // Control: a verb in the first sentence already opened the first dose.
        ParsedSig control = parser.parse("Take 1 tab daily x 30 days. Take 2 tabs at night", ProductContext.ofForm("TABLET"));
        assertThat(control.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(control.method()).isEqualTo("Take");
        assertThat(control.frequencyCode()).isEmpty();
        assertThat(control.suggestedQuantity()).isNull();
        assertThat(control.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
    }

    @Test
    @DisplayName("should take no dose from a mixed number whose fraction cannot be read")
    void shouldWithholdDose_whenMixedNumberFractionIsMalformed() {
        ProductContext tablet = ProductContext.ofForm("TABLET");
        for (String sig : List.of(
                "Take 1 1/0 tablet PO BID x 7 days",
                "Take 1 3/2 tablet PO BID x 7 days",
                "Take 1 0/2 tablet PO BID x 7 days",
                "Take 1 3/2 BID x 7 days")) {
            ParsedSig parsed = parser.parse(sig, tablet);

            assertThat(parsed.minDose().isZero()).as(sig).isTrue();
            assertThat(parsed.maxDose().isZero()).as(sig).isTrue();
            assertThat(parsed.eligibility()).as(sig).isEqualTo(QuantityEligibility.MANUAL_ONLY);
            assertThat(parsed.suggestedQuantity()).as(sig).isNull();
        }

        // Controls: a readable mixed number, and a count written before a combination strength.
        assertThat(parser.parse("Take 1 1/2 tablet PO BID x 7 days", tablet).minDose()).isEqualTo(ExactAmount.parse("3/2"));
        ParsedSig combination = parser.parse("Take 1 875/125 tab BID x 7 days", tablet);
        assertThat(combination.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(combination.suggestedQuantity()).isEqualTo(14);
    }

    @Test
    @DisplayName("should read a hyphen with spaces around it as a dose range")
    void shouldReadDoseRange_whenSpacesSurroundTheHyphen() {
        ParsedSig spaced = parser.parse("Take 2 - 4 daily x 7 days", ProductContext.ofForm("TABLET"));

        assertThat(spaced.minDose()).isEqualTo(ExactAmount.parse("2"));
        assertThat(spaced.maxDose()).isEqualTo(ExactAmount.parse("4"));
        assertThat(spaced.suggestedQuantity()).isEqualTo(28);
        assertThat(parser.parse("Take 2-4 daily x 7 days", ProductContext.ofForm("TABLET")).minDose())
                .isEqualTo(spaced.minDose());
    }

    @Test
    @DisplayName("should convert a strength in international units, spelled out or abbreviated")
    void shouldConvertInternationalUnits_whenProductStrengthSpellsTheUnitOut() {
        ProductContext spelled = new ProductContext("TABLET", "1000 international units", "", "", "", "", false);
        for (String sig : List.of(
                "Take 2000 international units PO daily x 30 days",
                "Take 2000 IU PO daily x 30 days")) {
            ParsedSig parsed = parser.parse(sig, spelled);

            assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.parse("2"));
            assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(60);
        }
        assertThat(spelled.unitsPerDose("2000", "2000", "IU")).containsExactly("2", "2");
        assertThat(new ProductContext("TABLET", "1000 IU", "", "", "", "", false).unitsPerDose("2000", "2000", "IU"))
                .containsExactly("2", "2");
        // Two strengths are still a combination product with no single strength.
        assertThat(new ProductContext("TABLET", "1000 international units/500 mg", "", "", "", "", false)
                .singleStrength()).isNull();
    }

    @Test
    @DisplayName("should not suggest half a capsule for a strength range with no product strength")
    void shouldWithholdDose_whenStrengthRangeWouldSplitAnUnsplittableForm() {
        ParsedSig capsule = parser.parse("Take 100-150 mg BID for 7 days", ProductContext.ofForm("CAPSULE"));
        assertThat(capsule.maxDose().isZero()).isTrue();
        assertThat(capsule.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        assertThat(capsule.suggestedQuantity()).isNull();
        assertThat(ProductContext.ofForm("CAPSULE").unitsPerDose("100", "150", "mg")).containsExactly("0", "0");
        assertThat(ProductContext.ofForm("CAPSULE").unitsPerDose("100", "200", "mg")).containsExactly("1", "2");

        ParsedSig tablet = parser.parse("Take 100-150 mg BID for 7 days", ProductContext.ofForm("TABLET"));
        assertThat(tablet.maxDose()).isEqualTo(ExactAmount.parse("1.5"));
        assertThat(tablet.suggestedQuantity()).isEqualTo(21);
    }

    @Test
    @DisplayName("should keep the frequency and dose when a parenthesis restates a strength in product units")
    void shouldKeepFrequencyAndDose_whenParenthesisRestatesTheStrength() {
        ProductContext tenMg = new ProductContext("TABLET", "10.0mg", "", "", "", "", false);
        ParsedSig restated = parser.parse("Take 10 mg (1 tablet PO BID) x 7 days", tenMg);
        assertThat(restated.frequencyCode()).isEqualTo("BID");
        assertThat(restated.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(restated.suggestedQuantity()).isEqualTo(14);
        assertThat(parser.parse("Take 10 mg (1 tablet PO BID) x 7 days", ProductContext.ofForm("TABLET")).suggestionSites()).isEqualTo(1);

        ParsedSig unknownStrength = parser.parse("Take 10 mg (1 tablet PO BID) x 7 days", ProductContext.ofForm("TABLET"));
        assertThat(unknownStrength.suggestedQuantity()).isEqualTo(14);

        ParsedSig halfTablet = parser.parse("Take 2.5 mg (half tablet PO daily) x 30 days",
                new ProductContext("TABLET", "5.0mg", "", "", "", "", false));
        assertThat(halfTablet.minDose()).isEqualTo(ExactAmount.parse("1/2"));
        assertThat(halfTablet.suggestedQuantity()).isEqualTo(15);

        ParsedSig mixedNumber = parser.parse("Take 15 mg (1 1/2 tablets PO daily) x 30 days", tenMg);
        assertThat(mixedNumber.frequencyCode()).isEqualTo("OD");
        assertThat(mixedNumber.minDose()).isEqualTo(ExactAmount.parse("3/2"));
        assertThat(mixedNumber.suggestedQuantity()).isEqualTo(45);
    }

    @Test
    @DisplayName("should read a microgram strength before a parenthesis the same way in either letter case")
    void shouldKeepFrequencyAndDose_whenRestatedMicrogramStrengthIsUpperCase() {
        ProductContext fiftyMcg = new ProductContext("TABLET", "50.0mcg", "", "", "", "", false);
        // Upper-casing the micro sign gives the Greek capital mu (U+039C), which matches the
        // lower-case letter only when the case-insensitive match is Unicode-aware.
        for (String unit : List.of("mcg", "µg", "μg", "ΜG")) {
            ParsedSig restated = parser.parse("Take 50 " + unit + " (1 tablet PO BID) x 7 days", fiftyMcg);

            assertThat(restated.frequencyCode()).as(unit).isEqualTo("BID");
            assertThat(restated.minDose()).as(unit).isEqualTo(ExactAmount.ONE);
            assertThat(restated.suggestedQuantity()).as(unit).isEqualTo(14);
        }
        ParsedSig contradictsProduct = parser.parse("Take 100 ΜG (1 tablet PO BID) x 7 days", fiftyMcg);
        assertThat(contradictsProduct.frequencyCode()).isEmpty();
        assertThat(contradictsProduct.minDose().isZero()).isTrue();
        assertThat(contradictsProduct.suggestedQuantity()).isNull();
    }

    @Test
    @DisplayName("should still withhold the frequency when the amount before a parenthesis is a supply or contradicts the product")
    void shouldWithholdFrequency_whenOuterAmountIsNotARestatedStrength() {
        ProductContext tenMg = new ProductContext("TABLET", "10.0mg", "", "", "", "", false);
        for (String sig : List.of(
                "7 tablets (1 PO OD) x 7 days",
                "Take 10 mg (2 tablets PO BID) x 7 days",
                "Take 15 mg (2 1/2 tablets PO daily) x 30 days",
                "Take 300 units (10 units PO daily) x 30 days")) {
            ParsedSig parsed = parser.parse(sig, tenMg);

            assertThat(parsed.frequencyCode()).as(sig).isEmpty();
            assertThat(parsed.minDose().isZero()).as(sig).isTrue();
            assertThat(parsed.suggestedQuantity()).as(sig).isNull();
        }
        ParsedSig gramSupply = parser.parse("Apply 30 g (1 g BID)", ProductContext.ofForm("CREAM"));
        assertThat(gramSupply.frequencyCode()).isEmpty();
        assertThat(gramSupply.minDose().isZero()).isTrue();
    }

    @Test
    @DisplayName("should ask for clarification when an allocated eye total is restated with a different count")
    void shouldRequireClarification_whenAllocatedEyeTotalIsRestatedDifferently() {
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        for (String sig : List.of(
                "Instill 2 drops total, 1 drop each eye, 3 drops total BID x 7 days",
                "Instill 2 drops total, 1 drop each eye, a total of 3 drops BID x 7 days")) {
            ParsedSig parsed = parser.parse(sig, eyeDrops);

            assertThat(parsed.eligibility()).as(sig).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
            assertThat(parsed.dispensingSites()).as(sig).isZero();
            assertThat(parsed.suggestedQuantity()).as(sig).isNull();
        }

        ParsedSig consistent = parser.parse(
                "Instill 2 drops total, 1 drop each eye, 2 drops total BID x 7 days", eyeDrops);
        assertThat(consistent.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
        assertThat(consistent.dispensingSites()).isEqualTo(1);
        assertThat(consistent.suggestedQuantity()).isEqualTo(28);
    }

    @Test
    @DisplayName("should ask for clarification when a later drop count contradicts the amount it is written as")
    void shouldRequireClarification_whenLaterDropCountContradictsItsOwnLabel() {
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        for (String sig : List.of(
                // A later total that equals the per-eye amount is still a different total.
                "Instill 2 drops total, 1 drop each eye, 1 drop total BID x 7 days",
                "Instill 2 drops total, 1 drop each eye, total of 1 drop BID x 7 days",
                "Instill 2 drops total, 1 drop each eye, 1 drop in total BID x 7 days",
                // A later per-eye count that equals the total is still a different per-eye amount.
                "Instill 4 drops total, 2 drops each eye, 4 drops OU BID x 7 days",
                // The total that closes one count does not label the next count as a supply.
                "Instill 2 drops total, 1 drop each eye, 2 drops total, 3 drops total BID x 7 days",
                // The same conflicts when the per-eye amount is written first.
                "Instill 1 drop each eye, 2 drops total, 3 drops total BID x 7 days",
                "Instill 1 drop each eye, 2 drops total, 1 drop total BID x 7 days")) {
            ParsedSig parsed = parser.parse(sig, eyeDrops);

            assertThat(parsed.eligibility()).as(sig).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
            assertThat(parsed.dispensingSites()).as(sig).isZero();
            assertThat(parsed.suggestedQuantity()).as(sig).isNull();
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Instill 2 drops total, 1 drop each eye, 1 drop BID x 7 days | 1 | 28",
            "Instill 2 drops total, 1 drop each eye, 2 drops BID x 7 days | 1 | 28",
            "Instill 4 drops total, 2 drops each eye, 2 drops OU BID x 7 days | 1 | 56",
            "Instill 2 drops total, 1 drop each eye, 2 drops total, 2 drops total BID x 7 days | 1 | 28",
            "Instill 2 drops total, 1 drop each eye BID x 7 days, max 6 drops daily | 1 | 28",
            "Instill 1 drop each eye, 2 drops total BID x 7 days | 2 | 28",
            "Instill 1 drop each eye, 2 drops total, 2 drops BID x 7 days | 2 | 28",
            "Instill 1 drop each eye, 2 drops total BID x 7 days, max 6 drops daily | 2 | 28"
    })
    @DisplayName("should keep the allocation when a later drop count restates it or is a labelled ceiling")
    void shouldKeepAllocation_whenLaterDropCountAgreesWithIt(String sig, int sites, int quantity) {
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
        assertThat(parsed.dispensingSites()).isEqualTo(sites);
        assertThat(parsed.suggestedQuantity()).isEqualTo(quantity);
    }

    @Test
    @DisplayName("should check a written course drop count even when the quantity is recorded in another unit")
    void shouldValidateCourseDropCount_whenQuantityUnitIsRecorded() {
        ProductContext bottle = new ProductContext("OPHTHALMIC SOLUTION", "", "", "bottle", "1", "", false);

        ParsedSig matching = parser.parse("Instill 1 drop OU BID x 10 days (40 drops)", bottle);
        assertThat(matching.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        assertThat(matching.clarifications()).isEmpty();
        assertThat(matching.frequencyCode()).isEqualTo("BID");
        assertThat(matching.dispensingSites()).isEqualTo(2);
        assertThat(matching.suggestedQuantity()).isNull();

        ParsedSig mismatched = parser.parse("Instill 1 drop OU BID x 10 days (30 drops)", bottle);
        assertThat(mismatched.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(mismatched.clarifications()).isNotEmpty();
    }

    @Test
    @DisplayName("should not read a threshold written with an equals sign as the dose")
    void shouldNotTakeThresholdAsDose_whenComparisonUsesEqualsSign() {
        ProductContext tablet = ProductContext.ofForm("TABLET");
        assertThat(parser.parse("INR = 3 BID", tablet).minDose().isZero()).isTrue();
        assertThat(parser.parse("INR < 3 BID", tablet).minDose().isZero()).isTrue();

        for (String sig : List.of(
                "Take 1 tab if INR = 3 BID x 7 days",
                "Take 1 tab if INR == 3 BID x 7 days",
                "Take 1 tab if SBP != 140 BID x 7 days",
                "Take 1 tab if A1C = 7 BID x 7 days",
                "Take 1 tab if INR < 3 BID x 7 days")) {
            ParsedSig parsed = parser.parse(sig, tablet);

            assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.ONE);
            assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(14);
        }

        // An equals sign after an amount restates the dose; it does not compare anything.
        for (String sig : List.of("1000 mg = 2 tabs po bid x 7 days", "Take 1000 mg (= 2 tabs) po bid x 7 days")) {
            ParsedSig parsed = parser.parse(sig, tablet);

            assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.parse("2"));
            assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(28);
        }
        // With nothing before it, an equals sign has no measurement to compare.
        assertThat(SigVocabulary.isDatedOrCompared("= 2 tabs", 2)).isFalse();
        assertThat(SigVocabulary.isDatedOrCompared("INR = 3", 6)).isTrue();
    }

    @Test
    @DisplayName("should keep the prescribed frequency when wide spacing separates an indication from its measurement")
    void shouldKeepFrequency_whenWideSpacingFollowsTheIndicationWord() {
        for (String gap : List.of(" ", " ".repeat(70), "\t".repeat(70))) {
            ParsedSig parsed = parser.parse("Take 1 tablet for" + gap + "BP twice daily for 7 days",
                    ProductContext.ofForm("TABLET"));

            assertThat(parsed.frequencyCode()).as("gap of %d characters", gap.length()).isEqualTo("BID");
            assertThat(parsed.suggestedQuantity()).as("gap of %d characters", gap.length()).isEqualTo(14);
        }

        ParsedSig monitoring = parser.parse("Check BP twice daily", ProductContext.ofForm("TABLET"));
        assertThat(monitoring.frequencyCode()).isEmpty();
        assertThat(monitoring.suggestedQuantity()).isNull();

        // A verb without its "to", and "for" glued to a number, do not give the measurement as a reason.
        for (String sig : List.of(
                "Take 1 tablet control BP twice daily for 7 days",
                "Take 1 tablet x7for BP twice daily")) {
            ParsedSig notAnIndication = parser.parse(sig, ProductContext.ofForm("TABLET"));

            assertThat(notAnIndication.frequencyCode()).as(sig).isEmpty();
            assertThat(notAnIndication.suggestedQuantity()).as(sig).isNull();
        }
    }

    /**
     * Many measurement ranges sharing one condition return within the budget. Above {@code SigText.MAX_LENGTH} these directions are no longer parsed, so this test now exercises only the length bound; the scan tests are the families repeated up to the bound in {@code RxUtilComprehensiveParserUnitTest.WhitespaceRunsAndLengthBound}.
     */
    @Test
    @DisplayName("should parse measurement ranges that share one conditional clause within the time budget")
    void shouldParseWithinTimeBudget_whenManyMeasurementRangesShareOneCondition() {
        // Before the clause condition was tracked incrementally, every retained range rescanned the
        // clause from its start: 4,000 ranges took several seconds. This is a budget, not a scaling proof.
        String sig = "Take 1 tab daily if BP 120-130 daily " + "and BP 130-140 daily ".repeat(4000);
        parser.parse("Take 1 tab daily x 7 days", ProductContext.EMPTY);

        ParsedSig parsed = assertTimeout(Duration.ofSeconds(2), () -> parser.parse(sig, ProductContext.EMPTY));

        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        assertThat(parsed.suggestedQuantity()).isNull();
    }

    @Test
    @DisplayName("should not ask a custom note to reconcile a dispensing count it has no quantity for")
    void shouldNotClarifyDispensingCount_whenContextIsCustomNote() {
        ProductContext customNote = new ProductContext("", "", "", "", "", "", true);
        ProductContext productCard = new ProductContext("TABLET", "10.0mg", "", "", "", "", false);

        for (String sig : List.of(
                "Take 1 tab daily x 30 days. Dispense 60 tablets",
                "Take 1-2 tabs q4-6h prn x 5 days. Dispense 20 tablets")) {
            ParsedSig note = parser.parse(sig, customNote);
            assertThat(note.clarifications()).as(sig).isEmpty();
            assertThat(note.eligibility()).as(sig).isEqualTo(QuantityEligibility.CALCULABLE);

            ParsedSig card = parser.parse(sig, productCard);
            assertThat(card.clarifications()).as(sig)
                    .anyMatch(clarification -> clarification.message().contains("dispensing quantity"));
            assertThat(card.eligibility()).as(sig).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
            assertThat(card.suggestedQuantity()).as(sig).isZero();
        }
    }

    @ParameterizedTest(name = "{0} -> {1}, qty {2}")
    @CsvSource(delimiter = '|', value = {
            "Take 1 tablet daily x 7 days on an empty stomach | OD | 7",
            "Take 1 tablet daily for 2 weeks on waking | OD | 14",
            "Take 1 tablet daily x 7 days on days of dialysis | OD | 7",
            "Take 1 tablet daily x 21 days on a 28 day cycle | OD | 21",
            "Take 1 tablet daily x 2 weeks on then stop | OD | 14",
            "Take 1 tablet daily for 3 weeks on, 1 week off x 12 weeks | OD | 63",
            "Take 1 tablet daily for 3 weeks on and 1 week off x 12 weeks | OD | 63",
            "Take 1 tablet daily 21 days on / 7 days off x 12 weeks | OD | 63"
    })
    @DisplayName("should read on after a course as a preposition unless a cycle is written")
    void shouldKeepSchedule_whenOnAfterCourseOpensNoCycle(String sig, String frequency, int quantity) {
        ParsedSig parsed = parser.parse(sig, new ProductContext("TABLET", "10.0mg", "", "", "", "", false));

        assertThat(parsed.frequencyCode()).isEqualTo(frequency);
        assertThat(parsed.suggestedQuantity()).isEqualTo(quantity);
        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.CALCULABLE);
    }

    @Test
    @DisplayName("should withhold the quantity when an on/off cycle is written without a course it divides")
    void shouldWithholdQuantity_whenOnOffCycleHasNoWholeCourse() {
        for (String sig : List.of(
                "Take 1 tablet daily 21 days on, 7 off",
                "Take 1 tablet daily 3 weeks on with 1 week off x 12 weeks",
                "Take 1 tablet daily x 3 weeks on.",
                "Take 1 tablet daily x 3 weeks on",
                "Take 1 tablet daily x 2 weeks on/off",
                "Take 1 tablet daily x 5 days on 2 days off")) {
            ParsedSig parsed = parser.parse(sig, new ProductContext("TABLET", "10.0mg", "", "", "", "", false));

            assertThat(parsed.frequencyCode()).as(sig).isEmpty();
            assertThat(parsed.suggestedQuantity()).as(sig).isNull();
            assertThat(parsed.eligibility()).as(sig).isEqualTo(QuantityEligibility.MANUAL_ONLY);
        }
    }

    @ParameterizedTest(name = "{0} keeps {1}")
    @CsvSource(delimiter = '|', value = {
            "Use 1 and 1/2mL SL BID prn for 1 week          | BID",
            "take 1 and 1/2mL orally every 12 hours x 30 days | Q12H",
            "Take 1 and 1/2 mL PO TID x 7 days              | TID"
    })
    void shouldKeepTheFrequency_whenAMixedNumberWithAndHasItsUnitAgainstTheFraction(String sig, String frequency) {
        ParsedSig parsed = parser.parse(sig, new ProductContext("TABLET", "500.0mg", "", "", "", "", false));

        assertThat(parsed.frequencyCode()).as(sig).isEqualTo(frequency);
        assertThat(parsed.clarifications()).as(sig).isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "Use 1 ou 2 drop orally 5/7 QID",
            "Take 3/7 daily",
            "Apply thinly 5/7 BID"
    })
    void shouldReadNoDose_whenTheAmountIsAFractionOverSeven(String sig) {
        ParsedSig parsed = parser.parse(sig, new ProductContext("TABLET", "500.0mg", "", "", "", "", false));

        assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.ZERO);
        assertThat(parsed.maxDose()).as(sig).isEqualTo(ExactAmount.ZERO);
    }

    @ParameterizedTest(name = "{0} on {1} {2} reads {3} to {4}")
    @CsvSource(delimiter = '|', value = {
            "Inhale 200 mcg BID x 30 days   | ''          | ''           | 0 | 0",
            "Inject 1-2 mg SC daily         | TABLET      | 1000.0iu     | 0 | 0",
            "Inhale two mg TID x 7 days     | ''          | ''           | 0 | 0",
            "Inject one mg SC daily         | INJECTION   | 0.5mg        | 2 | 2",
            "Inhale 200 mcg BID x 30 days   | AEROSOL     | 100.0mcg/act | 2 | 2",
            "Take 5 mg daily x 7 days       | TABLET      | ''           | 1 | 1",
            "Take two mg daily x 7 days     | TABLET      | 500.0mg      | 2 | 2"
    })
    void shouldConvertAMassByTheProductStrengthOnly_whenTheMethodIsACountedMethod(
            String sig, String form, String dosage, int minimum, int maximum) {
        ParsedSig parsed = parser.parse(sig, new ProductContext(form, dosage, "", "", "", "", false));

        // The last two rows are Take, which the base parser read: a mass with no strength is one unit,
        // and a number word is a count whatever unit follows it. Both are kept as the base parser saved them.
        assertThat(parsed.minDose().compareValueTo(ExactAmount.parse(String.valueOf(minimum)))).as(sig).isZero();
        assertThat(parsed.maxDose().compareValueTo(ExactAmount.parse(String.valueOf(maximum)))).as(sig).isZero();
    }

    @Test
    void shouldCountNoUnits_whenAProductHasNoStrengthAndOnlyItsStrengthMayConvert() {
        ProductContext noStrength = new ProductContext("TABLET", "", "", "", "", "", false);
        ProductContext strength = new ProductContext("TABLET", "5.0mg", "", "", "", "", false);

        assertThat(noStrength.unitsPerDoseByStrength("5", "10", "mg")).containsExactly("0", "0");
        assertThat(noStrength.unitsPerDose("5", "10", "mg")).containsExactly("1", "2");
        assertThat(strength.unitsPerDoseByStrength("5", "10", "mg")).containsExactly("1", "2");
    }

    /**
     * What {@code OU} is between two amounts is the lexer's one answer, read from the administration
     * text with its written fractions as numbers: "one and a half OU 2 tabs" on a blank form is the
     * French alternative "1 1/2 or 2", as its digit spelling is, not an eye site.
     */
    @Test
    void shouldReadOuAsItsDigitSpellingIs_whenAFractionIsWrittenInWords() {
        ParsedSig words = parser.parse("Take one and a half OU 2 tabs daily x 7 days", ProductContext.ofForm(""));
        ParsedSig digits = parser.parse("Take 1 1/2 OU 2 tabs daily x 7 days", ProductContext.ofForm(""));

        assertThat(words.route()).isEmpty();
        assertThat(words.minDose().compareValueTo(ExactAmount.parse("1.5"))).isZero();
        assertThat(words.maxDose().compareValueTo(ExactAmount.parse("2"))).isZero();
        assertThat(words.dispensingSites()).isEqualTo(1);
        assertThat(words.suggestedQuantity()).isEqualTo(14);
        assertThat(words).usingRecursiveComparison().ignoringFields("rawText").isEqualTo(digits);
    }

    @Test
    @DisplayName("should read the dose against the written route and frequency when a dose change withholds the schedule")
    void shouldKeepTheWrittenDose_whenADoseChangeWithholdsTheSchedule() {
        String sig = "take 0.25 international units in each eye q8h when needed x 3 days, increase to 1 if needed";
        SigStep step = step(sig, new LexContext(true, true, false));
        ScheduleParser.ScheduleResult schedule = ScheduleParser.DEFAULT.readSchedule(step, true);
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(schedule.route()).isEmpty();
        assertThat(schedule.frequencySpan()).isNull();
        assertThat(schedule.frequencyCode()).isEmpty();
        assertThat(schedule.doseRoute()).isEqualTo("OU");
        assertThat(schedule.doseFrequencySpan()).isNotNull();
        assertThat(schedule.doseFrequencyCode()).isEqualToIgnoringCase("Q8H");
        assertThat(parsed.maxDose()).isEqualTo(ExactAmount.parse("0.25"));
        assertThat(parsed.route()).isEmpty();
        assertThat(parsed.frequencyCode()).isEmpty();
        assertThat(parsed.suggestedQuantity()).isNull();
    }

    @Test
    @DisplayName("should keep no dose from a taper dosed in units, whatever the question the whole reading asks")
    void shouldReadNoDose_whenAUnitTaperNeedsClarification() {
        ParsedSig parsed = parser.parse("Take 1000 IU po daily x 7 days then 20 IU IV daily x 7 days",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(parsed.maxDose().isZero()).isTrue();
        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(parsed.clarifications()).containsExactly(SigClarification.FREQUENCY);
    }

    @Test
    @DisplayName("should refuse a unit taper whose frequency only a later step writes")
    void shouldRefuseUnitTaper_whenOnlyOneStepWritesTheFrequency() {
        ParsedSig parsed = parser.parse("Use 0.25 IU at bedtime, then 2 tabs OD x 5 days", ProductContext.EMPTY);

        assertThat(parsed.frequencyCode()).isEmpty();
        assertThat(parsed.clarifications()).containsExactly(SigClarification.TAPER);
    }

    /**
     * Long runs of on-phrases and counselling sentences return within the budget. Above {@code SigText.MAX_LENGTH} these directions are no longer parsed, so this test now exercises only the length bound; the scan tests are the families repeated up to the bound in {@code RxUtilComprehensiveParserUnitTest.WhitespaceRunsAndLengthBound}.
     */
    @Test
    @DisplayName("should parse a long run of on-phrases and counselling sentences within the time budget")
    void shouldParseWithinTimeBudget_whenOnPhrasesAndCounsellingRepeat() {
        // Each look for an "off" half, a withholding condition or a missed-dose lead reads a bounded
        // window, so the cost stays proportional to the length. This is a budget, not a scaling proof.
        List<String> inputs = List.of(
                "Take 1 tab daily x 7 days " + "3 weeks on the arm ".repeat(3000),
                "Take 1 tab daily x 7 days. If you miss a dose " + "skip it and ".repeat(5000),
                "Take 1 tab daily x 7 days. " + "Hold the tablet under the tongue and ".repeat(2000),
                "Take 1 tab daily x 7 days. " + "Take an extra glass of water and ".repeat(2000));
        parser.parse("Take 1 tab daily x 7 days", ProductContext.EMPTY);

        assertTimeout(Duration.ofSeconds(10), () -> {
            for (String input : inputs) {
                assertThat(parser.parse(input, ProductContext.EMPTY)).isNotNull();
            }
        });
    }

    // Fix round 1 of #7327: outside the products where the abbreviation is a word, every answer is
    // the one the parser gave before the lexer decided ou and os.

    @ParameterizedTest(name = "{0} on {1} asks {2}")
    @CsvSource(delimiter = '|', value = {
        "1 os 2 drops BID x 7 days        | OPHTHALMIC SOLUTION | SEPARATE_EYES",
        "1 OS BID x 7 days ou as directed |                     | SEPARATE_EYES",
        "1 1/2 ou BID, OS only            |                     | SEPARATE_EYES",
        "1 ou 2 times daily x 7 days      | OPHTHALMIC SOLUTION | FREQUENCY"
    })
    void shouldKeepTheEyeQuestion_whenOsIsNeverOrAndOuIsReadOnce(String sig, String form, SigClarification blocker) {
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form == null ? "" : form));

        assertThat(parsed.saveBlocker()).isEqualTo(blocker);
    }

    @Test
    void shouldReadNoFrequency_whenLowerCaseOuJoinsTwoCountsOfAdministrations() {
        ParsedSig parsed = parser.parse("Take 1 tab 1 ou 2 times daily x 7 days",
                new ProductContext("TABLET", "500.0mg", "", "", "", "", false));

        assertThat(parsed.frequencyCode()).isEmpty();
        assertThat(parsed.suggestedQuantity()).isNull();
    }

    @Test
    void shouldReadNoFrequency_whenADottedSiteRepeatsAnAdditionalDoseOnABlankForm() {
        ParsedSig parsed = parser.parse("1 o.s. daily x 7 days. Then 1 additional o.s.",
                new ProductContext("", "", "", "bottle", "", "", false));

        assertThat(parsed.frequencyCode()).isEmpty();
    }

    @ParameterizedTest(name = "{0} on {1} saves route {2}")
    @CsvSource(delimiter = '|', value = {
        "1 drop PO BID x 7 days OU                    | OPHTHALMIC SOLUTION | OU",
        "1 drop OU PO BID x 7 days                    | OPHTHALMIC SOLUTION | PO",
        "1 drop OS BID x 7 days o.s.                  | OPHTHALMIC SOLUTION | o.s.",
        "1 drop OS. BID x 7 days, avoid the left eye  | OPHTHALMIC SOLUTION | OS",
        "Instill 1 drop both eyes BID. OU.            | OPHTHALMIC SOLUTION | OU",
        "1 Os BID x 7 days                            | ''                  | Os",
        "1 Ou BID x 7 days                            | ''                  | Ou"
    })
    void shouldSaveTheRouteAsBefore_whenAnEyeSiteEndsOrRepeatsTheDirections(String sig, String form, String route) {
        assertThat(parser.parse(sig, ProductContext.ofForm(form)).route()).isEqualTo(route);
    }

    // The same site written twice with a full stop stands twice, so the base parser saved no route
    // and, with OD written, asked which OD is meant; both answers are kept.
    @Test
    void shouldSaveNoRoute_whenTheSameSiteIsWrittenTwiceWithAFullStop() {
        ProductContext eye = ProductContext.ofForm("OPHTHALMIC SOLUTION");

        assertThat(parser.parse("1 drop OS. BID OS.", eye).route()).isEmpty();
        ParsedSig repeated = parser.parse("1 drop OD x 7 days OS. OS.", eye);
        assertThat(repeated.route()).isEmpty();
        assertThat(repeated.saveBlocker()).isEqualTo(SigClarification.OD);
        assertThat(repeated.suggestedQuantity()).isNull();
    }

    // Fix round 2 of #7327: the base parser blanked the round brackets of the dosing text before it
    // read a lower-case "ou" between two amounts as "or" for the route, and only there; every other
    // reading (the sites counted, the save blocker) kept the eye site.
    @ParameterizedTest(name = "{0} on {1} saves route {2}, blocker {3}, {4} sites")
    @CsvSource(delimiter = '|', nullValues = "null", value = {
        "Instill 1 ou (2 drops) BID x 7 days                         | OPHTHALMIC SOLUTION | ''  | ALLOCATION | 0",
        "Instill 1 drop os QID x 7 days 1/2 ou (28)                  | OPHTHALMIC SOLUTION | os  | null       | 2",
        "Instill 1 drop OS BID x 7 days, 1 ou (2 drops) at bedtime   | OPHTHALMIC SOLUTION | OS  | ALLOCATION | 0",
        "(1) ou 2 drops BID                                          | OPHTHALMIC SOLUTION | ''  | null       | 2",
        "0.5 ou (28 drops)                                           | ''                  | ''  | ALLOCATION | 0",
        "0.5 ou (28 drops)                                           | CAPSULE             | ''  | ALLOCATION | 0"
    })
    void shouldReadOuAsOrForTheRouteOnly_whenABracketStandsBesideIt(String sig, String form, String route,
            SigClarification blocker, int sites) {
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form));

        assertThat(parsed.route()).isEqualTo(route);
        assertThat(parsed.saveBlocker()).isEqualTo(blocker);
        assertThat(parsed.suggestionSites()).isEqualTo(sites);
    }

    @Test
    void shouldSaveTheBaseQuantity_whenABracketedOuFollowsTheSchedule() {
        ParsedSig parsed = parser.parse("Instill 1 drop os QID x 7 days 1/2 ou (28)",
                ProductContext.ofForm("OPHTHALMIC SOLUTION"));

        assertThat(parsed.frequencyCode()).isEqualTo("QID");
        assertThat(parsed.suggestedQuantity()).isEqualTo(56);
    }

    /**
     * A taper's clauses are read in one context decided per document: a step never rebuilds it from
     * the whole text, so the parse grows in proportion to the length. Four times the steps take about
     * four times as long (about 3.9 to 4.1 measured); rebuilding the context per step took about 10.4
     * on every attempt.
     *
     * <p>The measurement is made to hold under load without losing that power: both lengths are
     * parsed {@value #TIMING_WARM_UP_PARSES} times first, so the compiler has finished with the code
     * measured; the quarter and the whole are then timed in turn, so a busy moment slows both; each
     * time is the best of {@value #TIMING_RUNS} runs; and the ratio is the lowest of up to
     * {@value #TIMING_ATTEMPTS} attempts, since load can only raise it.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource({"'1 OS daily x 1 day, then '", "'1 tab x1d, then '"})
    void shouldGrowInProportionToTheLength_whenATaperRepeatsItsStep(String step) {
        int steps = 7_800 / step.length();
        String quarter = step.repeat(steps / 4);
        String whole = step.repeat(steps);
        for (int warmUp = 0; warmUp < TIMING_WARM_UP_PARSES; warmUp++) {
            parser.parse(quarter, ProductContext.EMPTY);
            parser.parse(whole, ProductContext.EMPTY);
        }

        double ratio = Double.MAX_VALUE;
        for (int attempt = 0; attempt < TIMING_ATTEMPTS && ratio >= TIMING_RATIO_LIMIT; attempt++) {
            ratio = Math.min(ratio, bestTimeRatio(whole, quarter));
        }

        assertThat(ratio).as("time for four times the steps, as a multiple of one quarter, lowest of %d attempts",
                TIMING_ATTEMPTS).isLessThan(TIMING_RATIO_LIMIT);
    }

    /** The best time to parse {@code whole} over the best time to parse {@code quarter}, timed in turn. */
    private double bestTimeRatio(String whole, String quarter) {
        long bestQuarter = Long.MAX_VALUE;
        long bestWhole = Long.MAX_VALUE;
        for (int run = 0; run < TIMING_RUNS; run++) {
            bestQuarter = Math.min(bestQuarter, parseNanos(quarter));
            bestWhole = Math.min(bestWhole, parseNanos(whole));
        }
        return (double) bestWhole / bestQuarter;
    }

    private long parseNanos(String sig) {
        long start = System.nanoTime();
        parser.parse(sig, ProductContext.EMPTY);
        return System.nanoTime() - start;
    }

    // A capital or dotted code outside the administration text (after a supply label), and an eye
    // code before one final line break, give the routes the base parser saved.
    @ParameterizedTest(name = "{0} saves route {1}")
    @CsvSource(delimiter = '|', value = {
        "Qty: 30 then O.S. 2 times os         | os",
        "Qty: 30 daily o.S. 2 1/2 ou mg Apply | ou"
    })
    void shouldReadTheSiteAsBefore_whenACodeStandsBeforeTheAdministrationText(String sig, String route) {
        assertThat(parser.parse(sig, ProductContext.EMPTY).route()).isEqualTo(route);
    }

    @Test
    void shouldSaveTheEndEyeCode_whenOneLineBreakEndsTheDirections() {
        assertThat(parser.parse("two INH o.S. \n", ProductContext.EMPTY).route()).isEqualTo("o.S.");
        assertThat(parser.parse("Chew .5 x 7 days o.S. ½ per os oS \n", ProductContext.EMPTY).route()).isEqualTo("oS");
    }

    // The base parser decided a blank form's eye context with the oral route wording set aside, so a
    // capital OU it then left between two amounts was the French "or", never the evidence that makes
    // the direction ophthalmic: one site is counted, as for any oral direction.
    @ParameterizedTest(name = "{0} suggests {1}")
    @CsvSource(delimiter = '|', value = {
        "1 OU per os 2 BID x 7 days         | 28",
        "1 OU p.o. 2 BID x 7 days           | 28",
        "1 per os OU 2 BID x 7 days         | 28",
        "Take 2 OU per os 1 daily x 10 days | 10"
    })
    void shouldCountOneSite_whenTheOralRouteLeavesACapitalOuBetweenAmounts(String sig, int quantity) {
        ParsedSig parsed = parser.parse(sig, ProductContext.EMPTY);
        assertThat(parsed.route()).isEqualTo("PO");
        assertThat(parsed.dispensingSites()).isEqualTo(1);
        assertThat(parsed.suggestionSites()).isEqualTo(1);
        assertThat(parsed.suggestedQuantity()).isEqualTo(quantity);
    }

    // A taper step is read with what the whole direction writes: a dotted code in a later step says
    // the first step's lower-case "os" is a site, so the first step's route is saved as before.
    @ParameterizedTest(name = "{0} saves route os")
    @ValueSource(strings = {
        "1 tab os daily x 7 days then 2 tabs os daily x 7 days o.u.",
        "1 tab os daily x 7 days then 2 tabs os daily x 7 days o.u.\n"
    })
    void shouldSaveTheFirstStepSite_whenADottedCodeEndsTheTaper(String sig) {
        ParsedSig parsed = parser.parse(sig, ProductContext.EMPTY);
        assertThat(parsed.tapered()).isTrue();
        assertThat(parsed.route()).isEqualTo("os");
    }

    @Test
    void shouldReadOuAsOrForTheRoute_whenItStandsBetweenTwoAmountsWithNoBracket() {
        ProductContext capsule = new ProductContext("CAPSULE", "", "", "", "", "", false);
        assertThat(parser.parse("times daily one Ou 2/52 2/52 Qty: 30 1-2 o.s. gtt one oU", capsule).route())
                .isEmpty();
    }

    // Whether a capital OU between two amounts is the French "or" is asked of the administration
    // text, as the base parser asked it: eye wording that stands only in a supply note or a label
    // leaves the "or", so the two amounts are a dose range and one site is counted. One reading
    // decides both the dose and the sites.
    @ParameterizedTest(name = "{0} ({1}) is 1 to {2}, quantity {3}")
    @CsvSource(delimiter = '|', value = {
        "Dispense 30 drops. Take 1 OU 2 tabs BID x 7 days           | ''      | 2   | 28",
        "Qty: 30 eye drops. Take 1 OU 2 tabs BID x 7 days           | ''      | 2   | 28",
        "Dispense 1 bottle (eye drops). 1 OU 2 tabs daily x 10 days | ''      | 2   | 20",
        "Dispense 30 drops. Take 1 OU 2 caps TID x 5 days           | ''      | 2   | 30",
        "Dispense 30 drops. Take 1 OU 2 tabs BID x 7 days per os    | ''      | 2   | 28",
        "Dispense 30 drops. Take 1 OU 1.5 tabs BID x 7 days         | ''      | 1.5 | 21",
        "Dispense 30 drops. Take 1 OU 2 tabs BID x 7 days           | TABLET  | 2   | 28",
        "Dispense 30 drops. Take 1 OU 2 tabs BID x 7 days           | CAPSULE | 2   | 28"
    })
    void shouldReadACapitalOuAsOr_whenEyeWordingStandsOnlyOutsideTheAdministrationText(String sig, String form,
            String maximum, int quantity) {
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form));

        assertThat(parsed.minDose()).as(sig).isEqualTo(ExactAmount.ONE);
        assertThat(parsed.maxDose().compareValueTo(ExactAmount.parse(maximum))).as(sig).isZero();
        assertThat(parsed.route()).as(sig).isIn("", "PO");
        assertThat(parsed.dispensingSites()).as(sig).isEqualTo(1);
        assertThat(parsed.suggestionSites()).as(sig).isEqualTo(1);
        assertThat(parsed.suggestedQuantity()).as(sig).isEqualTo(quantity);
    }

    @Test
    void shouldAskForTheDose_whenACapitalOuBesideASupplyNoteReversesTheRange() {
        ParsedSig parsed = parser.parse("Mitte: 30 drops. Take 2 OU 1 tab daily x 10 days", ProductContext.EMPTY);

        assertThat(parsed.reversedBounds()).isTrue();
        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(parsed.route()).isEmpty();
        assertThat(parsed.suggestedQuantity()).isZero();
    }

    // Eye wording in the administration text itself keeps the capital OU between two amounts a site.
    @Test
    void shouldKeepTheCapitalOuASite_whenTheAdministrationTextHasEyeWording() {
        ParsedSig parsed = parser.parse("Dispense 30 tabs. Instill 1 OU 2 drops BID x 7 days", ProductContext.EMPTY);

        assertThat(parsed.route()).isEqualTo("OU");
        assertThat(parsed.maxDose()).isEqualTo(ExactAmount.ONE);
    }

    // Whether a spelling is a site or a word is asked of the whole direction, and a taper step is
    // read with what its direction says: eye wording in a closing supply note keeps the step's
    // lower-case "ou" the route the base parser saved.
    @ParameterizedTest(name = "form {0}")
    @ValueSource(strings = {"", "TABLET"})
    void shouldSaveTheStepSite_whenEyeWordingStandsOutsideTheTaperSteps(String form) {
        String sig = "Take 1 tab ou BID x 7 days then 2 tabs ou daily x 7 days. Dispense 30 drops";

        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form));

        assertThat(parsed.tapered()).isTrue();
        assertThat(parsed.route()).isEqualTo("ou");
        assertThat(parsed.suggestedQuantity()).isEqualTo(28);
    }

    // The route's eye sites are the ones that stand in the route text, where the oral wording is
    // written PO: a site with a full stop written against "per os" stands there, so two different
    // sites still ask which eye is meant.
    @ParameterizedTest(name = "{0} ({1})")
    @CsvSource(delimiter = '|', value = {
        "Instill 1 drop OS.per os 2 BID x 7 days Ou | EYE DROPS",
        "Instill 1 OS.per  os 2 BID x 7 days Ou     | OPHTHALMIC SOLUTION"
    })
    void shouldAskWhichEye_whenASiteIsWrittenAgainstTheOralRouteWording(String sig, String form) {
        ParsedSig parsed = parser.parse(sig, ProductContext.ofForm(form));

        assertThat(parsed.saveBlocker()).isEqualTo(SigClarification.SEPARATE_EYES);
        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.CLARIFY_REQUIRED);
        assertThat(parsed.route()).isEmpty();
        assertThat(parsed.suggestedQuantity()).isNull();
    }

    @Test
    void shouldReadOneSite_whenTheCodeIsWrittenAgainstAWordThatIsNotARoute() {
        ParsedSig parsed = parser.parse("Instill 1 drop OS.daily 2 BID x 7 days Ou",
                ProductContext.ofForm("EYE DROPS"));

        assertThat(parsed.saveBlocker()).isNull();
        assertThat(parsed.route()).isEqualTo("Ou");
        assertThat(parsed.suggestedQuantity()).isEqualTo(56);
    }

    /**
     * On a blank drug form a dotted or capitalised {@code ou} is an eye site and is saved as the
     * route, but only a capital one makes the direction an eye direction that counts both eyes.
     */
    @ParameterizedTest(name = "{0} saves route {1} and counts {2} site(s)")
    @CsvSource(delimiter = '|', value = {
        "1 o.u. BID x 7 days | o.u. | 1 | 14",
        "1 Ou BID x 7 days   | Ou   | 1 | 14",
        "1 OU BID x 7 days   | OU   | 2 | 28"
    })
    void shouldCountBothEyes_onlyForACapitalSiteOnABlankForm(String text, String route, int sites, int quantity) {
        ParsedSig parsed = parser.parse(text, ProductContext.EMPTY);

        assertThat(parsed.route()).isEqualTo(route);
        assertThat(parsed.dispensingSites()).isEqualTo(sites);
        assertThat(parsed.suggestedQuantity()).isEqualTo(quantity);
    }

    /**
     * A dotted site whose own full stop also ends the sentence ({@code O.U.} before
     * {@code Check IOP monthly}) stands in the dosing clause without that stop, so the route is saved
     * as {@code O.U}; at the end of the directions the stop ends nothing and the route keeps it.
     */
    @Test
    void shouldSaveTheDottedSiteWithoutItsStop_whenTheStopEndsTheSentence() {
        ParsedSig endsSentence = parser.parse("Instill 1 drop BID x 7 days O.U. Check IOP monthly", ProductContext.EMPTY);
        assertThat(endsSentence.route()).isEqualTo("O.U");
        assertThat(endsSentence.dispensingSites()).isEqualTo(2);
        assertThat(endsSentence.frequencyCode()).isEqualTo("BID");
        assertThat(endsSentence.suggestedQuantity()).isEqualTo(28);

        ParsedSig endsDirections = parser.parse("Instill 1 drop BID x 7 days O.U.", ProductContext.EMPTY);
        assertThat(endsDirections.route()).isEqualTo("O.U.");
        assertThat(endsDirections.suggestedQuantity()).isEqualTo(28);

        // In a taper the step's site is read the same way; the taper saves no route and one site.
        ParsedSig taper = parser.parse(
                "Take 1 tab daily x 7 days then 1 drop BID x 7 days O.U. Check IOP monthly", ProductContext.EMPTY);
        assertThat(taper.tapered()).isTrue();
        assertThat(taper.route()).isEmpty();
        assertThat(taper.dispensingSites()).isEqualTo(1);
        assertThat(taper.suggestedQuantity()).isEqualTo(35);
    }

    /**
     * A later sentence that ends at the full stop of a word the lexer reads differently without it
     * ({@code TOP.}, {@code a.m.}) is read from that word's own tokens, and it adds a dose: the
     * frequency is withheld and no quantity is suggested.
     */
    @ParameterizedTest(name = "{0} on form \"{1}\" withholds the frequency")
    @CsvSource(delimiter = '|', value = {
        "Apply 1 BID x 7 days. Apply 2 TOP. Wash hands                | CREAM",
        "Take 1 tab BID x 7 days. Take 2 tabs a.m. Take 1 tab p.m.    | ''"
    })
    void shouldWithholdTheFrequency_whenALaterSentenceEndsAtAShortenedWord(String text, String form) {
        ParsedSig parsed = parser.parse(text, ProductContext.ofForm(form));

        assertThat(parsed.frequencyCode()).isEmpty();
        assertThat(parsed.minDose()).isEqualTo(ExactAmount.ONE);
        assertThat(parsed.suggestedQuantity()).isNull();
        assertThat(parsed.eligibility()).isEqualTo(QuantityEligibility.MANUAL_ONLY);
    }

    /** An eye site written against another character ({@code _OU}) does not stand, so no second eye is counted. */
    @Test
    void shouldCountOneSite_whenTheSiteIsWrittenAgainstAnotherCharacter() {
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");

        assertThat(parser.parse("Instill 1 drop _OU daily", eyeDrops).dispensingSites()).isEqualTo(1);
        assertThat(parser.parse("Instill 1 drop OU daily", eyeDrops).dispensingSites()).isEqualTo(2);
    }

    /** Four written halves in a taper are each read as 1/2, however much the text grows as they are rewritten. */
    @Test
    void shouldReadEveryVulgarHalf_forATaperOfFourSteps() {
        ParsedSig taper = parser.parse("Take \u00bd tab daily x 2 days, then \u00bd tab BID x 2 days, "
                + "then \u00bd tab TID x 2 days, then \u00bd tab QID x 2 days", ProductContext.EMPTY);

        assertThat(taper.tapered()).isTrue();
        assertThat(taper.steps()).hasSize(4);
        assertThat(taper.minDose()).isEqualTo(ExactAmount.parse("1/2"));
        assertThat(taper.duration()).isEqualTo("8");
        assertThat(taper.suggestedQuantity()).isEqualTo(10);
    }

    @Test
    void shouldReadNoPeriod_forANullFrequency() {
        assertThat(DispenseCalculator.periodicFrequency(null)).isNull();
    }
}
