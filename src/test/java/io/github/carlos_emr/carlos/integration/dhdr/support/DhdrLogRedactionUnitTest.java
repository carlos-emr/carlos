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

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cleaning applied to text a provincial service returns before it is stored in a log row.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrLogRedactionUnitTest {

    @Test
    @DisplayName("should remove digit runs of six or more, with or without spaces or hyphens")
    void shouldRemoveLongDigitRuns_inMessages() {
        assertThat(DhdrLogRedaction.message("card 9999999999 for 1234-567-890 and 99 999 999 99", 512))
                .isEqualTo("card [removed] for [removed] and [removed]");
        assertThat(DhdrLogRedaction.message("code 12345 kept", 512)).isEqualTo("code 12345 kept");
    }

    @Test
    @DisplayName("should remove a digit run of any length without overflowing the stack")
    void shouldRemoveDigitRun_whenItIsVeryLong() {
        // A greedy group repetition recurses once per digit in Java's matcher; a run of about
        // 2,000 digits was enough to overflow a 1 MB thread stack.
        String run = "1 2-3".repeat(200_000);

        assertThat(DhdrLogRedaction.message("before " + run + " after", 512)).isEqualTo("before [removed] after");
    }

    @Test
    @DisplayName("should replace control characters, drop blank text and cut to length")
    void shouldCleanMessages_forStorage() {
        assertThat(DhdrLogRedaction.message("a\r\nb\tc", 512)).isEqualTo("a b c");
        assertThat(DhdrLogRedaction.message(" \n ", 512)).isNull();
        assertThat(DhdrLogRedaction.message(null, 512)).isNull();
        assertThat(DhdrLogRedaction.message("abcdef", 3)).isEqualTo("abc");
    }

    @Test
    @DisplayName("should keep an identifier's digits and never split a surrogate pair")
    void shouldKeepIdentifiers_exceptForLength() {
        assertThat(DhdrLogRedaction.identifier("tx-1234567890", 64)).isEqualTo("tx-1234567890");
        assertThat(DhdrLogRedaction.identifier("ab\uD83D\uDE00", 3)).isEqualTo("ab");
        assertThat(DhdrLogRedaction.identifier("", 64)).isNull();
        assertThat(DhdrLogRedaction.identifier("abc", 0)).isEmpty();
    }
}
