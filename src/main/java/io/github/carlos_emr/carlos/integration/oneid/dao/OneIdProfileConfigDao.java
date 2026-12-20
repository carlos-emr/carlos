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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;

import java.util.Optional;

/**
 * Single-entity DAO for {@link OneIdProfileConfig} ({@code oneid_profile_config}).
 *
 * @since 2026-12-05
 */
public interface OneIdProfileConfigDao extends AbstractDao<OneIdProfileConfig> {

    /**
     * Looks up the singleton profile configuration for a byte-exact deployment id.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @return Optional&lt;OneIdProfileConfig&gt; matching row if present
     */
    Optional<OneIdProfileConfig> findByDeploymentId(byte[] deploymentId);

    /**
     * Looks up and pessimistically locks the deployment profile row for transactional mutation.
     *
     * @param deploymentId byte[] UTF-8 deployment id
     * @return Optional&lt;OneIdProfileConfig&gt; locked matching row if present
     */
    Optional<OneIdProfileConfig> findByDeploymentIdForUpdate(byte[] deploymentId);
}
