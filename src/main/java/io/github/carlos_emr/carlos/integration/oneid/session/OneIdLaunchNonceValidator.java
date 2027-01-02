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
package io.github.carlos_emr.carlos.integration.oneid.session;

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;

import java.time.Clock;

/**
 * Checks the token that the sign-in page carries for a Direct ONE ID Login launch.
 *
 * <p>Defined in {@code applicationContextOneId.xml}, because the key ring is wired by its name there.</p>
 *
 * @since 2026-12-29
 */
public class OneIdLaunchNonceValidator {

    private final OneIdKeyring keyring;
    private final Clock clock;

    public OneIdLaunchNonceValidator(OneIdKeyring keyring, Clock clock) {
        this.keyring = keyring;
        this.clock = clock;
    }

    /** Whether this server issued the token for the deployment, and not too long ago. */
    public OneIdKeyring.LaunchNonceCheck check(String deploymentId, String token) {
        return keyring.checkLaunchNonce(
                deploymentId, token, clock.instant(), OneIdLoginPageBootstrap.LAUNCH_TOKEN_TTL);
    }
}
