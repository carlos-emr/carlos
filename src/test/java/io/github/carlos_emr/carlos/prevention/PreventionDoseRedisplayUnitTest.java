/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.prevention;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Objects;
import java.util.stream.Stream;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import io.github.carlos_emr.carlos.prevention.web.AddPreventionViewModelAssembler;

/** Exercises AddPreventionViewModelAssembler.resolveDose for initial edits and refused-submission redisplays. */
@Tag("unit")
@Tag("prevention")
class PreventionDoseRedisplayUnitTest {

    static Stream<Arguments> doses() {
        return Stream.of(
                Arguments.of("1 mL", "2.75", "vial", true, "2.75", "vial"),
                Arguments.of("1 mL", "", "", true, "", ""),
                Arguments.of("2 mg", "0", "mg", true, "0", "mg"),
                Arguments.of("0.5", null, null, true, "0.5", ""),
                Arguments.of("1 mL", null, null, true, "1", "mL"),
                Arguments.of("0.5 mL", null, null, true, "0.5", "mL"),
                Arguments.of(".5 mL", null, null, true, ".5", "mL"),
                Arguments.of("half a vial", null, null, true, "half a vial", ""),
                Arguments.of("FAKE & \"dose\"", null, null, true, "FAKE & \"dose\"", ""),
                Arguments.of(null, null, null, false, "", "mL"),
                Arguments.of(null, "0.5", "VIAL", false, "0.5", "vial"));
    }

    @ParameterizedTest
    @MethodSource("doses")
    void shouldKeepSubmittedValues_onRedisplayAndStoredValues_onInitialEdit(
            String stored, String submitted, String unit, boolean existing, String expectedDose, String expectedUnit) {
        AddPreventionViewModelAssembler.DoseSelection selection = AddPreventionViewModelAssembler.resolveDose(
                stored,
                Objects.toString(submitted, ""),
                Objects.toString(unit, ""),
                submitted != null,
                existing);
        assertThat(selection.dose()).isEqualTo(expectedDose);
        assertThat(selection.unit()).isEqualTo(expectedUnit);
    }
}
