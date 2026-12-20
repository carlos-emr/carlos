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
package io.github.carlos_emr.carlos.form.structured.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.time.Month;
import java.util.ConcurrentModificationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@Tag("form")
class NativeOpeningDateUnitTest {
    private static final String DIGEST = "c0".repeat(32);
    private static final LocalDate DAY = LocalDate.of(2024, Month.FEBRUARY, 29);

    @Test
    void comparesTheWholeSnapshotIncludingTheDayWhenPresent() {
        String ticket = NativeOpeningDate.bind(DAY, DIGEST);
        assertThat(NativeOpeningDate.from(ticket)).contains(DAY);
        assertThat(NativeOpeningDate.matches(ticket, ticket)).isTrue();
        assertThat(NativeOpeningDate.matches(ticket, NativeOpeningDate.bind(DAY.plusDays(1), DIGEST))).isFalse();
        assertThat(NativeOpeningDate.from(DIGEST)).isEmpty();
        assertThat(NativeOpeningDate.matches(DIGEST, ticket)).isTrue();
        assertThat(NativeOpeningDate.matches("a".repeat(64), ticket)).isFalse();
        assertThat(NativeOpeningDate.matches(ticket, DIGEST)).isFalse();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid", "2025-02-29:", "0000-09-01:", "2025/01/01:", "2025-02-01-", "2024-02-29:0"})
    void refusesMalformedServerTickets(String prefix) {
        String value = prefix == null || prefix.isEmpty() ? prefix : prefix + DIGEST;
        assertThatThrownBy(() -> NativeOpeningDate.from(value))
                .isInstanceOf(ConcurrentModificationException.class).hasMessageNotContaining(DIGEST);
    }

    @Test
    void rejectsInvalidDatesAndNonstandardDigestsAtIssue() {
        var unsupported = LocalDate.of(10000, Month.JANUARY, 1);
        assertThatThrownBy(() -> NativeOpeningDate.bind(unsupported, DIGEST))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> NativeOpeningDate.bind(DAY, "invalid"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
