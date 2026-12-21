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
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for server SMART OIDC signing keys ({@code fhir_smart_signing_key}).
 *
 * @since 2026-12-21
 */
public class SmartSigningKeyDao extends AbstractDaoImpl<SmartSigningKey> {

    /** Constructs the DAO bound to {@link SmartSigningKey}. */
    public SmartSigningKeyDao() {
        super(SmartSigningKey.class);
    }

    /**
     * Lists all active signing keys ordered newest first.
     *
     * @return List&lt;SmartSigningKey&gt; active keys
     */
    public List<SmartSigningKey> findActiveKeys() {
        return entityManager.createQuery(
                "SELECT k FROM SmartSigningKey k WHERE k.active = true ORDER BY k.createdAt DESC",
                SmartSigningKey.class)
                .getResultList();
    }

    /**
     * Finds the newest active signing key for signing new OIDC {@code id_token} JWTs.
     *
     * @return Optional&lt;SmartSigningKey&gt; primary signing key
     */
    public Optional<SmartSigningKey> findPrimaryActiveKey() {
        List<SmartSigningKey> active = findActiveKeys();
        return active.isEmpty() ? Optional.empty() : Optional.of(active.getFirst());
    }

    /**
     * Looks up a signing key by its {@code kid}.
     *
     * @param kid String JWK key identifier
     * @return Optional&lt;SmartSigningKey&gt; matching key if present
     */
    public Optional<SmartSigningKey> findByKid(String kid) {
        if (kid == null || kid.isBlank()) {
            return Optional.empty();
        }
        List<SmartSigningKey> rows = entityManager.createQuery(
                "SELECT k FROM SmartSigningKey k WHERE k.kid = :kid", SmartSigningKey.class)
                .setParameter("kid", kid)
                .getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }
}
