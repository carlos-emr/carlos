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
package io.github.carlos_emr.carlos.integration.cms.dto;

/**
 * How many times an event may be sent, and how much of the request's time must be left before
 * each attempt starts. An event that receives no acknowledgement is sent again with the same
 * event {@code id} and a new {@code X-Request-Id}; the reserve keeps time for what must follow.
 *
 * <p>The request's first call always runs, whatever the reserve says, so an event that was sent
 * and not acknowledged can always be tried again at least once (CM05.01).</p>
 *
 * @param maxAttempts   int the most attempts, at least one
 * @param firstReserve  int how many whole gateway calls must still fit after the first attempt
 * @param repeatReserve int how many must still fit after a repeat
 * @since 2026-12-08
 */
public record CmsAttempts(int maxAttempts, int firstReserve, int repeatReserve) {

    /** The most attempts any event is given: three in total. */
    public static final int MOST_ATTEMPTS = 3;

    /**
     * A context event before the viewlet opens: three attempts; a new event starts only while two
     * whole calls fit, a repeat while one does.
     */
    public static final CmsAttempts STANDARD = new CmsAttempts(MOST_ATTEMPTS, 1, 0);

    /**
     * A {@code Patient-close} with a search to follow: three attempts, each only while two whole
     * calls fit, so the search always has its turn.
     */
    public static final CmsAttempts BEFORE_SEARCH = new CmsAttempts(MOST_ATTEMPTS, 1, 1);

    /** Requires sensible numbers. */
    public CmsAttempts {
        if (maxAttempts < 1 || maxAttempts > MOST_ATTEMPTS || firstReserve < 0 || repeatReserve < 0) {
            throw new IllegalArgumentException("attempts must be 1 to 3 and reserves not negative");
        }
    }

    /**
     * @param reserve int how many whole calls must still fit after it
     * @return CmsAttempts one attempt and no repeat
     */
    public static CmsAttempts once(int reserve) {
        return new CmsAttempts(1, reserve, reserve);
    }

    /**
     * @param attemptNo int the attempt about to start, counted from one
     * @return int how many whole calls must still fit after it
     */
    public int reserveFor(int attemptNo) {
        return attemptNo <= 1 ? firstReserve : repeatReserve;
    }
}
