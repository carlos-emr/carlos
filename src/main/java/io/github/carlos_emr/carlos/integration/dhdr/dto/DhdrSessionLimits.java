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

import java.time.Instant;

/**
 * The time limits of the viewlet window (plan section 6.4): how long the page waits for the
 * frame to load, and when the user's CARLOS session will end while the viewlet is open, so the
 * window can say so from the start.
 *
 * @param idleSeconds int the shortest inactivity limit that applies to the session, in seconds;
 *                    the page counts it from its own last request that was the user's
 * @param fixedEndAt  Instant the end no activity moves, for a session opened with ONE ID, or
 *                    {@code null} for any other session
 * @param loadSeconds int how long the page waits for each load of the frame: the gateway timeout
 *                    period (VF05.01), the ONE ID profile's gateway read timeout
 * @since 2026-12-08
 */
public record DhdrSessionLimits(int idleSeconds, Instant fixedEndAt, int loadSeconds) {

    /** Requires positive limits. */
    public DhdrSessionLimits {
        if (idleSeconds <= 0) {
            throw new IllegalArgumentException("an inactivity limit is positive");
        }
        if (loadSeconds <= 0) {
            throw new IllegalArgumentException("a load limit is positive");
        }
    }
}
