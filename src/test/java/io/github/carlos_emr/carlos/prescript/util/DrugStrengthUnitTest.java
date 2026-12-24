/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prescript.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Unit tests for {@link DrugStrength} parsing and identity-text normalization.
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("DrugStrength unit tests")
class DrugStrengthUnitTest {

    @ParameterizedTest
    @CsvSource(nullValues = "ABSENT", value = {
            "ABSENT,false", "mcg/actuation,false", "100 inhalations,false", "100 mcg,true",
            "100 mcg/actuation,true", "100 mcg per 2 METERED DOSES,true", "100 mcg/metered actuation,true",
            "5 mg / .5 ΜL,true", "100 mcg/actuation before exercise,false", "5 mg per protocol,false",
            "5 mg daily,false", "5 mg permL,false", "200\u00a0mg,true", "5\u202fmg / .5 ΜL,true"
    })
    void shouldRecognizeOnlyCompleteProductHeadingStrengths(String suffix, boolean strength) {
        assertThat(DrugStrength.isProductHeadingStrength(suffix)).isEqualTo(strength);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "ABSENT", value = {
            "1e50 mg,ABSENT,ABSENT", "1e-60 mg,ABSENT,ABSENT", "0e-60 mg,0,mg",
            "12.5,12.5,ABSENT", "1 international unit/mL,1,international unit/mL",
            "2 USP units/mL,2,USP units/mL"
    })
    void shouldKeepOnlyRepresentableStrengthsAndTheirRecordedBasis_whenProjectingLegacyFields(
            String recorded, Float amount, String unit) {
        assertThat(DrugStrength.fromDosage(recorded)).isEqualTo(new DrugStrength(amount, unit));
    }

    @ParameterizedTest
    @CsvSource(nullValues = "ABSENT", value = {
            "1 international\u00a0units/mL,2,ABSENT,1,international\u00a0units/mL",
            "2 USP\u2003unit per 5 mL,2,ABSENT,2,USP\u2003unit per 5 mL",
            "5 mg/kg/day,1,ABSENT,5,mg/kg/day",
            "5 mg/kg/unconfirmed,1,ABSENT,ABSENT,ABSENT",
            "5 mg per 2 unconfirmed units,2,ABSENT,ABSENT,ABSENT",
            "2 g / 1 g + 0.5 g,3,mg,ABSENT,ABSENT",
            "2 g / 1 g + 0.5 g,3,g,2,g",
            "2 g / 1 g,2,g / 1 g,2,g / 1 g"
    })
    void shouldRetainQualifiedActivitiesAndRecognizedRates_andFlagUnverifiedIngredientBases(
            String written, Integer components, String firstUnit, Float amount, String unit) {
        assertThat(DrugStrength.fromDosage(written, components, firstUnit)).isEqualTo(new DrugStrength(amount, unit));
    }

    @ParameterizedTest
    @CsvSource({"mIU/mL,MIU/mL", "mU,MU", "mBq,MBq", "mmol/L,Mmol/L", "mIU/mmol,mIU/Mmol"})
    void shouldDistinguishUnitPrefixes_whenCheckingTheLegacyEchoAndMatchingMedicationText(String small, String large) {
        var recorded = new DrugStrength(10f, small);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> recorded.requireMatchingEcho(10f, large))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(DrugStrength.sameIdentityText("Product 10 " + small, "Product 10 " + large)).isFalse();
        assertThat(DrugStrength.sameIdentityText("Product 10 " + large, "Product 10 " + small)).isFalse();
    }

    @Test
    void shouldKeepTheRecordedUnitAtItsWrittenPosition_whenProjectingAStoredStrength() {
        assertThat(DrugStrength.fromDosage("% w/v", 1, null)).isEqualTo(new DrugStrength(null, "% w/v"));
        assertThat(DrugStrength.fromDosage("2\t% w/v", 1, null)).isEqualTo(new DrugStrength(2f, "% w/v"));
        assertThat(DrugStrength.fromDosage("2\u202fμg/mL", 1, null)).isEqualTo(new DrugStrength(2f, "μg/mL"));
        assertThat(DrugStrength.fromDosage("2\nmg", 1, null)).isEqualTo(new DrugStrength(2f, null));
        assertThat(DrugStrength.fromDosage("2 ? mg", 1, null)).isEqualTo(new DrugStrength(2f, null));
    }

    @Test
    void shouldAcceptAnEquivalentStrengthEcho_whenOnlyTheSpellingCaseDiffers() {
        var projected = new DrugStrength(5f, "mg");
        projected.requireMatchingEcho(5f, " MG ");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> projected.requireMatchingEcho(5f, "mcg"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRetainTheDenominatorOfAnEqualMassConcentration() {
        assertThat(DrugStrength.fromDosage("1 g/1 g", "cream", "Synthetic cream"))
                .isEqualTo(new DrugStrength(1f, "g/1 g"));
        assertThat(DrugStrength.fromDosage("1 g per 1 g", "cream", "Synthetic cream"))
                .isEqualTo(new DrugStrength(1f, "g per 1 g"));
        assertThat(DrugStrength.fromDosage("1 g/1 g", (String) null, "Synthetic"))
                .isEqualTo(new DrugStrength(null, "1 g/1 g"));
    }

    @Test
    void shouldWithholdInvalidRatios_andRecognizeASecondElectrolyteStrength() {
        for (String text : java.util.List.of("50 mg/0 mL", "50 mg/1e50 mL", "50 mg per 0 g", "1000 IU/0 g")) {
            assertThat(DrugStrength.fromDosage(text)).as(text).isEqualTo(new DrugStrength(null, null));
            assertThat(DrugStrength.fromDosage(text, "solution", "Test")).as(text).isEqualTo(new DrugStrength(null, text));
        }
        for (var strength : java.util.List.of(DrugStrength.fromDosage("20 mEq / 10 mmol"),
                DrugStrength.fromDosage("20 mEq / 10 mmol", "tablet", "Test"))) {
            assertThat(strength).isEqualTo(new DrugStrength(20f, "mEq"));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "'amoxicillin 250.0mg capsule', 'amoxicillin 250mg capsule'",
            "'amoxicillin 250.0 mg/5.0 ml', 'amoxicillin 250 mg/5 ml'",
            "'amoxicillin 250.0mg/5.0mL', 'amoxicillin 250mg/5mL'",
            "'amoxicillin/clavulanate 500.0mg/125.0mg', 'amoxicillin/clavulanate 500mg/125mg'",
            "'drug 100.0mg + 25.0mg', 'drug 100mg + 25mg'",
            "'levothyroxine 0.050mg', 'levothyroxine 0.05mg'",
            "'fentanyl 25.0\u00b5g/h', 'fentanyl 25\u00b5g/h'",
            "'fentanyl 25.0\u03bcg/h', 'fentanyl 25\u03bcg/h'",
            "'Radioactive preparation 10 mBq', 'radioactive preparation 10 mBq'",
            "'Hydrocortisone 1.0%', 'hydrocortisone 1%'"
    })
    @DisplayName("should treat equivalent strength spellings as the same identity text")
    void shouldTreatEquivalentStrengthSpellings_asSameIdentityText(String first, String second) {
        assertThat(DrugStrength.sameIdentityText(first, second)).isTrue();
        assertThat(DrugStrength.sameIdentityText(second, first)).isTrue();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "'Drug\t5.0\tmg'|'Drug\t5mg'",
            "'\u00a05.0\u00a0mg'|'\u00a05mg'",
            "'Product A + 5.0 mg'|'Product A + 5mg'",
            "'5.0 mg.'|'5mg.'",
            "'1 . 5.0 mg'|'1 . 5.0 mg'",
            "'B12.5.0 mg'|'B12.5.0 mg'",
            "'Drug ..5 mg'|'Drug ..5 mg'",
            "'Drug / - 5.0 mg'|'Drug / - 5.0 mg'"
    })
    void shouldNormalizeOnlyASeparateStrength_whenComparingHistoricalProductLabels(String stored, String expected) {
        assertThat(DrugStrength.identityText(stored)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "'1/2 mg', '0.5 mg'",
            "'5-10 mg', '5 - 10 mg'",
            "'1,000 mg', '1000 mg'",
            "'1:1000 mg', '1:1000.0 mg'",
            "'-5.0 mg', '-5 mg'",
            "'amoxicillin 250mg', 'amoxicillin 500mg'"
    })
    @DisplayName("should preserve fractions, ranges, grouped numbers, ratios, signed values, and distinct strengths")
    void shouldNotCollapseDistinctOrNonPlainNumericForms_whenComparingIdentityText(String first, String second) {
        assertThat(DrugStrength.sameIdentityText(first, second)).isFalse();
    }

    @Test
    @DisplayName("should handle null and blank text safely")
    void shouldHandleNullAndBlankText_whenComparingIdentityText() {
        assertThat(DrugStrength.sameIdentityText(null, null)).isTrue();
        assertThat(DrugStrength.sameIdentityText("   ", "")).isTrue();
        assertThat(DrugStrength.sameIdentityText("   ", null)).isFalse();
        assertThat(DrugStrength.sameIdentityText("250 mg", null)).isFalse();
    }

    @Test
    @DisplayName("should parse single numeric dosage, preserve spaced concentration units, and leave ambiguous leading numbers unstructured")
    void shouldParseSingleDosage_andLeaveAmbiguousLeadingNumbersUnstructured() {
        DrugStrength single = DrugStrength.fromDosage("250.0 mg");
        assertThat(single.amount()).isEqualTo(250f);
        assertThat(single.unit()).isEqualTo("mg");
        assertThat(single.dosageText()).isEqualTo("250 mg");

        DrugStrength compactConcentration = DrugStrength.fromDosage("10 mg/mL");
        assertThat(compactConcentration).isEqualTo(new DrugStrength(10f, "mg/mL"));

        DrugStrength spacedConcentration = DrugStrength.fromDosage("10 mg / mL");
        assertThat(spacedConcentration).isEqualTo(new DrugStrength(10f, "mg / mL"));

        DrugStrength suspensionConcentration = DrugStrength.fromDosage("250 mg/5 mL");
        assertThat(suspensionConcentration).isEqualTo(new DrugStrength(250f, "mg/5 mL"));

        DrugStrength comboSuspension = DrugStrength.fromDosage("250.0 mg/5 mL + 31.25 mg/5 mL");
        assertThat(comboSuspension).isEqualTo(new DrugStrength(250f, "mg/5 mL"));

        DrugStrength spacedCombination = DrugStrength.fromDosage("500 mg / 125 mg");
        assertThat(spacedCombination).isEqualTo(new DrugStrength(500f, "mg"));

        DrugStrength compactCombination = DrugStrength.fromDosage("500mg/125mg");
        assertThat(compactCombination).isEqualTo(new DrugStrength(500f, "mg"));

        DrugStrength massConcentration = DrugStrength.fromDosage("50 mg/1 g");
        assertThat(massConcentration).isEqualTo(new DrugStrength(50f, "mg/1 g"));

        DrugStrength hundredGramConcentration = DrugStrength.fromDosage("1000 mg/100 g");
        assertThat(hundredGramConcentration).isEqualTo(new DrugStrength(1000f, "mg/100 g"));

        DrugStrength gmConcentration = DrugStrength.fromDosage("250 mcg/1 gm");
        assertThat(gmConcentration).isEqualTo(new DrugStrength(250f, "mcg/1 gm"));

        // Single-ingredient mass-in-mass concentrations preserve their denominator when componentCount is 1.
        DrugStrength singleTopical = DrugStrength.fromDosage("1 g/100 g", 1);
        assertThat(singleTopical).isEqualTo(new DrugStrength(1f, "g/100 g"));

        // Without component metadata (or non-positive count), mass-in-mass ratios are ambiguous with gram combinations.
        DrugStrength ambiguousTopical = DrugStrength.fromDosage("1 g/100 g");
        assertThat(ambiguousTopical.amount()).isNull();
        assertThat(ambiguousTopical.unit()).isNull();

        DrugStrength nonPositiveCountTopical = DrugStrength.fromDosage("1 g/100 g", 0);
        assertThat(nonPositiveCountTopical.amount()).isNull();
        assertThat(nonPositiveCountTopical.unit()).isNull();

        DrugStrength ambiguousGramCombination = DrugStrength.fromDosage("2 g / 1 g");
        assertThat(ambiguousGramCombination.amount()).isNull();
        assertThat(ambiguousGramCombination.unit()).isNull();

        // Known multi-ingredient gram combinations and mixed-unit combinations return the leading component.
        DrugStrength knownGramCombination = DrugStrength.fromDosage("2 g / 1 g", 2);
        assertThat(knownGramCombination).isEqualTo(new DrugStrength(2f, "g"));

        assertThat(DrugStrength.fromDosage("2 g / 1 g + 0.5 g", 3, "g")).isEqualTo(new DrugStrength(2f, "g"));
        assertThat(DrugStrength.fromDosage("40mg/5ml 200mg/5ml", 2, "mg/5ml")).isEqualTo(new DrugStrength(40f, "mg/5ml"));
        assertThat(DrugStrength.fromDosage("40mg/5ml infusion unknown", 2, "mg/5ml").amount()).isNull();

        assertThat(DrugStrength.fromDosage("1 g/100 g", 2, null)).isEqualTo(new DrugStrength(1f, "g"));
        assertThat(DrugStrength.fromDosage("1 g/100 g", 2, "g/100 g")).isEqualTo(new DrugStrength(1f, "g/100 g"));
        DrugStrength knownMixedCombination = DrugStrength.fromDosage("500 mg / 1 g", 2);
        assertThat(knownMixedCombination).isEqualTo(new DrugStrength(500f, "mg"));

        DrugStrength singleMassConcentration = DrugStrength.fromDosage("50 mg/1 g", 1);
        assertThat(singleMassConcentration).isEqualTo(new DrugStrength(50f, "mg/1 g"));

        for (String invalid : java.util.List.of("50 mg/0 g", "50 mg/0.00 mL", "250 mg / ½ mL", "250 mg / (5 mL)")) {
            assertThat(DrugStrength.fromDosage(invalid, 1)).as(invalid).isEqualTo(new DrugStrength(null, null));
        }
        assertThat(DrugStrength.fromDosage("500 mg / 125 \u212AIU", 2)).isEqualTo(new DrugStrength(null, null));
        assertThat(DrugStrength.fromDosage("500 mg / 125 \u212Ag", 2)).isEqualTo(new DrugStrength(null, null));
        for (String secondUnit : java.util.List.of("mg", "milligrams", "international units", "KIU", "\u039Cg", "\u00B5g", "\u03BCg")) {
            assertThat(DrugStrength.fromDosage("500 mg / 125 " + secondUnit, 2)).as(secondUnit)
                    .isEqualTo(new DrugStrength(500f, "mg"));
        }
        DrugStrength range = DrugStrength.fromDosage("5-10 mg");
        assertThat(range.amount()).isNull();
        assertThat(range.unit()).isNull();

        DrugStrength grouped = DrugStrength.fromDosage("1,000 mg");
        assertThat(grouped.amount()).isNull();
        assertThat(grouped.unit()).isNull();
    }

    @Test
    void shouldRoundTripInvalidConcentrationsAsText_withoutAssigningAStrength() {
        for (String dosage : java.util.List.of("5 mg/0 mL", "50 mg/0.00 g")) {
            DrugStrength response = DrugStrength.fromDosage(dosage, (String) null, null);
            assertThat(response.amount()).isNull();
            assertThat(response.unit()).isEqualTo(dosage);
            assertThat(new DrugStrength(response.amount(), response.unit()).dosageText()).isEqualTo(dosage);
        }
    }

    @Test
    @DisplayName("should normalize long adversarial input in linear time")
    void shouldNormalizeLongInputInLinearTime_withoutBacktracking() {
        String repeated = "1".repeat(20_000) + "mg";
        assertThat(DrugStrength.sameIdentityText(repeated, repeated)).isTrue();
        String prefixedDigits = "x" + "1".repeat(20_000) + "mg";
        assertThat(DrugStrength.sameIdentityText(prefixedDigits, prefixedDigits)).isTrue();
        String spaced = " ".repeat(20_000) + "250.0mg";
        assertThat(DrugStrength.sameIdentityText(spaced, "250mg")).isTrue();
    }

    @Test
    @DisplayName("should normalize leading-dot decimals in DoseText.withPlainNumbers without mangling versions or words")
    void shouldNormalizeLeadingDotDecimals_whenComparingPlainNumbers() {
        assertThat(io.github.carlos_emr.carlos.utility.DoseText.withPlainNumbers(".50mg"))
                .isEqualTo("0.5mg")
                .isEqualTo(io.github.carlos_emr.carlos.utility.DoseText.withPlainNumbers("0.5mg"));
        assertThat(io.github.carlos_emr.carlos.utility.DoseText.withPlainNumbers("digoxin .125mg"))
                .isEqualTo("digoxin 0.125mg");
        assertThat(io.github.carlos_emr.carlos.utility.DoseText.withPlainNumbers("250.0mg"))
                .isEqualTo("250mg");
        assertThat(io.github.carlos_emr.carlos.utility.DoseText.withPlainNumbers("v.5 1.2.5 ..5"))
                .isEqualTo("v.5 1.2.5 ..5");
    }

    @Test
    void shouldRetainQualifiedConcentrationBasesAndWithholdAmbiguousNumericDenominators() {
        for (String text : java.util.List.of("1000 units/1,000 mL", "250 mg / 1/2 mL", "250 mg/5-10 mL", "250 mg/5", "250 mg / ½ mL", "250 mg / (5 mL)")) {
            var parsed = DrugStrength.fromDosage(text, (String) null, null);
            assertThat(parsed.amount()).as(text).isNull();
            assertThat(parsed.unit()).as(text).isIn(null, text);
        }
        for (String sample : java.util.List.of("1 USP unit/mL", "250 mg in 5 mL", "250 mg par 5 mL",
                "10 mg par mL", "50 mcg par dose", "50 mcg / 24 hrs", "100 mcg / 2 puffs", "5 mg/kg/day")) {
            String expected = sample.substring(sample.indexOf(' ') + 1);
            Float expectedAmount = Float.valueOf(sample.substring(0, sample.indexOf(' ')));
            for (var result : java.util.List.of(DrugStrength.fromDosage(sample, "solution", null),
                    DrugStrength.fromDosage(sample, 1, null))) {
                assertThat(result.amount()).as(sample).isEqualTo(expectedAmount);
                assertThat(result.unit()).as(sample).isEqualTo(expected);
            }
        }
        assertThat(DrugStrength.fromDosage("10 mg / 20 U", 1, "mg / 20 U").unit()).isEqualTo("mg / 20 U");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "ABSENT", value = {
            "5 mg / 2 sachets | 1 | ABSENT | 5 | mg / 2 sachets",
            "5 mg / 2 gtts    | 1 | ABSENT | 5 | mg / 2 gtts",
            "5 mg / base mix  | 1 | ABSENT | ABSENT | ABSENT",
            "5 mg / spoonful  | 1 | ABSENT | 5 | mg / spoonful",
            "1 g / 2 g cream  | 2 | g      | 1 | g",
            "1 g / 2 g cream  | 2 | mg     | ABSENT | ABSENT",
            "1 g / 2 g        | 2 | kg     | ABSENT | ABSENT",
            "5 mg / mL + 2    | 2 | ABSENT | ABSENT | ABSENT",
            "mg               | 1 | ABSENT | ABSENT | mg",
            "?                | 1 | ABSENT | ABSENT | ABSENT"
    })
    void shouldKeepOnlySupportedStrengths_whenAFormOrRecordedIngredientQualifiesTheRatio(
            String dosage, int ingredientCount, String firstUnit, Float expectedAmount, String expectedUnit) {
        assertThat(DrugStrength.fromDosage(dosage, ingredientCount, firstUnit))
                .isEqualTo(new DrugStrength(expectedAmount, expectedUnit));
    }

    @Test
    void shouldLeaveStrengthUnconfirmedWhenTheDenominatorUnitIsMissing() {
        assertThat(DrugStrength.fromDosage("5 mg / 20")).isEqualTo(new DrugStrength(null, null));
    }

}
