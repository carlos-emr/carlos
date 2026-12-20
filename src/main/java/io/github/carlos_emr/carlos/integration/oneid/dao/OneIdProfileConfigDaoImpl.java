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

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link OneIdProfileConfigDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdProfileConfigDaoImpl extends AbstractDaoImpl<OneIdProfileConfig>
        implements OneIdProfileConfigDao {

    public OneIdProfileConfigDaoImpl() {
        super(OneIdProfileConfig.class);
    }

    @Override
    public Optional<OneIdProfileConfig> findByDeploymentId(byte[] deploymentId) {
        return findByDeploymentIdInternal(deploymentId, LockModeType.NONE);
    }

    @Override
    public Optional<OneIdProfileConfig> findByDeploymentIdForUpdate(byte[] deploymentId) {
        return findByDeploymentIdInternal(deploymentId, LockModeType.PESSIMISTIC_WRITE);
    }

    private Optional<OneIdProfileConfig> findByDeploymentIdInternal(byte[] deploymentId, LockModeType lockMode) {
        if (deploymentId == null || deploymentId.length == 0) {
            return Optional.empty();
        }
        TypedQuery<OneIdProfileConfig> query = entityManager.createQuery(
                "SELECT c FROM OneIdProfileConfig c WHERE c.deploymentId = :deploymentId",
                OneIdProfileConfig.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        if (lockMode != LockModeType.NONE) {
            query.setLockMode(lockMode);
        }
        List<OneIdProfileConfig> rows = query.getResultList();
        for (OneIdProfileConfig row : rows) {
            if (OneIdExactBytes.constantTimeEquals(row.getDeploymentId(), deploymentId)) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }
}
