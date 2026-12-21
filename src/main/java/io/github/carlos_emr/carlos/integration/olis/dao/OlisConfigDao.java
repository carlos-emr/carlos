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
package io.github.carlos_emr.carlos.integration.olis.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConfig;
import jakarta.persistence.LockModeType;
import java.util.Optional;

/**
 * Persistence DAO for the singleton {@code olis_config} configuration row.
 *
 * @since 2026-12-20
 */
public class OlisConfigDao extends AbstractDaoImpl<OlisConfig> {

    /** Constructs the DAO bound to {@link OlisConfig}. */
    public OlisConfigDao() {
        super(OlisConfig.class);
    }

    /**
     * Loads the singleton {@link OlisConfig} row if present.
     *
     * @return Optional containing the singleton configuration row
     */
    public Optional<OlisConfig> findSingleton() {
        return Optional.ofNullable(entityManager.find(OlisConfig.class, OlisConfig.SINGLETON_ID));
    }

    /**
     * Loads the singleton {@link OlisConfig} row under a pessimistic write lock.
     *
     * @return Optional containing the locked singleton configuration row
     */
    public Optional<OlisConfig> findSingletonForUpdate() {
        return Optional.ofNullable(
                entityManager.find(OlisConfig.class, OlisConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Saves or updates the singleton configuration row.
     *
     * @param config OlisConfig entity to persist
     * @return OlisConfig managed/merged entity
     */
    public OlisConfig saveOrUpdate(OlisConfig config) {
        config.setId(OlisConfig.SINGLETON_ID);
        OlisConfig existing = entityManager.find(OlisConfig.class, OlisConfig.SINGLETON_ID);
        if (existing == null) {
            entityManager.persist(config);
            entityManager.flush();
            return config;
        }
        OlisConfig merged = entityManager.merge(config);
        entityManager.flush();
        return merged;
    }
}
