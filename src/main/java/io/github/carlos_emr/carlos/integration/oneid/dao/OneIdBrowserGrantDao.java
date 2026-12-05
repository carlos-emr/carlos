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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdBrowserGrant} ({@code oneid_browser_grant}).
 *
 * @since 2026-12-05
 */
public interface OneIdBrowserGrantDao extends AbstractDao<OneIdBrowserGrant> {

    /**
     * Looks up a browser grant by the SHA-256 hash of its grant handle.
     *
     * @param grantHandleSha256 String lowercase hex SHA-256 grant handle hash
     * @return Optional&lt;OneIdBrowserGrant&gt; matching grant if present
     */
    Optional<OneIdBrowserGrant> findByGrantHandleSha256(String grantHandleSha256);

    /**
     * Finds all currently active grants for a {@code security_no}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return List&lt;OneIdBrowserGrant&gt; active grants
     */
    List<OneIdBrowserGrant> findActiveBySecurityNo(Integer securityNo);

    /**
     * Finds all active grants matching a byte-exact broker session id ({@code sid}).
     *
     * @param deploymentId   byte[] UTF-8 deployment id
     * @param brokerSidExact byte[] UTF-8 broker {@code sid}
     * @return List&lt;OneIdBrowserGrant&gt; matching active grants
     */
    List<OneIdBrowserGrant> findActiveByBrokerSid(byte[] deploymentId, byte[] brokerSidExact);

    /**
     * Finds all active grants matching a byte-exact ONE ID identity.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param issuerExact  byte[] UTF-8 issuer URI
     * @param subjectExact byte[] UTF-8 subject id
     * @return List&lt;OneIdBrowserGrant&gt; matching active grants
     */
    List<OneIdBrowserGrant> findActiveByIdentity(
            byte[] deploymentId, byte[] issuerExact, byte[] subjectExact);

    /**
     * Revokes all active grants for {@code securityNo} and wipes their encrypted access tokens.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @param now        Instant revocation timestamp
     * @return int number of revoked grants
     */
    int revokeActiveBySecurityNo(Integer securityNo, Instant now);

    /**
     * Clears encrypted access tokens on all grants for a deployment (e.g., when gateway is disabled).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param now          Instant update timestamp
     * @return int number of updated grants
     */
    int clearAccessTokensByDeployment(byte[] deploymentId, Instant now);

    /**
     * Purges expired non-active grants whose {@code absolute_expires_at} is earlier than {@code cutoff}.
     *
     * @param cutoff Instant expiration cutoff
     * @return int number of deleted rows
     */
    int deleteExpiredBefore(Instant cutoff);
}
