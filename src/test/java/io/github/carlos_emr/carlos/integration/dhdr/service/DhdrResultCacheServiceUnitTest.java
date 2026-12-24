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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchOutcome;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSearchResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The result kept for printing: found only by the user and patient it was made for, and only
 * for its time to live.
 *
 * @since 2026-12-08
 */
@Tag("unit")
@Tag("dhdr")
class DhdrResultCacheServiceUnitTest {

    private final AtomicLong nanos = new AtomicLong();
    private final DhdrResultCacheService cache = new DhdrResultCacheService(nanos::get);

    private static DhdrSearchResult result() {
        return new DhdrSearchResult(DhdrSearchOutcome.NO_RECORDS, null, null, null, List.of(), null, false,
                List.of(), null, List.of(), List.of(), List.of(), null, null, false, null, null, null, null,
                Instant.parse("2026-12-08T15:00:00Z"), null);
    }

    @Test
    @DisplayName("should find a result with its token, user and patient")
    void shouldFindResult_forSameUserAndPatient() {
        DhdrSearchResult kept = result();
        String token = cache.put("999998", 42, kept);

        assertThat(token).matches("^[A-Za-z0-9_-]{22}$");
        assertThat(cache.find(token, "999998", 42)).containsSame(kept);
    }

    @Test
    @DisplayName("should not find a result for another user, another patient or a malformed token")
    void shouldRefuseLookup_forAnyoneElse() {
        String token = cache.put("999998", 42, result());

        assertThat(cache.find(token, "999997", 42)).isEmpty();
        assertThat(cache.find(token, "999998", 43)).isEmpty();
        assertThat(cache.find(token + "x", "999998", 42)).isEmpty();
        assertThat(cache.find(null, "999998", 42)).isEmpty();
        assertThat(cache.find(token, null, 42)).isEmpty();
    }

    @Test
    @DisplayName("should forget a result after its time to live")
    void shouldExpireResult_afterTimeToLive() {
        String token = cache.put("999998", 42, result());

        nanos.addAndGet(DhdrResultCacheService.TIME_TO_LIVE.minus(Duration.ofSeconds(1)).toNanos());
        assertThat(cache.find(token, "999998", 42)).isPresent();

        nanos.addAndGet(Duration.ofSeconds(2).toNanos());
        assertThat(cache.find(token, "999998", 42)).isEmpty();
    }

    @Test
    @DisplayName("should give every result its own token")
    void shouldMakeDistinctTokens_forEachResult() {
        assertThat(cache.put("999998", 42, result())).isNotEqualTo(cache.put("999998", 42, result()));
    }
}
