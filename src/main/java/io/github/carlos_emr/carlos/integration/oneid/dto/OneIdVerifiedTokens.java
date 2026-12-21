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
import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * Cryptographically verified Ontario ONE ID token claims produced by
 * {@code OneIdTokenValidator}. {@link #toString()} omits all token strings, subjects, and
 * entitlements to prevent accidental log leakage.
 *
 * <p><strong>Two organisation claims.</strong> {@link #brokerSelectedUaoUpi()} is the ID token's
 * {@code uao} claim, which the ONE ID specification makes optional. {@link #accessTokenUaoUpi()}
 * is the access token's, which it makes mandatory, and it is the access token the gateway is
 * sent. {@code OneIdUaoService#tokenOrganisation} reads the two together.
 * {@link #accessTokenUaoUnreadable()} is {@code true} when the access token carries a
 * {@code uao} claim that is not a non-blank text: the token then states an organisation in a
 * form CARLOS cannot rely on, and the ID token's claim is not taken in its place.</p>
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
        Set<String> grantedScopes,
        String accessTokenUaoUpi,
        OneIdLaunchParameters launchParameters,
        boolean accessTokenUaoUnreadable) {

    public OneIdVerifiedTokens {
        issuerExact = OneIdExactBytes.copy(issuerExact);
        subjectExact = OneIdExactBytes.copy(subjectExact);
        brokerSidExact = OneIdExactBytes.copy(brokerSidExact);
        amrValues = amrValues == null ? List.of() : Collections.unmodifiableList(List.copyOf(amrValues));
        grantedScopes = grantedScopes == null ? Set.of() : Collections.unmodifiableSet(Set.copyOf(grantedScopes));
        launchParameters = launchParameters == null ? OneIdLaunchParameters.EMPTY : launchParameters;
    }

    /**
     * The claims as they were before the access token's organisation and the launch parameters
     * were kept: no access-token organisation and no launch parameters. For callers that rebuild
     * an identity from a staged payload, which holds neither.
     */
    public OneIdVerifiedTokens(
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
        this(issuerExact, subjectExact, subjectFingerprint, brokerSidExact, upstreamIdp, acrValue, amrValues,
                brokerIat, brokerAuthTime, idTokenExpiresAt, accessTokenExpiresAt, brokerExpiresAt,
                accessTokenJti, rawServiceEntitlementsClaim, brokerSelectedUaoUpi, exactOuterWireIdToken,
                rawAccessToken, unsolicitedRefreshToken, grantedScopes, null, OneIdLaunchParameters.EMPTY, false);
    }

    /**
     * The claims of a token pair whose access token either names its organisation as text or
     * carries no {@code uao} claim at all.
     */
    public OneIdVerifiedTokens(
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
            Set<String> grantedScopes,
            String accessTokenUaoUpi,
            OneIdLaunchParameters launchParameters) {
        this(issuerExact, subjectExact, subjectFingerprint, brokerSidExact, upstreamIdp, acrValue, amrValues,
                brokerIat, brokerAuthTime, idTokenExpiresAt, accessTokenExpiresAt, brokerExpiresAt,
                accessTokenJti, rawServiceEntitlementsClaim, brokerSelectedUaoUpi, exactOuterWireIdToken,
                rawAccessToken, unsolicitedRefreshToken, grantedScopes, accessTokenUaoUpi, launchParameters,
                false);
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
