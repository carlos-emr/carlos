/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.commn.model.enumerator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link DemographicExtKey}.
 *
 * @since 2026-12-18
 */
@DisplayName("DemographicExtKey Unit Tests")
@Tag("unit")
class DemographicExtKeyUnitTest {

    @Test
    void shouldExposeExactlyThreeActiveConstants_whenEnumeratedInAlphabeticalOrder() {
        assertThat(DemographicExtKey.values())
                .containsExactly(
                        DemographicExtKey.MIDWIFE,
                        DemographicExtKey.NURSE,
                        DemographicExtKey.RESIDENT);
    }

    @ParameterizedTest
    @CsvSource({
        "MIDWIFE, midwife",
        "NURSE, nurse",
        "RESIDENT, resident"
    })
    void shouldReturnCanonicalDatabaseKey_forEachActiveConstant(String name, String expectedKey) {
        assertThat(DemographicExtKey.valueOf(name).getKey()).isEqualTo(expectedKey);
    }
}
