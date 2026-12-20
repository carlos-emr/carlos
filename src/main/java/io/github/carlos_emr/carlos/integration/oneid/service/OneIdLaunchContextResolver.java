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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchContext;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Reads what a provincial service call needs from a verified ONE ID grant: the grant's id, the
 * organisation its token was issued for, the launch parameters stored with it, the token's
 * expiry and the time until which the grant can be used.
 *
 * <p>A caller reads this once at the start of a user action, from the grant
 * {@link OneIdGrantEnforcementService#resolveGatewayGrant} verified, and binds every gateway
 * call of that action to {@link OneIdLaunchContext#grantId()}. The addresses, the organisation
 * in a provincial message and the audit rows of one action then all belong to one sign-in, even
 * when the user reconnects or switches organisation in another window meanwhile.</p>
 *
 * <p>The values are returned as stored. Whether a toolbar address may be called or opened is
 * decided by the caller against the server-owned allowlists.</p>
 *
 * @since 2026-12-08
 */
public class OneIdLaunchContextResolver {

    private static final Logger logger = MiscUtils.getLogger();

    private final OneIdEnvelopeCipher cipher;

    /**
     * @param cipher OneIdEnvelopeCipher the {@code {ONEID1}} cipher the launch context is sealed with
     */
    public OneIdLaunchContextResolver(OneIdEnvelopeCipher cipher) {
        this.cipher = Objects.requireNonNull(cipher, "cipher");
    }

    /**
     * Reads the launch context of a grant the gateway check has verified.
     *
     * @param verified OneIdGrantEnforcementService.VerifiedGatewayGrant the verified grant
     * @return Optional&lt;OneIdLaunchContext&gt; the context, with
     *         {@link OneIdLaunchParameters#EMPTY} when the grant stored no parameters; empty when
     *         the stored parameters cannot be opened, which the caller treats as "connect ONE ID
     *         again"
     */
    public Optional<OneIdLaunchContext> resolve(OneIdGrantEnforcementService.VerifiedGatewayGrant verified) {
        Objects.requireNonNull(verified, "verified");
        OneIdBrowserGrant grant = verified.grant();
        OneIdLaunchParameters parameters;
        try {
            parameters = OneIdSealedLaunchContext.open(cipher, grant);
        } catch (IllegalStateException unreadable) {
            // The message names no stored value; the grant id is an internal row id.
            logger.error("ONE ID launch context unreadable for grant {}: {}",
                    LogSafe.sanitize(String.valueOf(grant.getId())), unreadable.getMessage());
            return Optional.empty();
        }
        return Optional.of(new OneIdLaunchContext(
                grant.getId(),
                grant.getSelectedUaoUpi(),
                grant.getSelectedUaoName(),
                parameters,
                grant.getAccessTokenExpiresAt(),
                usableUntil(grant)));
    }

    /**
     * The earliest of the four times at which the gateway check stops accepting the grant. A
     * verified grant always has the token, idle and absolute times; the broker's limit is
     * optional.
     */
    private static Instant usableUntil(OneIdBrowserGrant grant) {
        Instant earliest = grant.getAccessTokenExpiresAt();
        for (Instant limit : new Instant[] {
                grant.getIdleExpiresAt(), grant.getAbsoluteExpiresAt(), grant.getBrokerExpiresAt()}) {
            if (limit != null && (earliest == null || limit.isBefore(earliest))) {
                earliest = limit;
            }
        }
        return earliest;
    }
}
