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

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;

import java.time.Instant;

/**
 * Cryptographically verified OIDC Back-Channel Logout 1.0 {@code logout_token} claims.
 *
 * @since 2026-12-05
 */
public record OneIdVerifiedLogoutToken(
        byte[] issuerExact,
        byte[] subjectExact,
        byte[] brokerSidExact,
        String jti,
        Instant issuedAt,
        Instant expiresAt) {

    public OneIdVerifiedLogoutToken {
        issuerExact = OneIdExactBytes.copy(issuerExact);
        subjectExact = OneIdExactBytes.copy(subjectExact);
        brokerSidExact = OneIdExactBytes.copy(brokerSidExact);
    }

    @Override
    public byte[] issuerExact() {
        return OneIdExactBytes.copy(issuerExact);
    }

    @Override
    public byte[] subjectExact() {
        return OneIdExactBytes.copy(subjectExact);
    }

    @Override
    public byte[] brokerSidExact() {
        return OneIdExactBytes.copy(brokerSidExact);
    }

    @Override
    public String toString() {
        return "OneIdVerifiedLogoutToken[hasSub=" + (subjectExact != null)
                + ", hasSid=" + (brokerSidExact != null)
                + ", issuedAt=" + issuedAt + "]";
    }
}
