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
package io.github.carlos_emr.carlos.integration.dhdr.support;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.ListResourceBundle;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DHDR's own wording lookup: a literal, single-pass placeholder replacement, so neither an
 * apostrophe in a translation nor a placeholder inside a value from DHDR changes what is shown.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrTextUnitTest {

    private static final ResourceBundle BUNDLE = new ListResourceBundle() {
        @Override
        protected Object[][] getContents() {
            return new Object[][] {
                    {"plain", "L'ordonnance"},
                    {"two", "{0} of {1} shown"},
                    {"repeat", "{0} and {0}"},
                    {"high", "value {9}"}
            };
        }
    };

    @Test
    @DisplayName("should keep apostrophes, which MessageFormat would drop")
    void shouldKeepApostrophe_withoutValues() {
        assertThat(DhdrText.get(BUNDLE, "plain")).isEqualTo("L'ordonnance");
        assertThat(DhdrText.get(BUNDLE, "plain", "x")).isEqualTo("L'ordonnance");
    }

    @Test
    @DisplayName("should put each value in its place, once")
    void shouldReplacePlaceholders_inOnePass() {
        assertThat(DhdrText.get(BUNDLE, "two", "3", "10")).isEqualTo("3 of 10 shown");
        assertThat(DhdrText.get(BUNDLE, "two", "{1}", "10")).isEqualTo("{1} of 10 shown");
        assertThat(DhdrText.get(BUNDLE, "repeat", "a")).isEqualTo("a and a");
    }

    @Test
    @DisplayName("should leave a placeholder with no value, and write a null value as nothing")
    void shouldLeavePlaceholder_whenValueMissing() {
        assertThat(DhdrText.get(BUNDLE, "high", "a")).isEqualTo("value {9}");
        assertThat(DhdrText.get(BUNDLE, "two", null, "2")).isEqualTo(" of 2 shown");
    }

    @Test
    @DisplayName("should show the key itself when the bundle lacks it")
    void shouldReturnKey_whenMissing() {
        assertThat(DhdrText.get(BUNDLE, "absent")).isEqualTo("absent");
        assertThat(DhdrText.get(null, "absent", "a")).isEqualTo("absent");
        assertThat(DhdrText.has(BUNDLE, "absent")).isFalse();
        assertThat(DhdrText.has(BUNDLE, "plain")).isTrue();
    }
}
