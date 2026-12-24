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
        "50 mcg/24 hour           | 50 microgram an hour",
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
                + (strength.hourly() ? " an hour" : "");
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
}
