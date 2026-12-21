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
package io.github.carlos_emr.carlos.prevention;

import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("prevention")
class PreventionDoseTextUnitTest {
    static Stream<Arguments> doses() {
        return Stream.of(
                Arguments.of(null, null, null), Arguments.of("", null, ""), Arguments.of(null, "original", null),
                Arguments.of("half\r\nvial", "half\nvial", "half\nvial"),
                Arguments.of("half\r\nvial", "half\rvial", "half\rvial"),
                Arguments.of("half\nvial", "half\r\nvial", "half\r\nvial"),
                Arguments.of("half vial", "half\nvial", "half vial"),
                Arguments.of("", "half\nvial", ""), Arguments.of("0.5 mL", "0.5 mL", "0.5 mL"),
                Arguments.of("changed\r\nvial", "half\nvial", "changed\r\nvial"));
    }

    @ParameterizedTest
    @MethodSource("doses")
    void shouldRetainExactStoredText_onlyForEquivalentSubmittedLineEndings(String submitted, String stored, String expected) {
        assertThat(PreventionDoseText.preserveLineEndings(submitted, stored)).isEqualTo(expected);
    }
}
