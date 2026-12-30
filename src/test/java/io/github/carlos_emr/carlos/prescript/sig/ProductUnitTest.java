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

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ProductForm}, {@link ProductStrength} and {@link ProductNames}: what is known about the product
 * a direction is for.
 *
 * <p>The forms and strengths are written as the drug database and the prescription page write them.
 *
 * @since 2026-12-22
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("Product: form, strength and names")
class ProductUnitTest {

    @Test
    void shouldWithholdForDistinctCatalogueIngredients_beforeStrippingTheSelectedName() {
        for (String names : new String[]{"Lasix Norvasc", "Warfarin RAMIPRIL", "Ventolin HFA Lasix",
                "Folic acid Norvasc", "Lasix\tAmlodipine"}) {
            for (String selected : new String[]{"", "Lasix", "Norvasc", "Ventolin HFA"}) {
                ProductContext context = new ProductContext("TABLET", "", "", "", false, selected);
                String sig = names + " 1 tablet daily x 7 days";
                ParsedSig result = SigParser.parse(sig, context);
                assertThat(result.suggestedQuantityText()).as(sig).isEmpty();
                assertThat(result.unreadText()).isEqualTo(names);
                assertThat(result.action()).isEqualTo(ParsedSig.Action.REVIEW);
                assertThat(result.administrationFrequency()).isEmpty();
                assertThat(SigParser.lengthCoveredBy(names + " 1 tablet daily", context,
                        java.math.BigDecimal.TEN)).isNull();
            }
        }
    }

    @Test
    void shouldCompareTheWrittenHeadingWithTheSelectedDrug_andAcceptAliases() {
        ProductContext lasix = new ProductContext("TABLET", "", "", "", false, "Lasix\nFurosemide");
        SigTokens heading = SigLexer.tokenize("Norvasc");
        assertThat(heading.originalWord(0)).isEqualTo("Norvasc");
        assertThat(heading.originalWord(heading.size())).isEmpty();
        String dose = " 1 tablet daily x 7 days";
        ParsedSig wrong = SigParser.parse("Norvasc" + dose, lasix);
        assertThat(wrong.suggestedQuantityText()).isEmpty();
        assertThat(wrong.unreadText()).isEqualTo("Norvasc");
        ParsedSig pair = SigParser.parse("Norvasc amlodipine" + dose, lasix);
        assertThat(pair.suggestedQuantityText()).isEmpty();
        assertThat(pair.unreadText()).isEqualTo("Norvasc amlodipine");
        ProductContext label = new ProductContext("TABLET", "40 mg", "mg", "", false, "Lasix 40 mg");
        assertThat(SigParser.parse("Norvasc" + dose, label).suggestedQuantityText()).isEmpty();
        for (String qualified : new String[]{"rosuvastatin calcium", "timolol maleate", "glucophage air"}) {
            assertThat(SigParser.parse(qualified + dose, ProductContext.EMPTY).unreadText())
                    .doesNotContain(qualified);
        }
        for (String alias : new String[]{"Lasix Furosemide", "Coumadin warfarin", "Altace ramipril",
                "Norvasc amlodipine", "Folic acid", "Ventolin HFA salbutamol", "acetaminophen Tylenol extra strength"}) {
            assertThat(SigParser.parse(alias + dose, ProductContext.EMPTY).suggestedQuantityText())
                    .as(alias).isEqualTo("7");
        }
    }


    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "TABLET                         | ORAL_SOLID SPLITTABLE",
        "TABLET (EXTENDED-RELEASE)      | ORAL_SOLID",
        "TABLET (ENTERIC-COATED)        | ORAL_SOLID",
        "TABLET (ORALLY DISINTEGRATING) | ORAL_SOLID",
        "TABLET FOR SUSPENSION          | ORAL_SOLID SPLITTABLE",
        "CAPSULE                        | ORAL_SOLID",
        "SOFTGEL                        | ORAL_SOLID",
        "OPHTHALMIC SOLUTION            | EYE LIQUID",
        "EYE DROPS                      | EYE",
        "OTIC DROPS                     | EAR",
        "DROPS                          | DROPS",
        "SOLUTION                       | LIQUID",
        "ORAL SOLUTION                  | ORAL LIQUID",
        "SYRUP                          | ORAL LIQUID",
        "CREAM                          | TOPICAL EXTERNAL",
        "GEL                            | TOPICAL",
        "ORAL GEL                       | TOPICAL ORAL",
        "OINTMENT (OPHTHALMIC)          | EYE TOPICAL EXTERNAL",
        "PATCH                          | PATCH",
        "POWDER                         | POWDER",
        "POWDER FOR SOLUTION            | LIQUID POWDER",
        "METERED-DOSE AEROSOL           | SPRAYED",
        "STRIP                          | TEST_SUPPLY",
        "KIT                            | ''"
    })
    void shouldKnowWhatAFormSays_forFormsOfTheDrugDatabase(String form, String traits) {
        ProductForm read = ProductForm.of(form);

        assertThat(names(EnumSet.allOf(ProductForm.Trait.class).stream().filter(read::is))).isEqualTo(traits);
        assertThat(read.isUnknown()).isFalse();
    }

    @ParameterizedTest(name = "{0} -> {1} tablets")
    @CsvSource(delimiter = '|', value = {
        "MED 500 mg extended-release tablets      | 0",
        "MED 500 mg enteric coated tablets        | 0",
        "MED 500 mg orally disintegrating tablets | 0",
        "MED 500 mg effervescent tablets          | 0",
        "MED 500 mg XR tablets                    | 0",
        "MED 500 mg MR tablets                    | 0",
        "MED 500 mg DR tablets                    | 0",
        "MED 500 mg tablets                       | 4"})
    void shouldRespectTabletSplittingRestrictions_whenOnlyTheNameMentionsThem(String name, int quantity) {
        ProductContext typed = new ProductContext("", "", "", "", false, name);
        ProductContext catalog = new ProductContext("TABLET", "500 mg", "", "", false, name);
        for (ProductContext product : List.of(typed, catalog)) {
            ParsedSig half = SigParser.parse("Take 250 mg daily for 7 days", product);
            assertThat(half.suggestedQuantity()).isEqualTo(quantity);
            assertThat(half.noQuantityReason()).isEqualTo(quantity == 0 ? NoQuantityReason.STRENGTH : null);
            assertThat(SigParser.parse("Take 500 mg daily for 7 days", product).suggestedQuantity()).isEqualTo(7);
        }
    }

    @ParameterizedTest(name = "{0} is never taken in {1}")
    @CsvSource(delimiter = '|', value = {
        "TABLET               | PATCH SUPPOSITORY PUFF SPRAY DROP SACHET VIAL APPLICATOR APPLICATION PUMP SCOOP MILLILITRE",
        "CAPSULE              | PATCH SUPPOSITORY PUFF SPRAY DROP SACHET VIAL APPLICATOR APPLICATION PUMP SCOOP MILLILITRE",
        "VAGINAL TABLET       | PATCH PUFF SPRAY DROP SACHET VIAL APPLICATOR APPLICATION PUMP SCOOP MILLILITRE",
        "SOLUTION             | TABLET CAPSULE PATCH SUPPOSITORY LOZENGE SACHET APPLICATOR SCOOP",
        "OPHTHALMIC SOLUTION  | TABLET CAPSULE PATCH SUPPOSITORY LOZENGE SACHET APPLICATOR SCOOP",
        "CREAM                | TABLET CAPSULE PATCH SUPPOSITORY PUFF SPRAY DROP LOZENGE VIAL SCOOP",
        "PATCH                | TABLET CAPSULE SUPPOSITORY PUFF SPRAY DROP LOZENGE SACHET VIAL APPLICATOR PUMP SCOOP MILLILITRE",
        "METERED-DOSE AEROSOL | TABLET CAPSULE PATCH SUPPOSITORY DROP LOZENGE SACHET VIAL APPLICATOR SCOOP MILLILITRE",
        "''                   | ''"
    })
    void shouldRefuseAUnit_thatContradictsTheForm(String form, String refused) {
        ProductForm read = ProductForm.of(form);

        assertThat(names(EnumSet.allOf(DoseUnit.class).stream().filter(unit -> !read.isTakenIn(unit))))
                .isEqualTo(refused);
    }

    @Test
    void shouldKnowNothing_withoutAForm() {
        assertThat(ProductForm.of((String) null).isUnknown()).isTrue();
        assertThat(ProductForm.of(" ").isUnknown()).isTrue();
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "500.0mg                  | 500.0 milligram",
        "875.0mg 125.0mg          | 875.0 milligram + 125.0 milligram",
        "875.0 MG / 125.0 MG      | 875.0 milligram + 125.0 milligram",
        "5/10 mg                  | 5 milligram + 10 milligram",
        "5 / 5 mg                 | 5 milligram + 5 milligram",
        "1/2 mg                   | unreadable",
        "5-325 mg                 | 5 milligram + 325 milligram",
        "250.0mg/5.0ml            | 250.0 milligram in 5.0 mL",
        "250 mg per .5 mL         | 250 milligram in 0.5 mL",
        "100.0unit/ml             | 100.0 international_unit in 1 mL",
        "1000 international units | 1000 international_unit",
        "20mg tablet              | 20 milligram",
        "50.0mcg/spray            | 50.0 microgram",
        "100.0mcg/act             | 100.0 microgram",
        "20.0meq                  | 20.0 milliequivalent",
        "25mcg/hr                 | 25 microgram an hour",
        "50 mcg/24 hour           | 50 microgram per 24 hours",
        "''                       | none",
        "100 %                    | none",
        "0.5%                     | unreadable",
        "10.0mg/1.0g              | unreadable",
        "500 mg / 5 tablets       | unreadable",
        "1 mg/0 mL                | unreadable",
        "0 mg                     | unreadable"
    })
    void shouldReadAStrength_asThePageWritesIt(String written, String expected) {
        assertThat(text(ProductStrength.of(written))).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "5/10 mg          | 10 mg  | 7",
        "5/10 mg          | 5/10 mg | 7",
        "5 mg / 10 mg     | 10 mg  | 7",
        "5/10mg           | 5 mg   | 0",
        "5 mg / 10 mg     | 5 mg   | 0",
        "5/5 mg           | 5 mg   | 7",
        "5 mg / 5 mg      | 5 mg   | 7",
        "1 mg             | 1/2 mg | 4",
        "1 mg             | 1\u20442 mg | 4",
        "1/2 mg           | 1 mg   | 0",
        "1\u20442 mg      | 1 mg   | 0",
        "1\u22152 mg      | 1 mg   | 0",
        "1\uff0f2 mg      | 1 mg   | 0",
        "1/8 mg           | 1 mg   | 0"})
    void shouldDistinguishIngredientPairsFromDoseFractions_inRecordedAndTypedProducts(
            String strength, String amount, int quantity) {
        ProductContext recorded = new ProductContext("TABLET", strength, "", "", false, "MED");
        ProductContext typed = new ProductContext("", "", "", "", false, "MED " + strength + " tablets");
        String directions = "Take " + amount + " daily x 7 days";
        assertThat(SigParser.parse(directions, recorded).suggestedQuantity()).isEqualTo(quantity);
        assertThat(SigParser.parse(directions, typed).suggestedQuantity()).isEqualTo(quantity);
    }

    @Test
    void shouldWithholdQuantity_whenPastedProductStrengthIsAmbiguous() {
        String directions = "Take 1 mg daily for 10 days";
        ProductContext pasted = new ProductContext("", "", "", "", false, "Example 1\u20442 mg tablets");
        ParsedSig uncertain = SigParser.parse(directions, pasted);
        assertThat(uncertain.suggestedQuantityText()).isEmpty();
        assertThat(uncertain.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);

        ProductContext decimal = new ProductContext("", "", "", "", false, "Example 0.5 mg tablets");
        assertThat(SigParser.parse(directions, decimal).suggestedQuantity()).isEqualTo(20);
    }

    @Test
    void shouldCountOneCapsule_whenSmallSlashedStrengthIsInTypedName() {
        ProductContext typed = new ProductContext("CAPSULE", "", "", "", false, "Amlodipine/benazepril 5/10 mg");
        ParsedSig answer = SigParser.parse("Take 10 mg daily x 7 days", typed);
        assertThat(answer.suggestedQuantity()).isEqualTo(7);
        assertThat(answer.maxDose().sameValue(ExactAmount.ONE)).isTrue();
    }

    @Test
    void shouldRejectMixedReleasePeriods_whenReadingMultiplePatchIngredients() {
        assertThat(ProductStrength.inNames("MED 25 mcg/hr + 50 mcg/24 hr patch"))
                .isEqualTo(ProductStrength.UNREADABLE);
        assertThat(ProductStrength.inNames("MED 25 mcg/hr + 50 mcg/1 hr patch").ingredients()).hasSize(2);
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "25 mcg/24 hr | Apply 25 mcg/hr every 3 days x 30 days           | 0",
        "25 mcg/24 hr | Apply 25 mcg/24h every 3 days x 30 days         | 10",
        "25 mcg/24 hr | Apply 1 patch (25 mcg/24 hr) q72h x 30 days     | 10",
        "25 mcg/hr    | Apply 25 mcg/24 hr every 3 days x 30 days       | 0",
        "25 mcg/hr    | Apply 25 mcg per hour every 3 days x 30 days    | 10",
        "25 mcg/24 hr | Apply 1 patch (25 mcg/h) q72h x 30 days         | 0",
        "25 mcg/hr    | Apply 25 mcg/hr every 3 days x 30 days          | 10",
        "25 mcg/hr    | Apply 50 mcg/hr (1 patch) every 3 days x 30 days | 0",
        "25 mcg/hr    | Apply 50 mcg/hr (2 patches) every 3 days x 30 days | 20",
        "25 mcg/hr    | Apply 2 patches (50 mcg/hr) q72h x 30 days      | 20",
        "50 mcg/24 hr | Apply 50 mcg twice weekly x 4 weeks             | 8"})
    void shouldCheckTheReleasePeriod_whenPatchDirectionsGiveAnHourlyRate(
            String strength, String directions, int quantity) {
        ProductContext recorded = new ProductContext("TRANSDERMAL PATCH", strength, "", "", false, "MED");
        ProductContext typed = new ProductContext("", "", "", "", false, "MED " + strength + " patch");
        assertThat(SigParser.parse(directions, recorded).suggestedQuantity()).isEqualTo(quantity);
        assertThat(SigParser.parse(directions, typed).suggestedQuantity()).isEqualTo(quantity);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "MED 25 mcg/24h | 0",
        "MED 50 mcg/hr  | 0",
        "MED 25 mcg     | 0",
        "MED 25 mcg/hr  | 10",
        "MED 0.025 mg/h | 10"})
    void shouldRequireAMatchingNamedRate_whenCatalogPatchStrengthHasNoPeriod(String name, int quantity) {
        ProductContext patch = new ProductContext("TRANSDERMAL PATCH", "25 mcg", "", "", false, name);
        ParsedSig answer = SigParser.parse("Apply 25 mcg/hr every 3 days x 30 days", patch);
        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.noQuantityReason()).isEqualTo(quantity == 0 ? NoQuantityReason.STRENGTH : null);
    }

    @Test
    void shouldRejectConflictingNamedRates_whenCatalogPatchStrengthHasNoPeriod() {
        ProductContext patch = new ProductContext("PATCH", "25 mcg", "", "", false,
                "MED\nMED 25 mcg/hr\nMED 25 mcg/24h");
        assertThat(SigParser.parse("Apply 1 patch (25 mcg/hr) q72h x 30 days", patch).suggestedQuantity()).isZero();
    }

    @ParameterizedTest(name = "{0} {1} -> {2}")
    @CsvSource(delimiter = '|', value = {
        "250 mg | Take 500 mg/tab (2 tabs) BID x 7 days        | 0",
        "250 mg | Take 500 mg per tablet (2 tabs) BID x 7 days | 0",
        "250 mg | Take 500 mg/tab BID x 7 days                 | 0",
        "250 mg | Take 500 mg/0 tabs BID x 7 days              | 0",
        "250 mg | Take 500 mg/0.5 tablet BID x 7 days          | 0",
        "250 mg | Take 500 mg per half tablet BID x 7 days     | 0",
        "250 mg | Take 125 mg/0.5 tablet BID x 7 days          | 7",
        "250 mg | Take 500 mg/2 tablets BID x 7 days           | 28",
        "500 mg | Take 500 mg/2 tablets BID x 7 days           | 0",
        "250 mg | Take 375 mg/1.5 tablets BID x 7 days         | 21",
        "500 mg | Take 500 mg/tab (2 tabs) BID x 7 days        | 28",
        "0.5 g  | Take 500 mg/tab (2 tabs) BID x 7 days        | 28",
        "250 mg | Take 500 mg (2 tabs) BID x 7 days            | 28",
        "500 mg | Take 1 500/125 mg tablet BID x 7 days        | 0"})
    void shouldCheckEachTabletAgainstTheProduct_whenDirectionsAlsoGiveACount(
            String strength, String directions, int quantity) {
        ProductContext product = new ProductContext("TABLET", strength, "", "", false, "MED");
        ParsedSig result = SigParser.parse(directions, product);
        assertThat(result.suggestedQuantity()).isEqualTo(quantity);
        assertThat(result.noQuantityReason()).isEqualTo(quantity == 0 ? NoQuantityReason.STRENGTH : null);
    }

    /** The only thing known about a drug that was typed in by hand is its name. */
    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(delimiter = '|', value = {
        "Amoxicillin 250 mg caps       | 250 milligram",
        "Amoxicillin 250mg/5mL susp    | 250 milligram in 5 mL",
        "Amoxicillin 250 mg/5 mL 100 mL | 250 milligram in 5 mL",
        "Losartan 50 mg / HCTZ 12.5 mg | 50 milligram + 12.5 milligram",
        "Vitamin D 1000 IU             | 1000 international_unit",
        "Fentanyl 25 mcg/hr patch      | 25 microgram an hour",
        "ASA 81                        | 81 unstated",
        "Advair 250/50                 | 250 unstated + 50 unstated",
        "Tylenol #3                    | none",
        "Tylenol No. 3                 | none",
        "Metformin x 90                | none",
        "Metformin                     | none"
    })
    void shouldFindTheStrength_inATypedName(String name, String expected) {
        assertThat(text(ProductStrength.inNames(name))).isEqualTo(expected);
    }

    @Test
    void shouldTakeTheFirstNameWithAStrength_whenAProductHasSeveral() {
        assertThat(text(ProductStrength.inNames("METFORMIN\nAPO-METFORMIN 500 MG TAB\nMetformin 850 mg")))
                .isEqualTo("500 milligram");
    }

    @ParameterizedTest(name = "{0} / {1} has a known strength: {2}")
    @CsvSource(delimiter = '|', value = {
        "500 mg         | ''                  | true",
        "100 units/mL   | ''                  | true",
        "''             | Metformin 500 mg    | true",
        "''             | Metformin           | false",
        "''             | Metformin 500       | false",
        "0 mg           | Metformin 500 mg    | false"})
    void shouldDistinguishAKnownStrength_fromANumberWithoutUnits(String dosage, String name, boolean known) {
        ProductContext product = new ProductContext("", dosage, "", "", false, name);

        assertThat(SigParser.hasKnownStrength(product)).isEqualTo(known);
    }

    @ParameterizedTest(name = "{0} / {1} after changing product -> {2}")
    @CsvSource(delimiter = '|', value = {
        "Vitamin D         | Take 1000 IU daily x 30 days       | 0",
        "Metformin         | Take 1000 mg BID x 7 days          | 0",
        "Metformin 1000    | Take 1000 mg BID x 7 days          | 0",
        "Metformin 500 mg  | Take 1000 mg BID x 7 days          | 28",
        "Metformin 1000 mg | Take 1000 mg BID x 7 days          | 14",
        "Metformin         | Take 2 tablets BID x 7 days        | 28",
        "Metformin         | Take 2 x 500 mg BID x 7 days       | 28",
        "Metformin         | Take 1000 mg (2 tabs) BID x 7 days | 28"})
    void shouldRequireStrengthAfterProductChange_onlyForAnInferredCount(String name, String directions, int quantity) {
        ProductContext product = new ProductContext("", "", "", "", false, name, true);
        ParsedSig answer = SigParser.parse(directions, product);

        assertThat(answer.suggestedQuantity()).isEqualTo(quantity);
        assertThat(answer.noQuantityReason()).isEqualTo(quantity == 0 ? NoQuantityReason.STRENGTH_UNKNOWN : null);
    }

    @ParameterizedTest(name = "{0} {1} of {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "1000 | MILLIGRAM  | 500.0mg         | 2",
        "1    | GRAM       | 500.0mg         | 2",
        "100  | MICROGRAM  | 0.05 mg         | 2",
        "875  | MILLIGRAM  | 875.0mg 125.0mg | 1",
        "500  | MILLIGRAM  | 250.0mg/5.0ml   | 10",
        "250  | MILLIGRAM  | 500.0mg         | 0.5"
    })
    void shouldWorkOutTheUnits_thatHoldAnAmountOfDrug(String amount, DoseUnit unit, String strength, String units) {
        assertThat(ProductStrength.of(strength).holding(ExactAmount.parse(amount), unit)
                .sameValue(ExactAmount.parse(units))).isTrue();
    }

    @ParameterizedTest(name = "{1}: {0} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "Take one metformin tablet BID            | METFORMIN                  | 500mg | Take one tablet BID",
        "1 tab of metformin BID                   | METFORMIN                  | 500mg | 1 tab BID",
        "Take 1 tab of 3TC daily                  | 3TC                       | 150mg | Take 1 tab daily",
        "Take 1 metformin 500 BID                 | METFORMIN                  | 500mg | Take 1 BID",
        "metformin #60 1 tab BID                  | METFORMIN                  | 500mg | # 60 1 tab BID",
        "Advair 250 1 puff BID                    | ADVAIR 250                 | ''    | 1 puff BID",
        "Advil 200 mg 1 tab BID                   | ADVIL 200                  | ''    | 200 mg 1 tab BID",
        "Take 1 Tylenol #3 BID                    | TYLENOL WITH CODEINE NO. 3 | ''    | Take 1 BID",
        "Take 1 Tylenol with codeine no. 3 BID    | TYLENOL WITH CODEINE NO. 3 | ''    | Take 1 BID",
        "Take 1 amoxicillin/clavulanate tab BID   | AMOXICILLIN CLAVULANATE    | ''    | Take 1 tab BID",
        "Daily Relief 1 tab BID                   | DAILY RELIEF               | ''    | 1 tab BID",
        "Phenazine 16 tab 16 mg BID               | PHENAZINE 16 TAB           | ''    | 16 mg BID",
        "Metformin 500 mg BID                     | METFORMIN 500 MG           | ''    | 500 mg BID",
        "81 1 tab daily                           | ASA                        | 81mg  | 1 tab daily",
        "81 mg daily                              | ASA                        | 81mg  | 81 mg daily"
    })
    void shouldTakeTheProductsNameOut_butNeverAPartOfTheDose(String written, String name, String strength,
            String expected) {
        ProductContext product = new ProductContext("TABLET", strength, "", "", false, name);
        ProductNames names = ProductNames.of(product, ProductStrength.of(product));

        assertThat(names.removedFrom(SigLexer.tokenize(written)).asList().stream().map(SigToken::text)
                .collect(Collectors.joining(" "))).isEqualTo(expected);
    }

    private static String names(Stream<? extends Enum<?>> values) {
        return values.map(Enum::name).collect(Collectors.joining(" "));
    }

    private static String text(ProductStrength strength) {
        if (strength.ingredients().isEmpty()) {
            return strength.written() ? "unreadable" : "none";
        }
        return strength.ingredients().stream()
                .map(each -> each.amount() + " " + each.unit().name().toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" + "))
                + (strength.volume() == null ? "" : " in " + strength.volume() + " mL")
                + (strength.hourly() ? strength.hours().sameValue(ExactAmount.ONE)
                        ? " an hour" : " per " + strength.hours() + " hours" : "");
    }

    @Test
    void shouldNameWhatIsKnown_onlyWhenItCanBeCompared() {
        assertThat(Set.of(DoseUnit.MILLIGRAM, DoseUnit.GRAM, DoseUnit.MICROGRAM)).isNotEmpty()
                .allMatch(unit -> ProductStrength.of("500mg").isComparableWith(unit));
        assertThat(ProductStrength.of("500mg").isComparableWith(DoseUnit.INTERNATIONAL_UNIT)).isFalse();
        assertThat(ProductStrength.of("0.5%").isComparableWith(DoseUnit.MILLIGRAM)).isFalse();
    }

    @Test
    void shouldResolveCombinationLiquidEquivalently_regardlessOfConcentrationDenominator() {
        ProductContext per5ml = new ProductContext("SUSPENSION", "200mg/28.5mg per 5 mL", "", "", false, "AMOX-CLAV");
        ProductContext per1ml = new ProductContext("SUSPENSION", "40mg/5.7mg per 1 mL", "", "", false, "AMOX-CLAV");
        ProductContext per10ml = new ProductContext("SUSPENSION", "400mg/57mg per 10 mL", "", "", false, "AMOX-CLAV");
        String sig = "Give 400 mg by mouth BID x 10 days";

        assertThat(SigParser.parse(sig, per5ml).suggestedQuantity()).isEqualTo(200);
        assertThat(SigParser.parse(sig, per1ml).suggestedQuantity()).isEqualTo(200);
        assertThat(SigParser.parse(sig, per10ml).suggestedQuantity()).isEqualTo(200);
    }

    @Test
    void shouldWithhold_whenWrittenStrengthUnitDimensionDisagreesWithMultiIngredientProduct() {
        ProductContext combo = new ProductContext("TABLET", "500 mg / 400 IU", "", "", false, "CALCIUM VITAMIN D");
        ParsedSig result = SigParser.parse("Take 1000 IU (1000 mg) daily x 30 days", combo);

        assertThat(result.suggestedQuantity()).isZero();
    }

    @Test
    void shouldEnrichOphthalmicAndOticForms_fromNamesAndAtcRouteHint() {
        ProductContext lotemaxGel = new ProductContext("GEL", "0.5%", "", "", false, "LOTEMAX OPHTHALMIC GEL");
        ParsedSig dropGel = SigParser.parse("Instill 1-2 drops affected eye QID x 14 days", lotemaxGel);
        assertThat(dropGel.suggestedQuantity()).isEqualTo(112);

        ProductContext lotemaxByAtc = new ProductContext("GEL", "0.5%", "", "", false, "LOTEMAX", false, "S01BA04");
        assertThat(SigParser.parse("Instill 1-2 drops affected eye QID x 14 days", lotemaxByAtc).suggestedQuantity())
                .isEqualTo(112);
        assertThat(SigParser.parse("Apply 1 OU BID x 7 days", lotemaxByAtc).noQuantityReason())
                .isEqualTo(NoQuantityReason.TWO_READINGS);

        ProductContext eyeOintment = new ProductContext("OINTMENT", "0.5%", "", "", false,
                "ERYTHROMYCIN OPHTHALMIC OINTMENT");
        ParsedSig ribbonOdBid = SigParser.parse("Apply 1 cm ribbon OD BID x 7 days", eyeOintment);
        assertThat(ribbonOdBid.route()).isEqualTo("OD");
        assertThat(ribbonOdBid.frequencyCode()).isEqualTo("BID");
        assertThat(ribbonOdBid.saveBlocker()).isNull();

        ParsedSig ribbonOdAmbiguous = SigParser.parse("Apply 1 cm ribbon OD x 7 days", eyeOintment);
        assertThat(ribbonOdAmbiguous.suggestedQuantity()).isZero();
        assertThat(ribbonOdAmbiguous.saveBlocker()).isEqualTo(SigClarification.OD);

        ParsedSig dropOnEyeOintment = SigParser.parse("Instill 1 drop OU BID x 7 days", eyeOintment);
        assertThat(dropOnEyeOintment.suggestedQuantity()).isZero();
        assertThat(dropOnEyeOintment.noQuantityReason()).isEqualTo(NoQuantityReason.DOSE_FORM);

        ParsedSig bareOnEyeOintment = SigParser.parse("Apply 1 OU BID x 7 days", eyeOintment);
        assertThat(bareOnEyeOintment.suggestedQuantity()).isZero();
        assertThat(bareOnEyeOintment.noQuantityReason()).isEqualTo(NoQuantityReason.TWO_READINGS);

        ProductContext xalatan = new ProductContext("SOLUTION", "0.005%", "", "", false, "XALATAN OPHTHALMIC SOLUTION");
        ParsedSig xalatanOd = SigParser.parse("1 OD x 7 days", xalatan);
        assertThat(xalatanOd.suggestedQuantity()).isZero();
        assertThat(xalatanOd.saveBlocker()).isEqualTo(SigClarification.OD);

        ProductContext oticOintment = ProductContext.ofForm("OTIC OINTMENT");
        assertThat(SigParser.parse("Instill 2 drops AD BID x 7 days", oticOintment).noQuantityReason())
                .isEqualTo(NoQuantityReason.DOSE_FORM);

        ProductContext eyeInsert = ProductContext.ofForm("OPHTHALMIC INSERT");
        assertThat(SigParser.parse("Instill 1 drop OU daily x 7 days", eyeInsert).noQuantityReason())
                .isEqualTo(NoQuantityReason.DOSE_FORM);

        ProductContext oralAcetazolamide = new ProductContext("TABLET", "250 mg", "", "", false, "DIAMOX", false,
                "S01EC01");
        assertThat(ProductForm.of(oralAcetazolamide).is(ProductForm.Trait.EYE)).isFalse();

        ProductContext intravitreal = new ProductContext("SOLUTION FOR INJECTION", "10 mg/mL", "", "", false, "LUCENTIS",
                false, "S01LA04");
        assertThat(ProductForm.of(intravitreal).is(ProductForm.Trait.EYE)).isFalse();
    }

    @Test
    void shouldApplyCorpusCalibratedCaps_acrossDropVolumeMassAndSprayUnits() {
        ProductContext eyeDrops = ProductContext.ofForm("OPHTHALMIC SOLUTION");
        assertThat(SigParser.parse("Instill 20 drops OS BID x 1 day", eyeDrops).suggestedQuantity()).isEqualTo(40);
        assertThat(SigParser.parse("Instill 21 drops OS BID x 1 day", eyeDrops).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);
        assertThat(SigParser.parse("Instill 21 OS BID x 1 day", eyeDrops).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);
        assertThat(SigParser.parse("Instill 21 mL OS BID x 1 day", eyeDrops).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);

        ProductContext oralDrops = ProductContext.ofForm("ORAL SOLUTION");
        assertThat(SigParser.parse("Take 100 drops TID x 1 day", oralDrops).suggestedQuantity()).isEqualTo(300);
        assertThat(SigParser.parse("Take 101 drops TID x 1 day", oralDrops).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);
        assertThat(SigParser.parse("Take 250 mL QID x 1 day", oralDrops).suggestedQuantity()).isEqualTo(1000);
        assertThat(SigParser.parse("Take 1001 mL daily x 1 day", oralDrops).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);

        ProductContext cream = ProductContext.ofForm("CREAM");
        assertThat(SigParser.parse("Apply 30 g BID x 7 days", cream).suggestedQuantity()).isEqualTo(420);
        assertThat(SigParser.parse("Apply 101 g BID x 7 days", cream).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);

        ProductContext powder = ProductContext.ofForm("POWDER");
        assertThat(SigParser.parse("Take 238 g once", powder).suggestedQuantity()).isEqualTo(238);
        assertThat(SigParser.parse("Take 251 g once", powder).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);

        ProductContext nasalSpray = ProductContext.ofForm("NASAL SPRAY");
        assertThat(SigParser.parse("2 squirts each nostril daily x 30 days", nasalSpray).suggestedQuantity())
                .isEqualTo(120);
        assertThat(SigParser.parse("11 sprays daily x 7 days", nasalSpray).noQuantityReason())
                .isEqualTo(NoQuantityReason.IMPLAUSIBLE);
    }

    @ParameterizedTest(name = "{0} / {1} / {2} -> {3}")
    @CsvSource(delimiter = '|', value = {
        "OPHTHALMIC GEL-FORMING SOLUTION | ''        | ''           | Drops",
        "SOLUTION                       | S01BA04   | ''           | Drops",
        "SOLUTION                       | S02AA01   | ''           | Drops",
        "SUSPENSION                     | S03CA04   | ''           | Drops",
        "SOLUTION                       | A10AB01   | 5 mg/mL      | mL",
        "SOLUTION                       | ORAL      | 10 units/mL  | ''",
        "DROPS                          | NASAL     | ''           | Drops",
        "DROPS                          | ORAL      | 400 IU       | ''",
        "OTIC SPRAY                     | ''        | ''           | Sprays",
        "OPHTHALMIC GEL                 | ''        | ''           | ''",
        "OPHTHALMIC INSERT              | ''        | ''           | ''",
        "TABLET                         | S01EC01   | 250 mg       | Tabs",
        "CAPSULE                        | ''        | ''           | Caps",
        "CAPSULE FOR INHALATION         | ''        | ''           | ''",
        "PATCH                          | ''        | ''           | Patch",
        "SUPPOSITORY                    | ''        | ''           | Supp",
        "SOLUTION FOR INJECTION         | S01LA04   | 10 mg/mL     | ''",
        "POWDER FOR SUSPENSION          | ''        | 25 mg/5 mL   | mL",
        "POWDER                         | ''        | ''           | ''",
        "TOPICAL SPRAY                  | ''        | ''           | ''",
        "AEROSOL                        | ''        | ''           | Puffs",
        "METERED POWDER                 | ''        | ''           | Puffs",
        "OINTMENT                       | ''        | ''           | gm",
        "VAGINAL GEL                    | ''        | ''           | ''",
        "STRIP                          | ''        | ''           | ''",
        "LANCET                         | ''        | ''           | ''",
        "''                             | ''        | ''           | ''"
    })
    void shouldKeepRedrawUnitsConsistentWithTheProduct_whenApplyingRouteHints(
            String form, String routeHint, String strength, String expected) {
        ProductContext product = new ProductContext(form, strength, "", "", false, "", false, routeHint);
        assertThat(SigDispense.administrationUnit(product)).isEqualTo(expected);
    }

    @Test
    void shouldNormalizeUnitsRouteHintsAndNullContext_forProductClassification() {
        // ProductContext null-field coercion & ProductForm null/routeHint/ATC coverage.
        ProductContext withNulls = new ProductContext(null, null, null, null, false, null, false, null);
        assertThat(withNulls.names()).isEmpty();
        assertThat(withNulls.routeHint()).isEmpty();
        assertThat(ProductForm.of((ProductContext) null)).isEqualTo(ProductForm.UNKNOWN);
        assertThat(SigDispense.administrationUnit(null)).isEmpty();

        ProductContext oticAtc = new ProductContext("SOLUTION", "0.3%", "", "", false, "CIPRODEX", false, "S02AA01");
        assertThat(ProductForm.of(oticAtc).is(ProductForm.Trait.EAR)).isTrue();
        assertThat(SigDispense.administrationUnit(oticAtc)).isEqualTo("Drops");

        ProductContext combinedAtc = new ProductContext("SOLUTION", "", "", "", false, "SOFRADEX", false, "S03CA04");
        assertThat(ProductForm.of(combinedAtc).is(ProductForm.Trait.EYE)).isTrue();
        assertThat(ProductForm.of(combinedAtc).is(ProductForm.Trait.EAR)).isTrue();

        ProductContext oticRoute = new ProductContext("SUSPENSION", "", "", "", false, "EAR DROP", false, "OTIC");
        assertThat(ProductForm.of(oticRoute).is(ProductForm.Trait.EAR)).isTrue();

        ProductContext oralRoute = new ProductContext("SOLUTION", "", "", "", false, "ORAL SOL", false, "ORAL");
        assertThat(ProductForm.of(oralRoute).is(ProductForm.Trait.EYE)).isFalse();
        assertThat(ProductForm.of(ProductContext.ofForm("---"))).isEqualTo(ProductForm.UNKNOWN);
        ProductContext blankFormEye = new ProductContext("", "", "", "", false, "TIMOLOL", false, "OPHTHALMIC");
        assertThat(ProductForm.of(blankFormEye).is(ProductForm.Trait.EYE)).isTrue();
        for (String form : new String[] {
                "DROP", "INHALANT", "NEBULIZATION", "INTRAVITREAL", "IMPLANT", "DERMAL", "JELLY", "PASTE",
                "PASTILLE", "TROCHE", "WAFER", "SOFTGEL", "VAGINAL TABLET", "OPHTHALMIC OINTMENT",
                "TOPICAL AEROSOL", "OPHTHALMIC INSERT", "TEST STRIPS"
        }) {
            assertThat(ProductForm.of(ProductContext.ofForm(form))).isNotNull();
        }
        assertThat(SigDispense.administrationUnit(new ProductContext("VAGINAL TABLET", "100 mg", "mg", "", false, "CLOTRIMAZOLE")))
                .isEmpty();
        assertThat(SigDispense.administrationUnit(new ProductContext("OPHTHALMIC OINTMENT", "0.5%", "%", "", false, "ERYTHROMYCIN")))
                .isEmpty();
        assertThat(SigDispense.administrationUnit(new ProductContext("NASAL SPRAY", "50 mcg/act", "mcg/act", "", false, "FLUTICASONE")))
                .isEqualTo("Sprays");
        assertThat(SigDispense.administrationUnit(new ProductContext("TOPICAL AEROSOL", "0.1%", "%", "", false, "FOAM")))
                .isEmpty();
        assertThat(SigDispense.administrationUnit(new ProductContext("ORAL DROPS", "400 IU/mL", "IU/mL", "", false, "VIT D")))
                .isEmpty();
        assertThat(SigDispense.administrationUnit(new ProductContext("ORAL DROPS", "50 mg/5 mL", "mg/5 mL", "", false, "DROPS")))
                .isEmpty();
        assertThat(SigDispense.administrationUnit(new ProductContext("INHALATION POWDER", "100 mcg/act", "mcg/act", "", false, "DISKUS")))
                .isEqualTo("Puffs");

        // DoseUnit strength/activity/actuation/dispensing normalization helpers.
        assertThat(DoseUnit.isStrengthUnitText(null)).isFalse();
        assertThat(DoseUnit.isStrengthUnitText("")).isFalse();
        assertThat(DoseUnit.isStrengthUnitText("/")).isFalse();
        assertThat(DoseUnit.isStrengthUnitText("% w/v")).isTrue();
        assertThat(DoseUnit.isStrengthUnitText("micg")).isTrue();
        assertThat(DoseUnit.isStrengthUnitText("\u00B5g")).isTrue();
        assertThat(DoseUnit.isStrengthUnitText("\u03BCg")).isTrue();
        assertThat(DoseUnit.isStrengthUnitText("foo/bar")).isFalse();
        assertThat(DoseUnit.isActivityUnitText("100 u/ml")).isTrue();
        assertThat(DoseUnit.isActivityUnitText("400 IU/mL")).isTrue();
        assertThat(DoseUnit.isActivityUnitText("500 mg")).isFalse();
        assertThat(DoseUnit.isActuationUnitText("100 mcg/act")).isTrue();
        assertThat(DoseUnit.isActuationUnitText("100 mcg/5mL")).isFalse();
        assertThat(DoseUnit.isVolumeConcentrationUnitText("250 mg/5 mL")).isTrue();
        assertThat(DoseUnit.isVolumeConcentrationUnitText("250 mg")).isFalse();

        assertThat(DoseUnit.comparableDispensingUnit("  2   capsules ")).isEqualTo("2 capsule");
        assertThat(DoseUnit.comparableDispensingUnit("bottles")).isEqualTo("bottle");
        assertThat(DoseUnit.comparableDispensingUnit("patches")).isEqualTo("patch");
        assertThat(DoseUnit.comparableDispensingUnit("lozenges")).isEqualTo("lozenge");
        assertThat(DoseUnit.comparableDispensingUnit("troches")).isEqualTo("lozenge");
        assertThat(DoseUnit.comparableDispensingUnit("pastilles")).isEqualTo("lozenge");
        assertThat(DoseUnit.comparableDispensingUnit("sachets")).isEqualTo("sachet");
        assertThat(DoseUnit.comparableDispensingUnit("packets")).isEqualTo("sachet");
        assertThat(DoseUnit.comparableDispensingUnit("applicators")).isEqualTo("applicator");
        assertThat(DoseUnit.comparableDispensingUnit("applicatorful")).isEqualTo("applicator");
        assertThat(DoseUnit.comparableDispensingUnit("applications")).isEqualTo("application");
        assertThat(DoseUnit.comparableDispensingUnit("pumps")).isEqualTo("pump");
        assertThat(DoseUnit.comparableDispensingUnit("scoops")).isEqualTo("scoop");
        assertThat(DoseUnit.comparableDispensingUnit("capfuls")).isEqualTo("scoop");
        assertThat(DoseUnit.comparableDispensingUnit("nebules")).isEqualTo("nebule");
        assertThat(DoseUnit.comparableDispensingUnit("nebs")).isEqualTo("neb");
        assertThat(DoseUnit.comparableDispensingUnit("cprs")).isEqualTo("tablet");
        assertThat(DoseUnit.comparableDispensingUnit("5 mL")).isEqualTo("5 ml");
        assertThat(DoseUnit.comparableDispensingUnit("cc")).isEqualTo("ml");
        assertThat(DoseUnit.comparableDispensingUnit("\u00B5g")).isEqualTo("mcg");
        assertThat(DoseUnit.comparableDispensingUnit("\u03BCg")).isEqualTo("mcg");
        assertThat(DoseUnit.comparableDispensingUnit("1 tsp")).isEqualTo("1 tsp");
        assertThat(DoseUnit.comparableDispensingUnit("units")).isEqualTo("unit");
        assertThat(DoseUnit.comparableDispensingUnit("iu")).isEqualTo("unit");
        assertThat(DoseUnit.comparableDispensingUnit("custom  unit")).isEqualTo("custom unit");
        assertThat(DoseUnit.comparableDispensingUnit("")).isEmpty();
        assertThat(DoseUnit.GRAM.symbol()).isEqualTo("g");
        assertThat(DoseUnit.INTERNATIONAL_UNIT.symbol()).isEqualTo("units");
        assertThat(DoseUnit.MILLIEQUIVALENT.symbol()).isEqualTo("meq");
        assertThat(DoseUnit.MILLIMOLE.symbol()).isEqualTo("mmol");

        // SigText null-safe ASCII equality and case folding.
        assertThat(SigText.sameAscii(null, null)).isTrue();
        assertThat(SigText.sameAscii(null, "OD")).isFalse();
        assertThat(SigText.sameAscii("OD", null)).isFalse();
        assertThat(SigText.sameAscii("od", "OD")).isTrue();
    }

    @Test
    void shouldHandleNameStrengthsAndCombinations_withoutFalseIngredientsOrOverflow() {
        // 1a: bare brand numbers must not leak into strength, multi-rated combos accumulate, bottle volume ignored.
        assertThat(ProductStrength.of((ProductContext) null)).isEqualTo(ProductStrength.NONE);
        ProductContext omega3 = new ProductContext("CAPSULE", "", "", "", false, "Omega 3 1000 mg");
        assertThat(SigParser.parse("Take 1000 mg daily x 7 days", omega3).suggestedQuantity()).isEqualTo(7);
        ProductContext vitB12 = new ProductContext("TABLET", "", "", "", false, "Vitamin B 12 1000 mcg");
        assertThat(SigParser.parse("Take 1000 mcg daily x 7 days", vitB12).suggestedQuantity()).isEqualTo(7);
        ProductContext tylenol3 = new ProductContext("TABLET", "", "", "", false, "Tylenol 3 300 mg");
        assertThat(SigParser.parse("Take 300 mg daily x 7 days", tylenol3).suggestedQuantity()).isEqualTo(7);
        ProductContext alesse = new ProductContext("TABLET", "", "", "", false, "Alesse 21 100-20 mcg");
        assertThat(ProductStrength.of(alesse).ingredients()).hasSize(2);
        ProductContext monistat3 = new ProductContext("SUPPOSITORY", "", "", "", false, "Monistat 3 400 mg");
        assertThat(SigParser.parse("Insert 400 mg daily x 3 days", monistat3).suggestedQuantity()).isEqualTo(3);
        ProductContext amoxBottle = new ProductContext("SUSPENSION", "", "", "", false, "Amoxicillin 250 mg/5 mL 100 mL");
        assertThat(SigParser.parse("Take 500 mg TID x 7 days", amoxBottle).suggestedQuantity()).isEqualTo(210);
        ProductContext amoxClav = new ProductContext("SUSPENSION", "", "", "", false, "Amox-Clav 400 mg / 57 mg / 5 mL");
        assertThat(ProductStrength.of(amoxClav).ingredients()).hasSize(2);
        ProductContext mismatchedDenom = new ProductContext("SOLUTION", "", "", "", false, "Drug 10 mg/5 mL / 5 mg/1 mL");
        assertThat(ProductStrength.of(mismatchedDenom)).isEqualTo(ProductStrength.UNREADABLE);

        // 1b: w/w concentration fails closed, equal g/g is pure, larger/smaller g/g is two ingredients, "per" rejected.
        assertThat(ProductStrength.of("10 g / 100 g")).isEqualTo(ProductStrength.UNREADABLE);
        assertThat(ProductStrength.of("1 g / 1 g").ingredients()).hasSize(1);
        assertThat(ProductStrength.of("4 g / 0.5 g").ingredients()).hasSize(2);
        assertThat(ProductStrength.of("500 mg per 500 mg")).isEqualTo(ProductStrength.UNREADABLE);
        assertThat(ProductStrength.of("500 mg per 5 mL").ingredients()).hasSize(1);

        // 1c: zero denominator in hourly patch strength fails closed.
        assertThat(ProductStrength.of("25 mcg/0 hr")).isEqualTo(ProductStrength.UNREADABLE);

        // 2a: combo named by largest strength ingredient only when not number-only.
        ProductContext clavulin = new ProductContext("TABLET", "875 mg / 125 mg", "", "", false, "CLAVULIN 875");
        assertThat(SigParser.parse("Take 875 BID x 7 days", clavulin).suggestedQuantity()).isEqualTo(14);
        assertThat(SigParser.parse("Take 125 BID x 7 days", clavulin).suggestedQuantity()).isZero();
        ProductContext advair = new ProductContext("INHALER", "250/50", "", "", false, "ADVAIR 250/50");
        assertThat(SigParser.parse("Inhale 250 BID x 7 days", advair).suggestedQuantity()).isZero();

        // 2b: only hyphenated descending amounts are treated as combo pairs; "to" blocks with REVERSED_BOUNDS and
        // "or" fails closed as a strength range rather than falsely resolving as a combination pair.
        assertThat(SigParser.parse("Take 875-125 mg BID x 7 days", clavulin).suggestedQuantity()).isEqualTo(14);
        ParsedSig reversedTo = SigParser.parse("Take 875 to 125 mg BID x 7 days", clavulin);
        assertThat(reversedTo.saveBlocker()).isEqualTo(SigClarification.REVERSED_BOUNDS);
        ParsedSig reversedOr = SigParser.parse("Take 875 or 125 mg BID x 7 days", clavulin);
        assertThat(reversedOr.suggestedQuantity()).isZero();
        assertThat(reversedOr.noQuantityReason()).isEqualTo(NoQuantityReason.STRENGTH);

        // 2c & 2d: cross-measure single-ingredient mismatch and contradicting beside strength fail closed.
        ProductContext mgTab = new ProductContext("TABLET", "500 mg", "", "", false, "MED 500");
        assertThat(SigParser.parse("Take 1000 IU daily x 7 days", mgTab).suggestedQuantity()).isZero();
        ProductContext comboTab = new ProductContext("TABLET", "500 mg / 125 mg", "", "", false, "COMBO");
        assertThat(SigParser.parse("Take 1 tab (1000 mg) BID x 7 days", comboTab).suggestedQuantity()).isZero();
        assertThat(SigParser.parse("Take 1 tab (500 mg) BID x 7 days", comboTab).suggestedQuantity()).isEqualTo(14);

        // 5g: lozenge/wafer/troche/pastille are ORAL_SOLID and NOT SPLITTABLE.
        for (String form : new String[] {"LOZENGE", "WAFER", "TROCHE", "PASTILLE"}) {
            ProductForm parsed = ProductForm.of(ProductContext.ofForm(form));
            assertThat(parsed.is(ProductForm.Trait.ORAL_SOLID)).as(form).isTrue();
            assertThat(parsed.is(ProductForm.Trait.SPLITTABLE)).as(form).isFalse();
            ProductForm fromName = ProductForm.of(new ProductContext("", "", "", "", false, "MED " + form));
            assertThat(fromName.is(ProductForm.Trait.ORAL_SOLID)).as("name " + form).isTrue();
            assertThat(fromName.is(ProductForm.Trait.SPLITTABLE)).as("name " + form).isFalse();
        }
    }

    @Test
    void shouldGuardSymbolAndUnitConversion_forNumberOnlyProductsAndIncompatibleUnits() {
        ProductContext advair = new ProductContext("INHALER", "250/50", "", "", false, "Advair 250/50");
        ParsedSig parsed = SigParser.parse("Inhale 1 puff (250/50) BID x 30 days", advair);
        assertThat(parsed).isNotNull();
        assertThat(parsed.suggestedQuantity()).isEqualTo(60);

        assertThat(DoseUnit.MILLIGRAM.symbol()).isEqualTo("mg");
        org.assertj.core.api.Assertions.assertThatThrownBy(DoseUnit.UNSTATED::symbol)
                .isInstanceOf(IllegalStateException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(DoseUnit.TABLET::symbol)
                .isInstanceOf(IllegalStateException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> DoseUnit.MILLIGRAM.inUnitOf(ExactAmount.ONE, DoseUnit.MILLILITRE))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
