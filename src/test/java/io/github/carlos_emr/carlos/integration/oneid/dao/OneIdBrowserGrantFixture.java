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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

/**
 * Builds synthetic ONE ID browser grants for persistence tests.
 *
 * <p>Tables that reference a grant by foreign key need a real grant row on the migrated schema,
 * so their tests persist one of these instead of inventing a grant id.</p>
 *
 * @since 2026-12-08
 */
public final class OneIdBrowserGrantFixture {

    /** Deployment id every fixture grant carries. */
    public static final byte[] DEPLOYMENT = "synthetic-deployment".getBytes(StandardCharsets.UTF_8);
    /** Security number every fixture grant carries. */
    public static final Integer SECURITY_NO = 990001;
    /** Provider every fixture grant belongs to. */
    public static final String PROVIDER_NO = "900101";
    /** Organisation every fixture grant has selected. */
    public static final String UAO = "synthetic-uao";
    /** Sealed token every fixture grant holds. */
    public static final String SEALED_TOKEN = "{ONEID1}sealed-token";
    /** Sealed launch context every fixture grant holds. */
    public static final String SEALED_CONTEXT = "{ONEID1}sealed-context";

    private OneIdBrowserGrantFixture() {
    }

    /**
     * Returns an unsaved step-up grant that holds a token and a launch context and expires
     * after {@code now}.
     *
     * @param status String the grant status
     * @param serial int a number that makes the grant's unique handle differ from other grants'
     * @param now    Instant the time the grant is created at
     * @return OneIdBrowserGrant the unsaved grant
     */
    public static OneIdBrowserGrant newGrant(String status, int serial, Instant now) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setDeploymentId(DEPLOYMENT);
        grant.setGrantHandleSha256(String.format("%064x", serial));
        grant.setFlowMode("STEP_UP");
        grant.setStatus(status);
        grant.setSecurityNo(SECURITY_NO);
        grant.setExpectedProviderNo(PROVIDER_NO);
        grant.setLinkGeneration(1L);
        grant.setAccountGeneration(1L);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(1L);
        grant.setIssuerExact("https://issuer.example.invalid".getBytes(StandardCharsets.UTF_8));
        grant.setSubjectExact("synthetic-subject".getBytes(StandardCharsets.UTF_8));
        grant.setSelectedUaoUpi(UAO);
        grant.setTokenUaoUpi(UAO);
        grant.setEncryptedAccessToken(SEALED_TOKEN);
        grant.setEncryptedLaunchContext(SEALED_CONTEXT);
        grant.setAccessTokenExpiresAt(now.plusSeconds(600));
        grant.setBrokerIat(now);
        grant.setIdleExpiresAt(now.plusSeconds(900));
        grant.setAbsoluteExpiresAt(now.plusSeconds(3600));
        grant.setBrokerExpiresAt(now.plusSeconds(3600));
        grant.setCreatedAt(now);
        grant.setUpdatedAt(now);
        return grant;
    }
}
