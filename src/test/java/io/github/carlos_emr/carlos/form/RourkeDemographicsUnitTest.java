/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.RourkeDemographics.BIRTH;
import static io.github.carlos_emr.carlos.form.RourkeDemographics.FSA;
import static io.github.carlos_emr.carlos.form.RourkeDemographics.NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class RourkeDemographicsUnitTest {
    private static final String NEW_NAME = "Example, Sam (Alex)";
    private static final String BIRTH_DAY = "29/02/2020";
    private static final Map<String, String> CHANGES = Map.of(NAME, NEW_NAME, BIRTH, BIRTH_DAY, FSA, "K1A");

    private static Demographic chart() {
        var chart = new Demographic(12, "Sam", "Example");
        chart.setAlias("Alex");
        chart.setPostal("K1A 1A1");
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("29");
        return chart;
    }

    private static Map<String, String> storedBaseline() {
        var stored = new HashMap<String, String>();
        stored.put(NAME, "Original");
        stored.put(BIRTH, null);
        stored.put(FSA, "X9X");
        return stored;
    }

    @Test
    void shouldVerifyAcceptedChanges_whenChartAndRevisionMatch() {
        var stored = storedBaseline();
        var proposed = RourkeDemographics.changes(chart(), stored::get);
        assertThat(proposed).isEqualTo(CHANGES);
        var token = RourkeDemographics.version(12, 4, proposed);
        var verified = RourkeDemographics.verified(12, 4, 4, stored::get, chart(), token);
        assertThat(verified).isEqualTo(CHANGES);
        assertThat(RourkeDemographics.changes(chart(), verified::get)).isEmpty();
    }

    @Test
    void shouldRejectVerifiedChanges_whenChartOrRevisionDiffers() {
        var stored = storedBaseline();
        var token = RourkeDemographics.version(12, 4, CHANGES);

        var changed = chart();
        changed.setDateOfBirth("1");
        assertThatThrownBy(() -> RourkeDemographics.verified(12, 4, 4, stored::get, changed, token))
                .isInstanceOf(StaleFormRevisionException.class);

        var other = chart();
        other.setDemographicNo(22);
        assertThatThrownBy(() -> RourkeDemographics.verified(12, 4, 4, stored::get, other, token))
                .isInstanceOf(StaleFormRevisionException.class);

        assertThatThrownBy(() -> RourkeDemographics.verified(12, 4, 5, stored::get, chart(), token))
                .isInstanceOf(StaleFormRevisionException.class);

        assertThatThrownBy(() -> RourkeDemographics.verified(12, 0, 0, stored::get, chart(), token))
                .isInstanceOf(StaleFormRevisionException.class);

        var wrong = RourkeDemographics.version(12, 3, CHANGES);
        assertThatThrownBy(() -> RourkeDemographics.verified(12, 4, 4, stored::get, chart(), wrong))
                .isInstanceOf(StaleFormRevisionException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "13", "invalid"})
    void shouldIgnoreClearedNameInvalidBirthdayAndShortPostal_whenComputingChanges(String month) {
        var current = chart();
        current.setFirstName(" ");
        current.setPostal("K1A 1 ");
        current.setMonthOfBirth(month);
        assertThat(RourkeDemographics.changes(current, CHANGES::get)).isEmpty();
    }

    @Test
    void shouldFlagOnlySkippedIdentityConflicts_whenOversizedNameCannotUpdate() {
        var current = chart();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isFalse();
        var other = Map.of(NAME, "Original", BIRTH, "01/01/2020");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, CHANGES)).isFalse();
        current.setAlias("x".repeat(61));
        var changes = RourkeDemographics.changes(current, other::get);
        assertThat(changes).containsExactlyInAnyOrderEntriesOf(Map.of(BIRTH, BIRTH_DAY, FSA, "K1A"));
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, changes)).isTrue();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, Map.of(), changes)).isFalse();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setFirstName(" ");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, changes)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "00"})
    void shouldWarnOnIncompleteBirthDate_onlyWhenKnownPartDiffers(String day) {
        var current = chart();
        current.setDateOfBirth(day);
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isFalse();
        current.setMonthOfBirth("03");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setMonthOfBirth("02");
        current.setYearOfBirth("2021");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setYearOfBirth(null);
        current.setDateOfBirth("30");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, Map.of(BIRTH, ""), Map.of())).isFalse();
    }

    @Test
    void shouldNeverRollOverInvalidCivilDatesOrTruncateOversizedNames() {
        var current = chart();
        current.setYearOfBirth("2021");
        current.setAlias("x".repeat(62));
        current.setPostal(null);
        assertThat(RourkeDemographics.changes(current, key -> "historic")).isEmpty();
    }
}
