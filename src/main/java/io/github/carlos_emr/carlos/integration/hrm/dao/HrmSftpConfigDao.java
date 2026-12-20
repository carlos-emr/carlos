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
package io.github.carlos_emr.carlos.integration.hrm.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.hrm.model.HrmSftpConfig;
import jakarta.persistence.LockModeType;
import java.util.Optional;

/**
 * Persistence DAO for the singleton {@link HrmSftpConfig} row ({@code hrm_sftp_config}).
 *
 * <p>Registered lazily in {@code applicationContextHrmSftp.xml} so non-Ontario deployments
 * never instantiate or query this table.</p>
 *
 * @since 2026-12-20
 */
public class HrmSftpConfigDao extends AbstractDaoImpl<HrmSftpConfig> {

    /**
     * Constructs the DAO bound to {@link HrmSftpConfig}.
     */
    public HrmSftpConfigDao() {
        super(HrmSftpConfig.class);
    }

    /**
     * Finds the singleton HRM SFTP configuration row ({@code id = 1}).
     *
     * @return Optional containing {@link HrmSftpConfig} if present
     */
    public Optional<HrmSftpConfig> findSingleton() {
        return Optional.ofNullable(entityManager.find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID));
    }

    /**
     * Loads the singleton HRM SFTP configuration row under a pessimistic write lock.
     *
     * @return Optional containing the locked {@link HrmSftpConfig} if present
     */
    public Optional<HrmSftpConfig> findSingletonForUpdate() {
        return Optional.ofNullable(
                entityManager.find(HrmSftpConfig.class, HrmSftpConfig.SINGLETON_ID, LockModeType.PESSIMISTIC_WRITE));
    }

    /**
     * Persists or merges the singleton {@link HrmSftpConfig} row.
     *
     * @param config HrmSftpConfig entity to persist or update
     * @return HrmSftpConfig managed persisted instance
     */
    public HrmSftpConfig saveOrUpdate(HrmSftpConfig config) {
        if (config.getId() == null) {
            config.setId(HrmSftpConfig.SINGLETON_ID);
        }
        HrmSftpConfig existing = entityManager.find(HrmSftpConfig.class, config.getId());
        if (existing == null) {
            entityManager.persist(config);
            return config;
        }
        return entityManager.merge(config);
    }
}
