/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("COR-194: units that a measuring instruction names")
class MeasurementUnitsTest {
    /** The first ones are delivered with CARLOS, the others are what clinics write. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "none", textBlock = """
            kg     | in kg                                    | none
            cm     | in cm                                    | none
            cm     | in cm (nnn) Range:30-70 Interval:2mo.    | none
            cm     | Waist Circum in cm                       | none
            °C     | C(for Celsius)                           | none
            mmol/L | in mmol/L (nn.n) Range:1.5-30.0          | none
            %      | percent Range 20-50                      | none
            kg     | in lbs                                   | lbs
            kg     | In LBS.                                  | LBS
            kg     | Pounds and ounces                        | Pounds/ounces
            kg     | stone                                    | stone
            kg     | weight(lb)                               | lb
            kg     | g                                        | g
            kg     | grams                                    | grams
            g      | in kg                                    | kg
            kg     | kilograms                                | none
            cm     | in inches                                | inches
            cm     | feet, inches                             | feet/inches
            cm     | height in                                | in
            cm     | in (nn)                                  | in
            cm     | metres                                   | metres
            cm     | in mm                                    | mm
            °C     | in F                                     | F
            mmol/L | mg/dL                                    | mg/dL
            umol/L | in mmol/L                                | mmol/L
            umol/L | in µmol/L                                | none
            kg     | in kg or lbs                             | kg/lbs
            """)
    void shouldNameAnotherUnit_ofTheSameQuantity(String question, String instruction, String other) {
        assertThat(MeasurementUnits.other(question, instruction)).isEqualTo(other);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sitting position", "fraction or integer", "since last visit", "integer Range 1-7", "nnn.n", "standing, without shoes", "Range:0-300", "at 1st visit",
            "at 2 cm above navel", "background", "in clinic", "installed"})
    void shouldNameNothing_whenTheInstructionHasNoOtherUnitForAWeight(String instruction) {
        assertThat(MeasurementUnits.other("kg", instruction)).isNull();
    }

    @Test
    void shouldKnowUnits_andNoOtherWords() {
        assertThat(new String[] {"kg", "KG", "lbs", "cm", "inches", "°C", "mmol/L", "%"}).allMatch(MeasurementUnits::isKnown);
        assertThat(new String[] {"in kg", "sitting position", "bpm", "any", " "}).noneMatch(MeasurementUnits::isKnown);
    }
}
