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
import java.time.Instant;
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
     * Lists all active signing keys ordered newest first with deterministic primary-key tie-breaking.
     *
     * @return List&lt;SmartSigningKey&gt; active keys
     */
    public List<SmartSigningKey> findActiveKeys() {
        return entityManager.createQuery(
                "SELECT k FROM SmartSigningKey k WHERE k.active = true ORDER BY k.createdAt DESC, k.id DESC",
                SmartSigningKey.class)
                .getResultList();
    }

    /**
     * Finds the newest active, unretired signing key for signing new OIDC {@code id_token} JWTs.
     *
     * <p>Retired keys ({@code retiredAt != null}) remain verify-only in {@link #findActiveKeys()}
     * for the post-rotation grace window and must never be resurrected to sign new tokens if the
     * primary key is emergency-deactivated.</p>
     *
     * @return Optional&lt;SmartSigningKey&gt; primary signing key
     */
    public Optional<SmartSigningKey> findPrimaryActiveKey() {
        List<SmartSigningKey> active = entityManager.createQuery(
                "SELECT k FROM SmartSigningKey k WHERE k.active = true AND k.retiredAt IS NULL "
                        + "ORDER BY k.createdAt DESC, k.id DESC",
                SmartSigningKey.class)
                .setMaxResults(1)
                .getResultList();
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

    /**
     * Marks all currently active, unretired signing keys other than {@code activeKid} as retired
     * so they remain published in JWKS only for the bounded OIDC {@code id_token} grace window.
     *
     * @param activeKid String newly rotated primary key identifier to keep unretired
     * @param now       Instant current UTC instant
     * @return int number of keys marked retired
     */
    public int markRetiredExcept(String activeKid, Instant now) {
        return markRetiredExcept(activeKid, "SYSTEM", now);
    }

    /**
     * Marks all currently active, unretired signing keys other than {@code activeKid} as retired
     * and records the acting administrator in {@code lastUpdateUser}.
     *
     * @param activeKid String newly rotated primary key identifier to keep unretired
     * @param actor     String administrator {@code provider_no}
     * @param now       Instant current UTC instant
     * @return int number of keys marked retired
     */
    public int markRetiredExcept(String activeKid, String actor, Instant now) {
        String safeActor = (actor == null || actor.isBlank()) ? "SYSTEM" : actor.trim();
        return entityManager.createQuery(
                "UPDATE SmartSigningKey k SET k.retiredAt = :now, k.lastUpdateUser = :actor, k.lastUpdateDate = :now "
                        + "WHERE k.active = true AND k.retiredAt IS NULL AND k.kid <> :activeKid")
                .setParameter("activeKid", activeKid)
                .setParameter("actor", safeActor)
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Deactivates retired signing keys whose retirement timestamp precedes {@code cutoff}, removing
     * them from {@code GET /fhir/r4/smart/jwks}.
     *
     * @param cutoff Instant exclusive retirement threshold
     * @param now    Instant current UTC instant
     * @return int number of keys deactivated
     */
    public int deactivateRetiredBefore(Instant cutoff, Instant now) {
        return entityManager.createQuery(
                "UPDATE SmartSigningKey k SET k.active = false, k.lastUpdateUser = :actor, k.lastUpdateDate = :now "
                        + "WHERE k.active = true AND k.retiredAt IS NOT NULL AND k.retiredAt < :cutoff")
                .setParameter("cutoff", cutoff)
                .setParameter("actor", "SYSTEM")
                .setParameter("now", now)
                .executeUpdate();
    }

    /**
     * Immediately deactivates a signing key by {@code kid} (emergency compromise revocation),
     * removing it from {@code GET /fhir/r4/smart/jwks} without waiting for the grace window.
     *
     * @param kid   String key identifier to deactivate
     * @param actor String administrator {@code provider_no}
     * @param now   Instant current UTC instant
     * @return int number of deactivated keys (0 or 1)
     */
    public int deactivateByKid(String kid, String actor, Instant now) {
        if (kid == null || kid.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE SmartSigningKey k SET k.active = false, "
                        + "k.retiredAt = COALESCE(k.retiredAt, :now), "
                        + "k.lastUpdateUser = :actor, k.lastUpdateDate = :now "
                        + "WHERE k.kid = :kid AND k.active = true")
                .setParameter("kid", kid.trim())
                .setParameter("actor", actor)
                .setParameter("now", now)
                .executeUpdate();
    }
}
