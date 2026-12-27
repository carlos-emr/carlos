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
package io.github.carlos_emr.carlos.integration.smart.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.smart.model.SmartPlatformConfig;
import jakarta.persistence.LockModeType;
import java.util.Optional;

/**
 * Persistence DAO for the singleton {@code fhir_smart_config} configuration row.
 *
 * @since 2026-12-21
 */
public class SmartPlatformConfigDao extends AbstractDaoImpl<SmartPlatformConfig> {

    /** Constructs the DAO bound to {@link SmartPlatformConfig}. */
    public SmartPlatformConfigDao() {
        super(SmartPlatformConfig.class);
    }

    public Optional<SmartPlatformConfig> findSingleton() {
        return Optional.ofNullable(entityManager.find(SmartPlatformConfig.class, SmartPlatformConfig.SINGLETON_ID));
    }

    /**
     * Acquires a shared pessimistic read lock in the caller's active transaction so concurrent
     * consent/token issuance proceeds in parallel while serializing cleanly against global
     * {@code PESSIMISTIC_WRITE} revocations.
     *
     * @return Optional&lt;SmartPlatformConfig&gt; locked configuration, or empty if not created
     */
    public Optional<SmartPlatformConfig> findSingletonForReadLock() {
        return Optional.ofNullable(entityManager.find(
                SmartPlatformConfig.class, SmartPlatformConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_READ));
    }

    /**
     * Acquires a pessimistic write lock in the caller's active transaction.
     * The lock is held until commit or rollback.
     *
     * @return the locked configuration, or empty if the singleton has not been created
     */
    public Optional<SmartPlatformConfig> findSingletonForUpdate() {
        return Optional.ofNullable(entityManager.find(
                SmartPlatformConfig.class, SmartPlatformConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Persists or merges the configuration and flushes it within the caller's transaction.
     *
     * @param config configuration whose ID is overwritten with the singleton ID
     * @return the managed instance, which may differ from the argument after a merge
     */
    public SmartPlatformConfig saveOrUpdate(SmartPlatformConfig config) {
        config.setId(SmartPlatformConfig.SINGLETON_ID);
        SmartPlatformConfig existing = entityManager.find(SmartPlatformConfig.class, SmartPlatformConfig.SINGLETON_ID);
        if (existing == null) {
            entityManager.persist(config);
            entityManager.flush();
            return config;
        }
        SmartPlatformConfig merged = entityManager.merge(config);
        entityManager.flush();
        return merged;
    }
}
