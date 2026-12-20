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
package io.github.carlos_emr.carlos.integration.dhdr.dto;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * The time one HTTP request to CARLOS may spend on gateway calls. A request's first call always
 * runs; a later one starts only while the time left still covers the whole calls it needs, so no
 * request starts a call it could not finish before the web server's own limit.
 *
 * @param endsAt Instant when the budget runs out
 * @since 2026-12-08
 */
public record DhdrTimeBudget(Instant endsAt) {

    /** What every request has: 240 seconds, under the packaged web server's 300. */
    public static final Duration REQUEST_BUDGET = Duration.ofSeconds(240);

    /** Requires the end. */
    public DhdrTimeBudget {
        Objects.requireNonNull(endsAt, "endsAt");
    }

    /**
     * @param requestStartedAt Instant when CARLOS began handling the request
     * @return DhdrTimeBudget the request's budget
     */
    public static DhdrTimeBudget startingAt(Instant requestStartedAt) {
        return new DhdrTimeBudget(requestStartedAt.plus(REQUEST_BUDGET));
    }

    /**
     * @param now       Instant the current time
     * @param wholeCall Duration the longest one gateway call can take
     * @param calls     int how many whole calls must still fit
     * @return boolean whether the time left covers that many calls
     */
    public boolean covers(Instant now, Duration wholeCall, int calls) {
        return !now.plus(wholeCall.multipliedBy(calls)).isAfter(endsAt);
    }

    /**
     * @param other Instant another limit
     * @return Instant the earlier of this budget's end and the other limit
     */
    public Instant earlierOf(Instant other) {
        return other.isBefore(endsAt) ? other : endsAt;
    }
}
