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
import io.github.carlos_emr.carlos.integration.smart.model.SmartCredentialVaultEntry;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for encrypted eReferral/SMART credential vault entries
 * ({@code ereferral_credential_vault}).
 *
 * @since 2026-12-21
 */
public class SmartCredentialVaultDao extends AbstractDaoImpl<SmartCredentialVaultEntry> {

    /** Constructs the DAO bound to {@link SmartCredentialVaultEntry}. */
    public SmartCredentialVaultDao() {
        super(SmartCredentialVaultEntry.class);
    }

    public Optional<SmartCredentialVaultEntry> findByCredentialKey(String credentialKey) {
        if (credentialKey == null || credentialKey.isBlank()) {
            return Optional.empty();
        }
        List<SmartCredentialVaultEntry> rows = entityManager.createQuery(
                "SELECT e FROM SmartCredentialVaultEntry e WHERE e.credentialKey = :key",
                SmartCredentialVaultEntry.class)
                .setParameter("key", credentialKey)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<SmartCredentialVaultEntry> findActiveEntries() {
        return entityManager.createQuery(
                "SELECT e FROM SmartCredentialVaultEntry e WHERE e.active = true ORDER BY e.credentialKey ASC",
                SmartCredentialVaultEntry.class)
                .getResultList();
    }
}
