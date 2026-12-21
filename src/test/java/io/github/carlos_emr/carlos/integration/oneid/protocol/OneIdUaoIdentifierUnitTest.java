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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link OneIdUaoIdentifier}: one organisation written with and without the UPI namespace is the
 * same organisation, and nothing else is.
 *
 * <p>FAKE identifiers only, of the shape the ONE ID specification's samples use.</p>
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("security")
@DisplayName("ONE ID organisation identifier comparison")
class OneIdUaoIdentifierUnitTest {

    private static final String PREFIXED = "2.16.840.1.113883.3.239.9:100000000001";
    private static final String BARE = "100000000001";

    @Test
    @DisplayName("should treat the prefixed and the bare notation of one UPI as the same organisation")
    void shouldTreatBothNotationsAsSame_forOneUpi() {
        assertThat(OneIdUaoIdentifier.same(PREFIXED, BARE)).isTrue();
        assertThat(OneIdUaoIdentifier.same(BARE, PREFIXED)).isTrue();
        assertThat(OneIdUaoIdentifier.same(PREFIXED, PREFIXED)).isTrue();
        assertThat(OneIdUaoIdentifier.same(BARE, BARE)).isTrue();
    }

    @Test
    @DisplayName("should ignore white space around an identifier and after the prefix")
    void shouldIgnoreSurroundingWhiteSpace_whenComparing() {
        assertThat(OneIdUaoIdentifier.same("  " + PREFIXED + " ", BARE)).isTrue();
        assertThat(OneIdUaoIdentifier.canonical(" 2.16.840.1.113883.3.239.9: 100000000001 ")).isEqualTo(BARE);
    }

    @ParameterizedTest(name = "[{index}] {0} is not {1}")
    @CsvSource({
            // another organisation, in either notation
            "2.16.840.1.113883.3.239.9:100000000001, 2.16.840.1.113883.3.239.9:100000000002",
            "2.16.840.1.113883.3.239.9:100000000001, 100000000002",
            // only the UPI namespace is recognised: another namespace is part of the identifier
            "2.16.840.1.113883.3.239.8:100000000001, 100000000001",
            "2.16.840.1.113883.4.347:12345, 12345",
            // a longer number that merely ends with the same digits
            "9100000000001, 100000000001",
            // the namespace without its separator is not the prefix
            "2.16.840.1.113883.3.239.9100000000001, 100000000001",
            // case is significant in the forms that have letters
            "CPSO:12345, cpso:12345",
    })
    @DisplayName("should not treat different identifiers as the same organisation")
    void shouldNotTreatAsSame_forDifferentIdentifiers(String first, String second) {
        assertThat(OneIdUaoIdentifier.same(first, second)).isFalse();
        assertThat(OneIdUaoIdentifier.same(second, first)).isFalse();
    }

    @Test
    @DisplayName("should never treat a missing identifier as the same organisation, not even as another missing one")
    void shouldNotTreatAsSame_whenAnIdentifierIsMissing() {
        assertThat(OneIdUaoIdentifier.same(null, null)).isFalse();
        assertThat(OneIdUaoIdentifier.same(null, BARE)).isFalse();
        assertThat(OneIdUaoIdentifier.same(BARE, null)).isFalse();
        assertThat(OneIdUaoIdentifier.same("", "")).isFalse();
        assertThat(OneIdUaoIdentifier.same("   ", BARE)).isFalse();
        // The prefix with nothing after it names no organisation.
        assertThat(OneIdUaoIdentifier.same("2.16.840.1.113883.3.239.9:", "2.16.840.1.113883.3.239.9:")).isFalse();
    }

    @Test
    @DisplayName("should give the bare UPI as the comparable form and null for nothing")
    void shouldGiveBareUpi_forComparableForm() {
        assertThat(OneIdUaoIdentifier.canonical(PREFIXED)).isEqualTo(BARE);
        assertThat(OneIdUaoIdentifier.canonical(BARE)).isEqualTo(BARE);
        assertThat(OneIdUaoIdentifier.canonical("CPSO:12345")).isEqualTo("CPSO:12345");
        assertThat(OneIdUaoIdentifier.canonical(null)).isNull();
        assertThat(OneIdUaoIdentifier.canonical("  ")).isNull();
        assertThat(OneIdUaoIdentifier.canonical("2.16.840.1.113883.3.239.9:")).isNull();
    }

    @Test
    @DisplayName("should remove the prefix once only")
    void shouldRemovePrefixOnce_whenRepeated() {
        // A doubled prefix is not a notation ONE ID uses; what is left is compared as it stands.
        assertThat(OneIdUaoIdentifier.canonical("2.16.840.1.113883.3.239.9:2.16.840.1.113883.3.239.9:1"))
                .isEqualTo("2.16.840.1.113883.3.239.9:1");
        assertThat(OneIdUaoIdentifier.same("2.16.840.1.113883.3.239.9:2.16.840.1.113883.3.239.9:1", "1")).isFalse();
    }
}
