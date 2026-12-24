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

import io.github.carlos_emr.carlos.commn.dao.AbstractDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;

import java.util.List;
import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdAccountLink} ({@code oneid_account_link}).
 *
 * @since 2026-12-05
 */
public interface OneIdAccountLinkDao extends AbstractDao<OneIdAccountLink> {

    /**
     * Looks up an active link by byte-exact {@code (deploymentId, issuerExact, subjectExact)},
     * verifying constant-time byte equality after retrieval.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param issuerExact  byte[] UTF-8 issuer URI
     * @param subjectExact byte[] UTF-8 ONE ID subject
     * @return Optional&lt;OneIdAccountLink&gt; matching active link if present
     */
    Optional<OneIdAccountLink> findByDeploymentAndIdentity(
            byte[] deploymentId, byte[] issuerExact, byte[] subjectExact);

    /**
     * Looks up an active link by deployment id and local {@code security_no}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer CARLOS {@code security.security_no}
     * @return Optional&lt;OneIdAccountLink&gt; matching active link if present
     */
    Optional<OneIdAccountLink> findByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo);

    /**
     * Finds all active links bound to a given {@code expected_provider_no}.
     *
     * @param providerNo String CARLOS {@code provider_no}
     * @return List&lt;OneIdAccountLink&gt; matching active links
     */
    List<OneIdAccountLink> findByExpectedProviderNo(String providerNo);

    /**
     * Finds all active links across a deployment (for administrative readiness and reconciliation).
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @return List&lt;OneIdAccountLink&gt; all active links in deployment
     */
    List<OneIdAccountLink> findAllByDeploymentId(byte[] deploymentId);

    /**
     * Deletes any active link rows belonging to {@code securityNo}.
     *
     * @param securityNo Integer CARLOS {@code security.security_no}
     * @return int number of deleted rows
     */
    int deleteBySecurityNo(Integer securityNo);

    /**
     * Deletes the active link row for {@code securityNo} strictly within {@code deploymentId}.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @param securityNo   Integer CARLOS {@code security.security_no}
     * @return int number of deleted rows
     */
    int deleteByDeploymentAndSecurityNo(byte[] deploymentId, Integer securityNo);
}
