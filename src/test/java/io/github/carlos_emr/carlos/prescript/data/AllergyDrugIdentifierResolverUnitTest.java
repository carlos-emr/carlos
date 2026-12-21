/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.data;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.AllergyDrugIdentifierResolver.Identifiers;
import io.github.carlos_emr.carlos.prescript.data.AllergyDrugIdentifierResolver.Product;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for {@link AllergyDrugIdentifierResolver}: which DIN and ATC code a brand allergy is
 * saved with when its DrugRef search id may have been reassigned to another product (issue #6989).
 *
 * <p>The products are synthetic. AMOXIL is the allergen throughout; PROZAC stands for the product
 * a rebuilt DrugRef gives AMOXIL's old search id to.</p>
 *
 * @since 2026-12-08
 */
@DisplayName("AllergyDrugIdentifierResolver Unit Tests")
@Tag("unit")
@Tag("rx")
class AllergyDrugIdentifierResolverUnitTest {

    private static final String AMOXIL = "AMOXIL 500MG";
    private static final String AMOXIL_DIN = "00012345";
    private static final String AMOXIL_ATC = "J01CA04";
    private static final Product PROZAC = new Product("PROZAC 20MG", "00098765", "N06AB03");

    /** A DrugRef stand-in that records what it is asked. */
    private static final class FakeDrugRef implements AllergyDrugIdentifierResolver.DrugLookup {
        private final Map<String, Product> bySearchId = new HashMap<>();
        private final Map<String, Product> byDin = new HashMap<>();
        private final List<String> asked = new ArrayList<>();
        private boolean unreachable;

        @Override
        public Product bySearchId(String searchId) throws Exception {
            asked.add("id:" + searchId);
            if (unreachable) {
                throw new java.io.IOException("DrugRef is down");
            }
            return bySearchId.get(searchId);
        }

        @Override
        public Product byDin(String din) throws Exception {
            asked.add("din:" + din);
            if (unreachable) {
                throw new java.io.IOException("DrugRef is down");
            }
            return byDin.get(din);
        }
    }

    private final FakeDrugRef drugRef = new FakeDrugRef();
    private final AllergyDrugIdentifierResolver resolver = new AllergyDrugIdentifierResolver(drugRef);

    private static Allergy brandAllergy(String description, String searchId, String din, String atc) {
        Allergy allergy = new Allergy();
        allergy.setTypeCode(AllergyDrugIdentifierResolver.BRAND_TYPE_CODE);
        allergy.setDescription(description);
        allergy.setDrugrefId(searchId);
        allergy.setRegionalIdentifier(din);
        allergy.setAtc(atc);
        return allergy;
    }

    @Nested
    @DisplayName("amending an allergy")
    class Amendment {

        @Test
        @DisplayName("should keep the stored DIN and ATC code and ask DrugRef nothing")
        void shouldKeepStoredCodes_whenTheSameAllergenIsAmended() {
            // The stored search id now belongs to another product: the defect of #6989.
            drugRef.bySearchId.put("100", PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, AMOXIL_ATC);

            Identifiers identifiers = resolver.resolve(AMOXIL, "100", stored);

            assertThat(identifiers).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
            assertThat(drugRef.asked).isEmpty();
        }

        @Test
        @DisplayName("should keep the stored codes when DrugRef cannot be reached")
        void shouldKeepStoredCodes_whenDrugRefIsUnreachable() {
            drugRef.unreachable = true;
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, AMOXIL_ATC);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
        }

        @Test
        @DisplayName("should read a missing ATC code by the stored DIN, not by the search id")
        void shouldResolveAtcByDin_whenTheAllergyHasADinButNoAtc() {
            drugRef.bySearchId.put("100", PROZAC);
            drugRef.byDin.put(AMOXIL_DIN, new Product(AMOXIL, AMOXIL_DIN, AMOXIL_ATC));
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, " ");

            Identifiers identifiers = resolver.resolve(AMOXIL, "100", stored);

            assertThat(identifiers).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
            assertThat(drugRef.asked).containsExactly("din:" + AMOXIL_DIN);
        }

        @Test
        @DisplayName("should keep the DIN and leave the ATC code open when the DIN is no longer listed")
        void shouldKeepDinWithoutAtc_whenTheDinResolvesNothing() {
            drugRef.bySearchId.put("100", PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, null));
            assertThat(drugRef.asked).containsExactly("din:" + AMOXIL_DIN);
        }

        @Test
        @DisplayName("should not take the ATC code of an answer that carries another DIN")
        void shouldIgnoreDinAnswer_whenItCarriesAnotherDin() {
            drugRef.byDin.put(AMOXIL_DIN, PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, null));
        }

        @Test
        @DisplayName("should keep the DIN without an ATC code when the lookup by DIN fails")
        void shouldKeepDinWithoutAtc_whenTheDinLookupFails() {
            drugRef.unreachable = true;
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, null));
        }

        @Test
        @DisplayName("should refuse a reassigned search id for an allergy that holds no codes")
        void shouldTakeNoCodes_whenTheSearchIdNamesAnotherProduct() {
            drugRef.bySearchId.put("100", PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", null, null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(null, null));
        }

        @Test
        @DisplayName("should fill the codes of an allergy that holds none when its search id still names it")
        void shouldFillCodes_whenTheSearchIdStillNamesTheAllergen() {
            drugRef.bySearchId.put("100", new Product(AMOXIL, AMOXIL_DIN, AMOXIL_ATC));
            Allergy stored = brandAllergy(AMOXIL, "100", null, null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
        }

        @Test
        @DisplayName("should keep a stored ATC code and only add the DIN from a search id that names the allergen")
        void shouldKeepStoredAtc_whenOnlyTheDinIsMissing() {
            drugRef.bySearchId.put("100", new Product(AMOXIL, AMOXIL_DIN, "J01CA99"));
            Allergy stored = brandAllergy(AMOXIL, "100", null, AMOXIL_ATC);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
        }

        @Test
        @DisplayName("should not keep a search id that an older save stored in the DIN column")
        void shouldNotTreatStoredSearchId_asADin() {
            // Before #4446, and in OSCAR, a save wrote the search id as the regional identifier
            // whenever no DIN resolved.
            drugRef.bySearchId.put("100", PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", " 100 ", null);

            assertThat(resolver.resolve(AMOXIL, "100", stored)).isEqualTo(new Identifiers(null, null));
            assertThat(drugRef.asked).containsExactly("id:100");
        }

        @Test
        @DisplayName("should treat an amendment that names another allergen as a new choice")
        void shouldIgnoreStoredCodes_whenTheSubmittedNameIsAnotherAllergen() {
            drugRef.bySearchId.put("200", PROZAC);
            Allergy stored = brandAllergy(AMOXIL, "100", AMOXIL_DIN, AMOXIL_ATC);

            assertThat(resolver.resolve(PROZAC.name(), "200", stored))
                    .isEqualTo(new Identifiers(PROZAC.din(), PROZAC.atc()));
        }

        @Test
        @DisplayName("should not carry codes over from an allergy of another type")
        void shouldIgnoreStoredCodes_whenTheReplacedEntryIsNotABrandAllergen() {
            // A first allergy replaces the "No Known Drug Allergies" entry; a class allergen keeps
            // its class code in the ATC column. Neither is this brand product's codes.
            Allergy replaced = brandAllergy(AMOXIL, null, AMOXIL_DIN, "J01C");
            replaced.setTypeCode(AllergyAtcClass.TYPE_CODE);
            drugRef.bySearchId.put("100", new Product(AMOXIL, AMOXIL_DIN, AMOXIL_ATC));

            assertThat(resolver.resolve(AMOXIL, "100", replaced)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
            assertThat(drugRef.asked).containsExactly("id:100");
        }
    }

    @Nested
    @DisplayName("adding an allergy")
    class NewAllergy {

        @Test
        @DisplayName("should take the codes of the product the search id names")
        void shouldTakeCodes_whenTheSearchIdNamesTheAllergen() {
            drugRef.bySearchId.put("100", new Product(AMOXIL, AMOXIL_DIN, AMOXIL_ATC));

            assertThat(resolver.resolve(AMOXIL, "100", null)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
        }

        @ParameterizedTest(name = "\"{0}\" is \"{1}\"")
        @CsvSource({
                "'AMOXIL 500MG', 'amoxil 500mg'",
                "'AMOXIL 500MG', '  AMOXIL   500MG '",
        })
        @DisplayName("should compare names without regard to letter case or spacing")
        void shouldMatchNames_ignoringCaseAndSpacing(String allergen, String listed) {
            drugRef.bySearchId.put("100", new Product(listed, AMOXIL_DIN, AMOXIL_ATC));

            assertThat(resolver.resolve(allergen, "100", null)).isEqualTo(new Identifiers(AMOXIL_DIN, AMOXIL_ATC));
        }

        @ParameterizedTest(name = "\"{0}\" is not \"{1}\"")
        @CsvSource({
                "'APO-AMOXI', 'APO-AMOXI CLAV'",
                "'APO-AMOXI CLAV', 'APO-AMOXI'",
                "'AMOXIL 500MG', 'AMOXIL 250MG'",
                "'AMOXIL 500MG', ''",
                "'', ''",
        })
        @DisplayName("should refuse a search id whose product has another name, however close")
        void shouldTakeNoCodes_whenTheNamesDiffer(String allergen, String listed) {
            drugRef.bySearchId.put("100", new Product(listed, AMOXIL_DIN, AMOXIL_ATC));

            assertThat(resolver.resolve(allergen, "100", null)).isEqualTo(new Identifiers(null, null));
        }

        @Test
        @DisplayName("should refuse a search id whose product has no name")
        void shouldTakeNoCodes_whenTheProductHasNoName() {
            drugRef.bySearchId.put("100", new Product(null, AMOXIL_DIN, AMOXIL_ATC));

            assertThat(resolver.resolve(AMOXIL, "100", null)).isEqualTo(new Identifiers(null, null));
        }

        @ParameterizedTest(name = "id \"{0}\"")
        @ValueSource(strings = {"", " ", "0"})
        @DisplayName("should ask DrugRef nothing without a usable search id")
        void shouldAskNothing_whenThereIsNoUsableSearchId(String searchId) {
            assertThat(resolver.resolve(AMOXIL, searchId, null)).isEqualTo(new Identifiers(null, null));
            assertThat(drugRef.asked).isEmpty();
        }

        @Test
        @DisplayName("should take no codes when the search id is not in DrugRef")
        void shouldTakeNoCodes_whenTheSearchIdIsUnknown() {
            assertThat(resolver.resolve(AMOXIL, "100", null)).isEqualTo(new Identifiers(null, null));
        }

        @Test
        @DisplayName("should take no codes when DrugRef cannot be reached")
        void shouldTakeNoCodes_whenDrugRefIsUnreachable() {
            drugRef.unreachable = true;

            assertThat(resolver.resolve(AMOXIL, "100", null)).isEqualTo(new Identifiers(null, null));
        }

        @Test
        @DisplayName("should save blank codes as absent")
        void shouldTreatBlankCodes_asAbsent() {
            drugRef.bySearchId.put("100", new Product(AMOXIL, " ", ""));

            assertThat(resolver.resolve(AMOXIL, "100", null)).isEqualTo(new Identifiers(null, null));
        }
    }
}
