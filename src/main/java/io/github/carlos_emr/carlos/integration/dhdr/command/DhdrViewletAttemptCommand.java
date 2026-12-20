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
package io.github.carlos_emr.carlos.integration.dhdr.command;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrConsentCodes;

import java.util.Objects;

/**
 * {@code dhdr/viewletAttempt}: one attempt to load the consent viewlet, as the page saw it
 * (VF05.01, VF06.01).
 *
 * @param demographicNo int the patient the request was authorised for
 * @param overrideId    long the decision
 * @param attemptNo     int the attempt, 1 to 3
 * @param status        DhdrConsentCodes.AttemptStatus loaded, failed, or blocked by the page's frame policy
 * @param endpoint      String the origin and path the frame loaded, already checked against the
 *                      viewlet allowlist
 * @param blockedOrigin String the origin the frame policy refused, already checked, or {@code null}
 * @since 2026-12-08
 */
public record DhdrViewletAttemptCommand(int demographicNo, long overrideId, int attemptNo,
        DhdrConsentCodes.AttemptStatus status, String endpoint, String blockedOrigin) {

    /** The most attempts a page makes. */
    public static final int MAX_ATTEMPTS = 3;

    /** Requires a decision, an attempt number in range, a reported status and an endpoint. */
    public DhdrViewletAttemptCommand {
        if (overrideId <= 0) {
            throw new IllegalArgumentException("an attempt names its decision");
        }
        if (attemptNo < 1 || attemptNo > MAX_ATTEMPTS) {
            throw new IllegalArgumentException("an attempt is numbered 1 to " + MAX_ATTEMPTS);
        }
        Objects.requireNonNull(status, "status");
        if (status == DhdrConsentCodes.AttemptStatus.COMPLETED) {
            throw new IllegalArgumentException("a page reports a load, a failure or a block");
        }
        Objects.requireNonNull(endpoint, "endpoint");
        if (status != DhdrConsentCodes.AttemptStatus.BLOCKED) {
            blockedOrigin = null;
        }
    }
}
