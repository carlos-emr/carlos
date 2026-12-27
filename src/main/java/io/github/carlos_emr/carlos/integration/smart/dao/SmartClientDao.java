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
import io.github.carlos_emr.carlos.integration.smart.model.SmartClient;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for registered SMART-on-FHIR v2.0 clients ({@code fhir_smart_client}).
 *
 * @since 2026-12-21
 */
public class SmartClientDao extends AbstractDaoImpl<SmartClient> {

    /** Constructs the DAO bound to {@link SmartClient}. */
    public SmartClientDao() {
        super(SmartClient.class);
    }

    /**
     * Finds a registered SMART client by exact {@code client_id}.
     *
     * @param clientId String OAuth2 client identifier
     * @return Optional&lt;SmartClient&gt; matching client if present
     */
    public Optional<SmartClient> findByClientId(String clientId) {
        return findByClientIdWithLock(clientId, null);
    }

    /**
     * Finds a registered SMART client by exact {@code client_id} using an optional JPA lock mode
     * so concurrent consent issuance and client revocations/updates serialize cleanly.
     *
     * @param clientId String OAuth2 client identifier
     * @param lockMode LockModeType optional pessimistic lock mode (nullable for unlocked read)
     * @return Optional&lt;SmartClient&gt; matching client if present
     */
    public Optional<SmartClient> findByClientIdWithLock(String clientId, LockModeType lockMode) {
        if (clientId == null || clientId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<SmartClient> query = entityManager.createQuery(
                "SELECT c FROM SmartClient c WHERE c.clientId = :clientId", SmartClient.class);
        query.setParameter("clientId", clientId);
        if (lockMode != null) {
            query.setLockMode(lockMode);
        }
        List<SmartClient> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Lists all registered SMART clients ordered by client identifier.
     *
     * @return List&lt;SmartClient&gt; ordered client list
     */
    public List<SmartClient> findAllOrdered() {
        return entityManager.createQuery(
                "SELECT c FROM SmartClient c ORDER BY c.clientId ASC", SmartClient.class)
                .getResultList();
    }
}
