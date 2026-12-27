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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.contract.MeasurementUnits;
import java.util.List;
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
            cm     | Height (in)                              | in
            cm     | Height [in]                              | in
            cm     | Height (in.)                             | in
            cm     | in (nn)                                  | in
            cm     | metres                                   | metres
            cm     | in mm                                    | mm
            °C     | in F                                     | F
            mmol/L | mg/dL                                    | mg/dL
            mmol/L | mg / dL                                  | mg / dL
            mmol/L | mmol / L                                 | none
            umol/L | in mmol/L                                | mmol/L
            umol/L | in µmol/L                                | none
            kg     | in kg or lbs                             | kg/lbs
            kg     | kg/lbs                                   | kg/lbs
            kg     | kg / lbs                                 | kg/lbs
            cm     | cm/in                                    | cm/in
            cm     | Height (in/cm)                           | in/cm
            cm     | Height (in / cm)                         | in/cm
            cm     | Height (cm / in)                         | cm/in
            cm     | Height in cm                             | none
            cm     | in/hour                                  | none
            °C     | C/F                                      | C/F
            °C     | °C / °F                                  | °C/°F
            mmol/L | mEq/L                                    | mEq/L
            mmol/L | ug/dL                                    | ug/dL
            mmol/L | mcg/L                                    | mcg/L
            ug/L   | mcg/L                                    | none
            mg/mmol | in g/mmol                               | g/mmol
            mg/mmol | in ug/mmol                              | ug/mmol
            mg/mmol | in mcg/mmol                             | mcg/mmol
            mg/mmol | in mg/g                                 | mg/g
            mg/mmol | in mg / mmol                            | none
            mL/min/1.73m2 | in mL/min/1.73 m²                 | none
            """)
    void shouldNameAnotherUnit_ofTheSameQuantity(String question, String instruction, String other) {
        assertThat(MeasurementUnits.other(question, instruction)).isEqualTo(other);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "sitting position", "fraction or integer", "since last visit", "integer Range 1-7", "nnn.n", "standing, without shoes", "Range:0-300", "at 1st visit",
            "at 2 cm above navel", "background", "in clinic", "installed", "mg/24h", "mg / 24h", "in mg/mmol", "in mg/g", "in mg/dL"})
    void shouldNameNothing_whenTheInstructionHasNoOtherUnitForAWeight(String instruction) {
        assertThat(MeasurementUnits.other("kg", instruction)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"mm/h Range under 20", "mm / h", "in mL/min/1.73 m2", "in mL/min/1.73m2", "kg/m2"})
    void shouldNameNothing_whenSlashAdjacentTokenIsNotSameQuantityForLength(String instruction) {
        assertThat(MeasurementUnits.other("cm", instruction)).isNull();
    }

    /** What a laboratory sends is a unit alone, so it can be compared with one of any quantity. */
    @ParameterizedTest
    @CsvSource({"mmol/L, mg/dL, true", "mmol/L, mg / dL, true", "mmol/L, MMOL/L, false", "mmol/L, mmol / L, false", "mmol/L, mEq/L, true", "mmol/L, ug/dL, true",
            "ug/L, mcg/L, false", "ug/L, mcg/dL, true", "umol/L, mg / dL, true", "kg, mmol/L, true", "mmol/L, IU/L, false", "IU/L, mmol/L, false",
            "mg/mmol, g/mmol, true", "mg/mmol, mg/g, true", "mg/mmol, ug/mmol, true", "mg/mmol, MG / MMOL, false",
            "mL/min/1.73m2, mL/min/1.73 m², false", "mL/min/1.73m2, mmol/L, true"})
    void shouldTellTwoUnitsApart_onlyWhenItKnowsBoth(String question, String laboratory, boolean isOther) {
        assertThat(MeasurementUnits.isOther(question, laboratory)).isEqualTo(isOther);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "none", value = {"in mmol/L (nn.n) Range:1.5-30.0, mmol/L", "in mmol / L (nn.n) Range:1.5-30.0, mmol / L", "in mg / dL, mg / dL",
            "in cm (nnn) Range:40-500 Interval:3mo., cm", "Height (in), in", "Height [in], in", "in kg, kg", "C(for Celsius), C", "percent Range 20-50, percent",
            "at 2 cm above navel, cm", "in kg or lbs, none", "in mg/mmol, mg/mmol", "in mg / mmol, mg / mmol", "in g/mmol, g/mmol", "in ug/mmol, ug/mmol",
            "in mcg/mmol, mcg/mmol", "in mg/g, mg/g", "in mL/min/1.73m2, mL/min/1.73m2", "in mL/min/1.73 m2, mL/min/1.73 m2",
            "mg/24h (nnn.n) Range:0-500, none", "mg / 24h (nnn.n) Range:0-500, none",
            "(n.nn) Range:0.04-0.20 Target:<0.07 Interval:3-6mo., none", "INR Blood Work, none",
            "monitor every 1-3 year, none", "fL Range 82-98, none", "mm/h Range under 20, none", "any, none", "unitless, none", "'', none"})
    void shouldFindTheUnitOfAnInstruction_whenItNamesOne(String instruction, String unit) {
        assertThat(MeasurementUnits.named(instruction)).isEqualTo(unit == null ? "" : unit);
    }

    @Test
    void shouldKnowUnits_andNoOtherWords() {
        for (String unit : List.of("kg", "KG", "lbs", "cm", "inches", "in", "°C", "mmol/L", "mmol / L", "mg / dL", "%",
                "mg/mmol", "g/mmol", "ug/mmol", "µg/mmol", "mcg/mmol", "mg/g", "mL/min/1.73m2", "mL/min/1.73 m2", "mL/min/1.73m²")) {
            assertThat(MeasurementUnits.isKnown(unit)).as(unit).isTrue();
        }
        for (String nonUnit : List.of("in kg", "sitting position", "bpm", "any", " ", "mL/min/1.73m20")) {
            assertThat(MeasurementUnits.isKnown(nonUnit)).as(nonUnit).isFalse();
        }
    }
}
