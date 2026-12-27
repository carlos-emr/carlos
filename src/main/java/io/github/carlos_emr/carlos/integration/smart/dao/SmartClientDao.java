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
import java.time.Instant;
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
     * Finds a registered SMART client by exact {@code client_id}, which is case-sensitive (RFC 6749).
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
        // The column's collation ignores case, so the row can hold an id in other letters.
        return query.getResultList().stream().filter(client -> clientId.equals(client.getClientId())).findFirst();
    }

    /**
     * Switches an application on or off.
     *
     * @param clientId String OAuth2 client identifier
     * @param enabled  boolean whether the application may connect
     * @param actor    String provider number of the administrator
     * @param now      Instant time of the change
     * @return boolean false when there is no such application
     */
    public boolean setEnabled(String clientId, boolean enabled, String actor, Instant now) {
        Optional<SmartClient> match = findByClientId(clientId);
        if (match.isEmpty()) {
            return false;
        }
        SmartClient client = match.get();
        int updated = entityManager.createQuery("UPDATE SmartClient c SET c.enabled = :enabled, c.lastUpdateUser = :actor, "
                        + "c.lastUpdateDate = :now WHERE c.id = :id")
                .setParameter("enabled", enabled)
                .setParameter("actor", actor)
                .setParameter("now", now)
                .setParameter("id", client.getId())
                .executeUpdate();
        if (updated > 0) {
            entityManager.detach(client);
        }
        return updated > 0;
    }

    /**
     * Finds a registered SMART client matching {@code clientId} case-insensitively with an optional
     * lock mode so administrative registration and revocation resolve MariaDB's case-insensitive
     * unique index cleanly to the canonical stored {@code client_id}.
     *
     * @param clientId String OAuth2 client identifier
     * @param lockMode LockModeType optional pessimistic lock mode (nullable for unlocked read)
     * @return Optional&lt;SmartClient&gt; matching client if present
     */
    public Optional<SmartClient> findByClientIdCaseInsensitive(String clientId, LockModeType lockMode) {
        if (clientId == null || clientId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<SmartClient> query = entityManager.createQuery(
                "SELECT c FROM SmartClient c WHERE LOWER(c.clientId) = :clientId", SmartClient.class);
        query.setParameter("clientId", clientId.toLowerCase(java.util.Locale.ROOT));
        if (lockMode != null) {
            query.setLockMode(lockMode);
        }
        List<SmartClient> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Projects only {@code redirectUrisJson} for enabled SMART clients without hydrating
     * {@code jwks_json} or secret hashes, for bounded CORS origin resolution.
     *
     * @return List&lt;String&gt; serialized redirect URI JSON arrays for enabled clients
     */
    public List<String> findEnabledRedirectUrisJson() {
        return entityManager.createQuery(
                "SELECT c.redirectUrisJson FROM SmartClient c WHERE c.enabled = true", String.class)
                .getResultList();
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
