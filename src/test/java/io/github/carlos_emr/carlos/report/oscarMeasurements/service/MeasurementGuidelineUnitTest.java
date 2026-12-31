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

package io.github.carlos_emr.carlos.report.oscarMeasurements.service;

import java.math.BigDecimal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins how the CDM "patients met guideline" and "abnormal range" reports judge non-numeric
 * readings: yes/no guidelines behave as before, and categorical guidelines such as the Asthma
 * Action Plan's Provided/Revised/Reviewed (issue #3893) match on the recorded value.
 *
 * @since 2026-09-24
 */
@Tag("unit")
@Tag("fast")
@Tag("measurement")
class MeasurementGuidelineUnitTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "NaN", "Infinity", "not a number", "120/80"})
    void shouldReadNoNumber_fromAnotherText(String text) {
        assertThat(MeasurementGuideline.number(text)).isNull();
    }

    @Test
    void shouldReadANumber_withBlanksAroundIt() {
        assertThat(MeasurementGuideline.number(" 7.50 ")).isEqualTo(new BigDecimal("7.50"));
    }

    @ParameterizedTest
    @CsvSource({"150/95, true, false", "140/90, true, true", "120/80, false, true", "150/80, false, false",
            "130/95, false, false", "150, false, false"})
    void shouldCompareBothNumbers_ofABloodPressure(String reading, boolean above, boolean below) {
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", ">")).isEqualTo(above);
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", "<")).isEqualTo(below);
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140", ">")).isFalse();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "/", "120/", "/80", "120/80/60", "high/low", "120/80 left arm", "N/A"})
    void shouldMeetNothing_forABloodPressureThatIsUnreadable(String reading) {
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", ">")).isFalse();
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", "<")).isFalse();
    }

    /** Charts are imported with decimals, and some programs put blanks around the stroke. */
    @ParameterizedTest
    @ValueSource(strings = {"120.0/80.0", "120 / 80", " 139.9/89.5 "})
    void shouldReadABloodPressure_withDecimalsOrBlanks(String reading) {
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", "<")).isTrue();
        assertThat(MeasurementGuideline.isBloodPressureMet(reading, "140/90", ">")).isFalse();
    }

    @Test
    @DisplayName("should keep the yes/no matching for legacy Yes/No readings")
    void shouldMatchYesNoReadings_forYesNoGuideline() {
        assertThat(MeasurementGuideline.isAnswerMet("Yes", "Yes")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("Y", "yes")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("No", "Yes")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("No", "NO")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("Yes", "N")).isFalse();
    }

    @Test
    @DisplayName("should count a Provided/Revised/Reviewed reading that equals the guideline")
    void shouldMatchCategoricalReading_forProvidedGuideline() {
        assertThat(MeasurementGuideline.isAnswerMet("Provided", "Provided")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet(" Reviewed ", "Reviewed")).isTrue();
    }

    @Test
    @DisplayName("should not count a categorical reading with another value, a legacy Yes, or no value")
    void shouldRejectOtherReadings_forCategoricalGuideline() {
        assertThat(MeasurementGuideline.isAnswerMet("Revised", "Provided")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("Yes", "Provided")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet(null, "Provided")).isFalse();
    }

    @Test
    @DisplayName("should match a legacy NA or NotApplicable reading for either not-applicable guideline")
    void shouldMatchNotApplicableSpellings_forNotApplicableGuideline() {
        // Both spellings come from the seeded Yes/No/NA rule (YES|yes|Yes|Y|NO|no|No|N|NotApplicable|NA).
        assertThat(MeasurementGuideline.isAnswerMet("NA", "NA")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("NotApplicable", "NA")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("NA", "NotApplicable")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet(" NotApplicable ", "NotApplicable")).isTrue();
        assertThat(MeasurementGuideline.isAnswerMet("Yes", "NA")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("No", "NotApplicable")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet(null, "NA")).isFalse();
        // A legacy NA reading never satisfies a Provided/Revised/Reviewed guideline.
        assertThat(MeasurementGuideline.isAnswerMet("NA", "Provided")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("NotApplicable", "Reviewed")).isFalse();
    }

    @Test
    @DisplayName("should not count blank readings as meeting a blank guideline")
    void shouldRejectBlankReadings_forBlankGuideline() {
        assertThat(MeasurementGuideline.isAnswerMet("", "")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("  ", " ")).isFalse();
        assertThat(MeasurementGuideline.isAnswerMet("Provided", "")).isFalse();
    }
}
