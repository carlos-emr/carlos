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
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCredentialVaultEntry;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for encrypted eReferral credential vault entries
 * ({@code ereferral_credential_vault}).
 *
 * @since 2026-12-21
 */
public class EReferralCredentialVaultDao extends AbstractDaoImpl<EReferralCredentialVaultEntry> {

    /** Constructs the DAO bound to {@link EReferralCredentialVaultEntry}. */
    public EReferralCredentialVaultDao() {
        super(EReferralCredentialVaultEntry.class);
    }

    public Optional<EReferralCredentialVaultEntry> findByCredentialKey(String credentialKey) {
        if (credentialKey == null || credentialKey.isBlank()) {
            return Optional.empty();
        }
        List<EReferralCredentialVaultEntry> rows = entityManager.createQuery(
                "SELECT e FROM EReferralCredentialVaultEntry e WHERE e.credentialKey = :key",
                EReferralCredentialVaultEntry.class)
                .setParameter("key", credentialKey)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralCredentialVaultEntry> findActiveEntries() {
        return entityManager.createQuery(
                "SELECT e FROM EReferralCredentialVaultEntry e WHERE e.active = true ORDER BY e.credentialKey ASC",
                EReferralCredentialVaultEntry.class)
                .getResultList();
    }
}
