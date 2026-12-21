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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the text of every {@link SigClarification}: the prescription card shows these messages, and
 * they were the {@code SigVocabulary.CLARIFY_*} constants before the enum, so a change to one is a
 * change a prescriber sees and must be made on purpose.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@Tag("prescription")
@DisplayName("SigClarification messages")
class SigClarificationUnitTest {

    static Stream<Arguments> messages() {
        return Stream.of(
                Arguments.of(SigClarification.OD,
                        "OD can mean right eye or once daily. Write the intended site and frequency before calculating the quantity."),
                Arguments.of(SigClarification.SEPARATE_EYES,
                        "Enter separate directions for different doses or sites. For equal eye doses, write the number of drops per eye."),
                Arguments.of(SigClarification.ALLOCATION,
                        "Check that the total drop count equals the sum of the doses for both eyes."),
                Arguments.of(SigClarification.FREQUENCY,
                        "Write one supported administration frequency for each dosing step."),
                Arguments.of(SigClarification.TAPER,
                        "Write the dose, frequency and duration for every dosing step before calculating the quantity."),
                Arguments.of(SigClarification.COURSE,
                        "Check that the total drop count agrees with the dose and course duration."),
                Arguments.of(SigClarification.DISPENSING,
                        "Check the written dispensing quantity against the dose and course duration."),
                Arguments.of(SigClarification.REVERSED_BOUNDS,
                        "The entered maximum dose is below the minimum. Review the written range."));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("messages")
    void shouldKeepTheMessageAsWritten_forEachClarification(SigClarification clarification, String expected) {
        assertThat(clarification.message()).isEqualTo(expected);
    }

    @Test
    void shouldPinEveryConstant_forTheWholeEnum() {
        assertThat(messages().map(arguments -> arguments.get()[0]))
                .containsExactlyInAnyOrder((Object[]) SigClarification.values());
    }
}
