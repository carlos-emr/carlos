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
import io.github.carlos_emr.carlos.integration.olis.model.OlisProviderPollState;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Optional;

/**
 * Persistence DAO for practitioner ({@code PROVIDER_Z04}) and facility ({@code FACILITY_Z06})
 * polling target state in {@code olis_provider_poll_state}.
 *
 * @since 2026-12-20
 */
public class OlisProviderPollStateDao extends AbstractDaoImpl<OlisProviderPollState> {

    /** Constructs the DAO bound to {@link OlisProviderPollState}. */
    public OlisProviderPollStateDao() {
        super(OlisProviderPollState.class);
    }

    /**
     * Returns all enabled polling targets ordered deterministically by scope type and ID.
     *
     * @return List&lt;OlisProviderPollState&gt; enabled polling targets
     */
    public List<OlisProviderPollState> findEnabledTargets() {
        TypedQuery<OlisProviderPollState> query = entityManager.createQuery(
                "SELECT s FROM OlisProviderPollState s WHERE s.enabled = true ORDER BY s.scopeType ASC, s.id ASC",
                OlisProviderPollState.class);
        return query.getResultList();
    }

    /**
     * Returns all configured polling targets (enabled and disabled).
     *
     * @return List&lt;OlisProviderPollState&gt; all polling targets
     */
    public List<OlisProviderPollState> findAllTargets() {
        TypedQuery<OlisProviderPollState> query = entityManager.createQuery(
                "SELECT s FROM OlisProviderPollState s ORDER BY s.scopeType ASC, s.id ASC",
                OlisProviderPollState.class);
        return query.getResultList();
    }

    /**
     * Finds a polling target by its unique composite key.
     *
     * @param scopeType     String {@code PROVIDER_Z04} or {@code FACILITY_Z06}
     * @param licenseType   String {@code MDL}, {@code NPL}, or {@code FAC}
     * @param licenseNumber String practitioner or facility identifier
     * @return Optional containing matching state if present
     */
    public Optional<OlisProviderPollState> findByTargetKey(
            String scopeType, String licenseType, String licenseNumber) {
        TypedQuery<OlisProviderPollState> query = entityManager.createQuery(
                "SELECT s FROM OlisProviderPollState s "
                        + "WHERE s.scopeType = :scopeType AND s.licenseType = :licenseType "
                        + "AND s.licenseNumber = :licenseNumber",
                OlisProviderPollState.class);
        query.setParameter("scopeType", scopeType);
        query.setParameter("licenseType", licenseType);
        query.setParameter("licenseNumber", licenseNumber);
        List<OlisProviderPollState> results = query.getResultList();
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(0));
    }

    /**
     * Reads a polling target and locks its row until the transaction ends. Whoever writes a target writes the whole row,
     * so without the lock a change that somebody else stores in between would be undone.
     *
     * @return OlisProviderPollState the target, or {@code null} if it is gone
     */
    public OlisProviderPollState findForUpdate(Long id) {
        return entityManager.find(OlisProviderPollState.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    /**
     * Locks the row of a polling target until the transaction ends and reads it anew, because a poll may have moved its
     * start and its continuation pointer since the target was read.
     *
     * @param state OlisProviderPollState stored target of this transaction
     * @return OlisProviderPollState the same target, as it is stored now
     */
    public OlisProviderPollState lockForUpdate(OlisProviderPollState state) {
        entityManager.refresh(state, LockModeType.PESSIMISTIC_WRITE);
        return state;
    }

    /**
     * Saves or updates a polling target state row.
     *
     * @param state OlisProviderPollState entity to persist
     * @return OlisProviderPollState persisted entity
     */
    public OlisProviderPollState saveOrUpdate(OlisProviderPollState state) {
        if (state.getId() == null) {
            entityManager.persist(state);
            entityManager.flush();
            return state;
        }
        OlisProviderPollState merged = entityManager.merge(state);
        entityManager.flush();
        return merged;
    }
}
