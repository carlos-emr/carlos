/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for {@link ChartSpaceBlockResolver}: block ids are checked once, at startup, and only
 * an exact registered id finds a loader.
 *
 * @since 2026-11-30
 */
@Tag("unit")
@DisplayName("ChartSpaceBlockResolver")
class ChartSpaceBlockResolverUnitTest {

    private static ChartSpaceBlockLoader block(String id) {
        return new ChartSpaceBlockLoader() {
            @Override
            public String blockId() {
                return id;
            }

            @Override
            public ChartSpaceBlockData load(LoggedInInfo info, int demographicNo) {
                return () -> BlockStatus.EMPTY;
            }
        };
    }

    @Test
    @DisplayName("should find each registered block by its exact id, in registration order")
    void shouldFindRegisteredBlock_byExactId() {
        ChartSpaceBlockLoader allergies = block("allergies");
        ChartSpaceBlockLoader medications = block("medications");
        ChartSpaceBlockResolver resolver = new ChartSpaceBlockResolver(List.of(allergies, medications));

        assertThat(resolver.find("allergies")).containsSame(allergies);
        assertThat(resolver.find("medications")).containsSame(medications);
        assertThat(resolver.blockIds()).containsExactly("allergies", "medications");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Allergies", "allergies ", "unknown", "../allergies"})
    @DisplayName("should find nothing for a missing, unknown or differently spelled id")
    void shouldFindNothing_forUnknownId(String id) {
        ChartSpaceBlockResolver resolver = new ChartSpaceBlockResolver(List.of(block("allergies")));

        assertThat(resolver.find(id)).isEmpty();
    }

    @Test
    @DisplayName("should refuse to start with two blocks claiming the same id")
    void shouldRefuseToStart_withDuplicateIds() {
        assertThatThrownBy(() -> new ChartSpaceBlockResolver(List.of(block("allergies"), block("allergies"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("allergies");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"Allergies", "allergy-list", "a b", "1abc", "x\"<"})
    @DisplayName("should refuse to start with an id that is not lower camel case ASCII")
    void shouldRefuseToStart_withMalformedId(String id) {
        assertThatThrownBy(() -> new ChartSpaceBlockResolver(List.of(block(id))))
                .isInstanceOf(IllegalStateException.class);
    }
}
