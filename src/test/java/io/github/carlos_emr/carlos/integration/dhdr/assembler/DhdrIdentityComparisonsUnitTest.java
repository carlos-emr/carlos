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
package io.github.carlos_emr.carlos.integration.dhdr.assembler;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrPatientIdentity;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison;
import io.github.carlos_emr.carlos.integration.dhdr.viewmodel.DhdrIdentityComparison.State;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The patient as CARLOS and DHDR each know them (DHDR03.02): what counts as the same, what is
 * flagged, and that nothing is compared before a search. Every patient is synthetic.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrIdentityComparisonsUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    private static final ResourceBundle BUNDLE = new ListResourceBundle() {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                    {"dhdr.history.label.gender.female", "Female"},
                    {"dhdr.history.label.gender.male", "Male"}
            };
        }
    };

    private static DhdrPatientIdentity emr() {
        return new DhdrPatientIdentity(List.of("Ann"), "FAKE-Patient", "9876543225", "female", LocalDate.of(1980, 6, 15));
    }

    private static State state(DhdrIdentityComparison comparison, String name) {
        return comparison.items().stream().filter(item -> item.name().equals(name)).findFirst().orElseThrow().state();
    }

    @Test
    @DisplayName("should mark DHDR's side missing when the search listed events but DHDR returned no patient")
    void shouldMarkMissing_whenEventsCameWithoutPatient() {
        DhdrIdentityComparison comparison = DhdrIdentityComparisons.compare(emr(), null, true, BUNDLE, TODAY);

        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::state).containsOnly(State.MISSING);
        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::dhdr).containsOnly("");
        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::emr).contains("Ann", "FAKE-Patient");
        assertThat(comparison.dhdrAge()).isEmpty();
    }

    @Test
    @DisplayName("should mark every item not searched before a search, and still give the CARLOS age")
    void shouldMarkNotSearched_beforeSearch() {
        DhdrIdentityComparison comparison = DhdrIdentityComparisons.compare(emr(), null, BUNDLE, TODAY);

        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::state).containsOnly(State.NOT_SEARCHED);
        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::name)
                .containsExactly("FIRST_NAME", "LAST_NAME", "HEALTH_CARD_NUMBER", "GENDER", "BIRTH_DATE");
        assertThat(comparison.emrAge()).isEqualTo("46");
        assertThat(comparison.dhdrAge()).isEmpty();
        assertThat(comparison.hasDifference()).isFalse();
    }

    @Test
    @DisplayName("should match names ignoring case and spaces, the card without its version code, and the gender")
    void shouldMatch_forSamePatient() {
        DhdrPatientIdentity dhdr = new DhdrPatientIdentity(List.of(" ann ", "Marie"), "fake-patient",
                "9876543225AB", "FEMALE", LocalDate.of(1980, 6, 15));

        DhdrIdentityComparison comparison = DhdrIdentityComparisons.compare(emr(), dhdr, BUNDLE, TODAY);

        assertThat(comparison.items()).extracting(DhdrIdentityComparison.Item::state).containsOnly(State.MATCH);
        assertThat(comparison.items().get(3).emr()).isEqualTo("Female");
        assertThat(comparison.hasDifference()).isFalse();
    }

    @Test
    @DisplayName("should match a first name given as all the given names joined")
    void shouldMatchFirstName_whenJoinedGivenNames() {
        DhdrPatientIdentity emr = new DhdrPatientIdentity(List.of("Ann Marie"), "FAKE-Patient", "9876543225", "female",
                LocalDate.of(1980, 6, 15));
        DhdrPatientIdentity dhdr = new DhdrPatientIdentity(List.of("Ann", "Marie"), "FAKE-Patient", "9876543225",
                "female", LocalDate.of(1980, 6, 15));

        assertThat(state(DhdrIdentityComparisons.compare(emr, dhdr, BUNDLE, TODAY), "FIRST_NAME")).isEqualTo(State.MATCH);
    }

    @Test
    @DisplayName("should flag a different value as a mismatch and a value missing on one side as missing")
    void shouldFlagDifferences_forOtherPatient() {
        DhdrPatientIdentity dhdr = new DhdrPatientIdentity(List.of("Bea"), "FAKE-Other", "1234567897", "male", null);

        DhdrIdentityComparison comparison = DhdrIdentityComparisons.compare(emr(), dhdr, BUNDLE, TODAY);

        assertThat(state(comparison, "FIRST_NAME")).isEqualTo(State.MISMATCH);
        assertThat(state(comparison, "LAST_NAME")).isEqualTo(State.MISMATCH);
        assertThat(state(comparison, "HEALTH_CARD_NUMBER")).isEqualTo(State.MISMATCH);
        assertThat(state(comparison, "GENDER")).isEqualTo(State.MISMATCH);
        assertThat(state(comparison, "BIRTH_DATE")).isEqualTo(State.MISSING);
        assertThat(comparison.hasDifference()).isTrue();
    }

    @Test
    @DisplayName("should show a gender code it has no words for as it came")
    void shouldShowCode_whenGenderUnknownToBundle() {
        assertThat(DhdrIdentityComparisons.genderText("unknown", BUNDLE)).isEqualTo("unknown");
        assertThat(DhdrIdentityComparisons.genderText(" ", BUNDLE)).isEmpty();
        assertThat(DhdrIdentityComparisons.genderText("MALE", BUNDLE)).isEqualTo("Male");
    }
}
