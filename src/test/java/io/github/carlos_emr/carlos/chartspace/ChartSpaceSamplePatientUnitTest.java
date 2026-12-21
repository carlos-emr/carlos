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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.chartspace.ChartSpaceSamplePatient.Sample;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link ChartSpaceSamplePatient}: made-up patients, marked FAKE, with a value for
 * every patient detail the header can place (but those a new chart leaves unrecorded).
 */
@Tag("unit")
@DisplayName("ChartSpaceSamplePatient")
class ChartSpaceSamplePatientUnitTest {

    private static final Set<String> PATIENT_ITEMS = Arrays.stream(ChartSpaceHeaderItem.values())
            .filter(item -> item.kind() == ChartSpaceHeaderItem.Kind.PATIENT)
            .map(ChartSpaceHeaderItem::id).collect(Collectors.toSet());

    @ParameterizedTest
    @EnumSource(Sample.class)
    @DisplayName("should make a patient that is marked FAKE and never saved")
    void shouldMakeFakePatient_forEverySample(Sample sample) {
        assertThat(ChartSpaceSamplePatient.patient(sample).getDemographicNo()).as("never saved").isNull();
        assertThat(ChartSpaceSamplePatient.patient(sample).getFullName()).contains("FAKE-");
        assertThat(ChartSpaceSamplePatient.headerValues(sample, Locale.CANADA).values())
                .allSatisfy(value -> assertThat(value.href()).as("no value links anywhere").isEmpty());
    }

    @Test
    @DisplayName("should give the long-standing chart a value for every patient detail, none a link")
    void shouldFillEveryPatientItem_forLots() {
        Map<String, ChartSpaceHeaderViewModelAssembler.Value> values = ChartSpaceSamplePatient.headerValues(Sample.LOTS, Locale.CANADA);

        assertThat(values.keySet()).containsExactlyInAnyOrderElementsOf(PATIENT_ITEMS);
        assertThat(values.get("name").text()).isEqualTo("FAKE-Record, FAKE-Busy");
        assertThat(values.get("dob").text()).isEqualTo("1948-04-12");
        assertThat(values.get("email").text()).endsWith(".invalid");
    }

    @Test
    @DisplayName("should record only the name, age, date of birth and sex of a new chart")
    void shouldRecordBasicsOnly_forNone() {
        assertThat(ChartSpaceSamplePatient.headerValues(Sample.NONE, Locale.CANADA))
                .containsOnlyKeys("name", "age", "dob", "sex");
    }

    @Test
    @DisplayName("should know the samples by the ids the page uses, and nothing else")
    void shouldFindSample_byId() {
        assertThat(Sample.fromId("none")).contains(Sample.NONE);
        assertThat(Sample.fromId("lots")).contains(Sample.LOTS);
        assertThat(Sample.fromId("LOTS")).isEmpty();
        assertThat(Sample.fromId(null)).isEmpty();
    }
}
