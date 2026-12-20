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
package io.github.carlos_emr.carlos.integration.oneid.dto;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * What a provincial service call needs from the user's live ONE ID grant, read once at the start
 * of a user action: which grant it is, the organisation its token was issued for, the launch
 * parameters, when the token expires and until when the grant can be used at all.
 *
 * <p>The grant id is what a caller passes to the gateway's {@code requireGrantId} option, so
 * every call of one action goes out under the grant these values were read from. The
 * organisation is the one the token itself names; the gateway refuses a grant whose token names
 * another, so a caller may put this value in a provincial message or audit row without checking
 * it again.</p>
 *
 * @param grantId              long the browser grant's id
 * @param uaoUpi               String the organisation the grant's token was issued for
 * @param uaoName              String that organisation's display name, or {@code null}
 * @param parameters           OneIdLaunchParameters toolbar, inheritance identifier and designations;
 *                             {@link OneIdLaunchParameters#EMPTY} when the grant stored none
 * @param accessTokenExpiresAt Instant when the grant's access token expires
 * @param usableUntil          Instant the earliest of the token's expiry and the grant's idle,
 *                             absolute and broker limits, as they stood when the grant was read.
 *                             The gateway refuses the grant from this moment unless a limit has
 *                             moved since; a caller that shows the user how long is left, or
 *                             checks that enough time is left, uses this value and not the
 *                             token's expiry alone
 * @since 2026-12-08
 */
public record OneIdLaunchContext(
        long grantId,
        String uaoUpi,
        String uaoName,
        OneIdLaunchParameters parameters,
        Instant accessTokenExpiresAt,
        Instant usableUntil) {

    /** Requires the organisation, the parameters and both times. */
    public OneIdLaunchContext {
        Objects.requireNonNull(uaoUpi, "uaoUpi");
        Objects.requireNonNull(parameters, "parameters");
        Objects.requireNonNull(accessTokenExpiresAt, "accessTokenExpiresAt");
        Objects.requireNonNull(usableUntil, "usableUntil");
    }

    /**
     * @param now Instant the current time
     * @return Duration how long the access token still has, never negative
     */
    public Duration remainingTokenLife(Instant now) {
        Duration remaining = Duration.between(now, accessTokenExpiresAt);
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }

    /**
     * @param now Instant the current time
     * @return Duration how long the grant can still be used, never negative
     */
    public Duration remainingUsableLife(Instant now) {
        Duration remaining = Duration.between(now, usableUntil);
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }

    @Override
    public String toString() {
        return "OneIdLaunchContext[grantId=" + grantId
                + ", parameters=" + parameters
                + ", accessTokenExpiresAt=" + accessTokenExpiresAt
                + ", usableUntil=" + usableUntil + "]";
    }
}
