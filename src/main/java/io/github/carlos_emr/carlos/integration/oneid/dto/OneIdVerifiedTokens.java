/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.dto;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;

import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Cryptographically verified Ontario ONE ID token claims produced by
 * {@code OneIdTokenValidator}. {@link #toString()} omits all token strings, subjects, and
 * entitlements to prevent accidental log leakage.
 *
 * @since 2026-12-05
 */
public record OneIdVerifiedTokens(
        byte[] issuerExact,
        byte[] subjectExact,
        String subjectFingerprint,
        byte[] brokerSidExact,
        String upstreamIdp,
        String acrValue,
        List<String> amrValues,
        Instant brokerIat,
        Instant brokerAuthTime,
        Instant idTokenExpiresAt,
        Instant accessTokenExpiresAt,
        Instant brokerExpiresAt,
        String accessTokenJti,
        String rawServiceEntitlementsClaim,
        String brokerSelectedUaoUpi,
        String exactOuterWireIdToken,
        String rawAccessToken,
        String unsolicitedRefreshToken,
        Set<String> grantedScopes) {

    public OneIdVerifiedTokens {
        issuerExact = OneIdExactBytes.copy(issuerExact);
        subjectExact = OneIdExactBytes.copy(subjectExact);
        brokerSidExact = OneIdExactBytes.copy(brokerSidExact);
        amrValues = amrValues == null ? List.of() : Collections.unmodifiableList(List.copyOf(amrValues));
        grantedScopes = grantedScopes == null ? Set.of() : Collections.unmodifiableSet(Set.copyOf(grantedScopes));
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
        return "OneIdVerifiedTokens[subjectFingerprint=" + subjectFingerprint
                + ", upstreamIdp=" + upstreamIdp
                + ", brokerIat=" + brokerIat
                + ", brokerExpiresAt=" + brokerExpiresAt
                + ", hasSid=" + (brokerSidExact != null)
                + ", hasUnsolicitedRefreshToken=" + (unsolicitedRefreshToken != null) + "]";
    }
}
