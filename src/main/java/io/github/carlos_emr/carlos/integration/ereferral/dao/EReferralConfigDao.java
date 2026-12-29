/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.ereferral.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralConfig;
import jakarta.persistence.LockModeType;
import java.util.Optional;

/**
 * Persistence DAO for the singleton {@code ereferral_config} configuration row.
 *
 * @since 2026-12-21
 */
public class EReferralConfigDao extends AbstractDaoImpl<EReferralConfig> {

    /** Constructs the DAO bound to {@link EReferralConfig}. */
    public EReferralConfigDao() {
        super(EReferralConfig.class);
    }

    /**
     * Reads the singleton {@code ereferral_config} row without locking.
     *
     * @return Optional&lt;EReferralConfig&gt; the singleton configuration, or empty if absent
     */
    public Optional<EReferralConfig> findSingleton() {
        return Optional.ofNullable(entityManager.find(EReferralConfig.class, EReferralConfig.SINGLETON_ID));
    }

    /**
     * Acquires a pessimistic write lock in the caller's active transaction.
     * The lock is held until commit or rollback.
     *
     * @return the locked configuration, or empty if the singleton has not been created
     */
    public Optional<EReferralConfig> findSingletonForUpdate() {
        return Optional.ofNullable(entityManager.find(
                EReferralConfig.class, EReferralConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Persists or merges the configuration and flushes it within the caller's transaction.
     *
     * @param config configuration whose ID is overwritten with the singleton ID
     * @return the managed instance, which may differ from the argument after a merge
     */
    public EReferralConfig saveOrUpdate(EReferralConfig config) {
        config.setId(EReferralConfig.SINGLETON_ID);
        EReferralConfig existing = entityManager.find(EReferralConfig.class, EReferralConfig.SINGLETON_ID);
        if (existing == null) {
            entityManager.persist(config);
            entityManager.flush();
            return config;
        }
        EReferralConfig merged = entityManager.merge(config);
        entityManager.flush();
        return merged;
    }
}
