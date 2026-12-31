/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;

import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("An allergy as it is recorded from the reaction form")
@Tag("unit")
@Tag("rx")
class AllergyComposerUnitTest extends CarlosUnitTestBase {

    private static final int FREE_TEXT = 0;
    private static final int ATC_CLASS = 8;
    private static final int BRAND = 13;

    private final AllergyComposer composer = new AllergyComposer();
    private final Map<String, Object> entries = new HashMap<>();

    private Allergy compose(String drugrefId, int type, String name, Allergy original) {
        entries.put("name", name);
        return composer.compose(drugrefId, type, Forms.of(RxAllergyForm.class, entries), original);
    }

    private static Allergy original(int type, String name) {
        Allergy original = new Allergy();
        original.setId(42);
        original.setTypeCode(type);
        original.setDescription(name);
        return original;
    }

    @Nested
    @DisplayName("What the reaction form asks")
    class Reaction {

        @ParameterizedTest(name = "{0} -> {1} ({2})")
        @CsvSource({"2024-02-29, 2024-02-29, ", "2024-5-3, 2024-05-03, ", "2024-05, 2024-05, YYYY-MM",
                "2024-5, 2024-05, YYYY-MM", "2019, 2019, YYYY", "'2019 ', 2019, YYYY", "'', '', ", ", '', "})
        void shouldKeepThePrecision_ofTheStartDate(String typed, String shown, String format) {
            entries.put("startDate", typed);

            Allergy allergy = compose("", FREE_TEXT, "Latex", null);

            assertThat(allergy.getStartDateFormatted()).isEqualTo(shown);
            assertThat(allergy.getStartDateFormat()).isEqualTo(format);
        }

        @Test
        void shouldHoldTheOtherEntries_asTheyWereTyped() {
            entries.putAll(Map.of("reactionDescription", "Hives", "ageOfOnset", "7", "severityOfReaction", "3",
                    "onSetOfReaction", "2", "lifeStage", "C"));

            Allergy allergy = compose("", FREE_TEXT, "Latex", null);

            assertThat(allergy).extracting("description", "reaction", "ageOfOnset", "severityOfReaction",
                    "onsetOfReaction", "lifeStage").containsExactly("Latex", "Hives", "7", "3", "2", "C");
        }

        @ParameterizedTest
        @CsvSource({"on, true", "off, false", ", true"})
        void shouldKeepWhetherItIsADrug_unlessTheFormSaysSo(String sent, boolean nonDrug) {
            Allergy imported = original(FREE_TEXT, "Latex");
            imported.setReactionType("AR");
            imported.setRegionalIdentifier("12345678");
            imported.setNonDrug(true);
            entries.put("nonDrug", sent);

            Allergy allergy = compose("", FREE_TEXT, "Latex", imported);

            assertThat(allergy.isNonDrug()).isEqualTo(nonDrug);
            assertThat(allergy.getReactionType()).isEqualTo("AR");
            assertThat(allergy.getRegionalIdentifier()).isEqualTo("12345678");
        }

        @ParameterizedTest
        @CsvSource({"0, No Known Drug Allergies", "14, Latex"})
        void shouldTakeNothingFromTheOriginal_whenTheAllergenIsAnother(int type, String name) {
            Allergy original = original(type, name);
            original.setReactionType("AL");
            original.setRegionalIdentifier("12345678");
            original.setNonDrug(null);

            Allergy allergy = compose("", FREE_TEXT, "Latex", original);

            assertThat(allergy.isNonDrug()).isFalse();
            assertThat(allergy.getRegionalIdentifier()).isEmpty();
            assertThat(allergy.getReactionType()).isNullOrEmpty();
        }
    }

    @Nested
    @DisplayName("A class of drugs")
    class DrugClass {

        @ParameterizedTest(name = "{0} -> {1}")
        @CsvSource({"PENICILLINS, J01C", "SULFONAMIDES, J01E"})
        void shouldBeFiledUnderItsCode_withoutANumberOfDrugRef(String name, String atc) {
            entries.put("atc", atc);
            try (MockedConstruction<RxDrugData> drugRef = mockConstruction(RxDrugData.class)) {
                Allergy allergy = compose("", ATC_CLASS, name, null);

                assertThat(allergy.getTypeCode()).isEqualTo(ATC_CLASS);
                assertThat(allergy.getAtc()).isEqualTo(atc);
                assertThat(allergy.getDescription()).isEqualTo(name);
                assertThat(allergy.getDrugrefId()).isNull();
                assertThat(allergy.getRegionalIdentifier()).isEmpty();
                assertThat(drugRef.constructed()).isEmpty();
            }
        }

        /** Numbers under which the shortcuts of older versions recorded two classes; they name other products today. */
        @ParameterizedTest(name = "{0}/{1} -> {2}")
        @CsvSource({"44452, PENICILLINS, J01C", "44159, SULFONAMIDES, J01E"})
        void shouldReplaceTheNumberOfAnOldShortcut_byTheCodeOfTheClass(String id, String name, String atc) {
            Allergy original = original(10, name);
            original.setDrugrefId(id);

            for (Allergy replaced : new Allergy[]{null, original}) {
                Allergy allergy = compose(id, 10, name, replaced);

                assertThat(allergy.getTypeCode()).isEqualTo(ATC_CLASS);
                assertThat(allergy.getAtc()).isEqualTo(atc);
                assertThat(allergy.getDrugrefId()).isNull();
            }
        }

        @ParameterizedTest
        @CsvSource({"J01C, J01C, AL", "J01C, J01E,", "J01,, AL", "J,, AL"})
        void shouldKeepTheReactionType_onlyForTheSameClass(String stored, String sent, String reactionType) {
            Allergy original = original(ATC_CLASS, "Antibiotics");
            original.setAtc(stored);
            original.setNonDrug(null);
            original.setReactionType("AL");
            entries.put("atc", sent);

            Allergy allergy = compose("", ATC_CLASS, "Antibiotics", original);

            assertThat(allergy.getReactionType()).isEqualTo(reactionType);
            assertThat(allergy.getAtc()).isEqualTo(sent == null ? stored : sent);
            if (reactionType != null) {
                assertThat(allergy.isNonDrug()).isNull();
            }
        }

        @Test
        void shouldNotLendItsCode_toAnotherKindOfAllergen() {
            entries.put("atc", "J01C");

            Allergy allergy = compose("39007", 11, "AMOXICILLIN", null);

            assertThat(allergy.getAtc()).isEmpty();
            assertThat(allergy.getTypeCode()).isEqualTo(11);
            assertThat(allergy.getDrugrefId()).isEqualTo("39007");
        }
    }

    @ParameterizedTest(name = "type {0}")
    @ValueSource(ints = {ATC_CLASS, 10, 11, 12, 14})
    void shouldNotAskDrugRefForCodes_whenItIsNotABrand(int type) {
        try (MockedConstruction<RxDrugData> drugRef = mockConstruction(RxDrugData.class)) {
            Allergy allergy = compose("39007", type, "PENICILLINS", null);

            assertThat(allergy.getDrugrefId()).isEqualTo("39007");
            assertThat(allergy.getRegionalIdentifier()).isNullOrEmpty();
            assertThat(drugRef.constructed()).isEmpty();
        }
    }

    @Nested
    @DisplayName("A brand")
    class Brand {

        /** What DrugRef knows under the number 100 of its present data. */
        private final RxDrugData.DrugMonograph amoxil = monograph("AMOXIL", "00012345", "J01CA04");
        private final RxDrugData.DrugMonograph anotherProduct = monograph("FAKE OTHER PRODUCT", "00099999", "B01AA03");

        private static RxDrugData.DrugMonograph monograph(String product, String din, String atc) {
            RxDrugData.DrugMonograph monograph = mock(RxDrugData.DrugMonograph.class);
            monograph.product = product;
            monograph.regionalIdentifier = din;
            when(monograph.getAtc()).thenReturn(atc);
            return monograph;
        }

        private static Allergy recorded(String din, String atc) {
            Allergy allergy = original(BRAND, "AMOXIL");
            allergy.setDrugrefId("100");
            allergy.setRegionalIdentifier(din);
            allergy.setAtc(atc);
            return allergy;
        }

        private static MockedConstruction<RxDrugData> drugRefWith(RxDrugData.DrugMonograph product) {
            return mockConstruction(RxDrugData.class, (drugRef, _) -> when(drugRef.getDrug("100")).thenReturn(product));
        }

        private static void assertCodes(Allergy allergy, String din, String atc) {
            assertThat(allergy.getRegionalIdentifier()).isEqualTo(din);
            assertThat(allergy.getAtc()).isEqualTo(atc);
        }

        @Test
        void shouldHoldTheCodesOfTheProduct_thatDrugRefKnows() {
            try (var _ = drugRefWith(amoxil)) {
                assertCodes(compose("100", BRAND, "AMOXIL", null), "00012345", "J01CA04");
            }
        }

        @Test
        void shouldHoldTheCodesOfTheProduct_whenItReplacesNkda() {
            try (var _ = drugRefWith(amoxil)) {
                Allergy nkda = original(FREE_TEXT, "No Known Drug Allergies");
                nkda.setDrugrefId("0");

                assertCodes(compose("100", BRAND, "AMOXIL", nkda), "00012345", "J01CA04");
            }
        }

        @Test
        void shouldBeRecordedWithoutCodes_whenDrugRefFails() {
            try (var _ = mockConstruction(RxDrugData.class, (drugRef, _) ->
                    when(drugRef.getDrug("100")).thenThrow(new NoSuchElementException("none")))) {
                Allergy allergy = compose("100", BRAND, "AMOXIL", null);

                assertCodes(allergy, "", "");
                assertThat(allergy.getDrugrefId()).isEqualTo("100");
            }
        }

        @Test
        void shouldBeRecordedWithoutCodes_whenDrugRefKnowsNoProductWithThisNumber() {
            try (var _ = drugRefWith(null)) {
                assertCodes(compose("100", BRAND, "AMOXIL", null), "", "");
            }
        }

        /** The number is a row of one DrugRef build: another build can have another drug there (#6989). */
        @Test
        void shouldBeRecordedWithoutCodes_whenTheNumberNamesAnotherProduct() {
            try (var _ = drugRefWith(anotherProduct)) {
                Allergy allergy = compose("100", BRAND, "AMOXIL", null);

                assertCodes(allergy, "", "");
                assertThat(allergy.getDescription()).isEqualTo("AMOXIL");
            }
        }

        @ParameterizedTest(name = "ID={0}")
        @ValueSource(strings = {"", "0", "null"})
        void shouldNotAskDrugRef_whenItWasSentWithoutANumber(String drugrefId) {
            try (MockedConstruction<RxDrugData> drugRef = mockConstruction(RxDrugData.class)) {
                assertCodes(compose(drugrefId, BRAND, "AMOXIL", null), "", "");
                assertThat(drugRef.constructed()).isEmpty();
            }
        }

        @Test
        void shouldKeepItsCodes_whenOnlyTheReactionIsAmended() {
            try (MockedConstruction<RxDrugData> drugRef = drugRefWith(anotherProduct)) {
                entries.put("reactionDescription", "corrected reaction");

                Allergy allergy = compose("100", BRAND, "AMOXIL", recorded("00012345", "J01CA04"));

                assertCodes(allergy, "00012345", "J01CA04");
                assertThat(allergy.getReaction()).isEqualTo("corrected reaction");
                assertThat(drugRef.constructed()).isEmpty();
            }
        }

        @Test
        void shouldFindItsMissingAtcCode_byItsDin() throws Exception {
            try (MockedConstruction<RxDrugData> drugRef = mockConstruction(RxDrugData.class, (client, _) -> {
                when(client.getDrugByDIN("00012345")).thenReturn(amoxil);
                when(client.getDrug("100")).thenReturn(anotherProduct);
            })) {
                assertCodes(compose("100", BRAND, "AMOXIL", recorded("00012345", null)), "00012345", "J01CA04");

                for (RxDrugData client : drugRef.constructed()) {
                    verify(client, never()).getDrug(anyString());
                }
            }
        }

        @Test
        void shouldStayWithoutCodes_whenTheNumberNamesAnotherProductToday() {
            try (var _ = drugRefWith(anotherProduct)) {
                assertCodes(compose("100", BRAND, "AMOXIL", recorded(null, null)), "", "");
            }
        }
    }
}
