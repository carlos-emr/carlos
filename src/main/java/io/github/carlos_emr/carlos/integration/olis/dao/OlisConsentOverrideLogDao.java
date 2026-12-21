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
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import jakarta.persistence.TypedQuery;
import java.util.List;

/**
 * Persistence DAO for OLIS consent override audit entries in {@code olis_consent_override_log}.
 *
 * @since 2026-12-20
 */
public class OlisConsentOverrideLogDao extends AbstractDaoImpl<OlisConsentOverrideLog> {

    /** Constructs the DAO bound to {@link OlisConsentOverrideLog}. */
    public OlisConsentOverrideLogDao() {
        super(OlisConsentOverrideLog.class);
    }

    /**
     * Persists a new consent override audit record.
     *
     * @param log OlisConsentOverrideLog entity
     * @return OlisConsentOverrideLog persisted entity
     */
    public OlisConsentOverrideLog save(OlisConsentOverrideLog log) {
        entityManager.persist(log);
        entityManager.flush();
        return log;
    }

    /**
     * Returns recent consent override records ordered newest-first.
     *
     * @param maxResults int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisConsentOverrideLog&gt; recent overrides
     */
    public List<OlisConsentOverrideLog> findRecent(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                "SELECT c FROM OlisConsentOverrideLog c ORDER BY c.createdAt DESC, c.id DESC",
                OlisConsentOverrideLog.class);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Returns consent override records for a specific patient demographic ID.
     *
     * @param demographicNo Integer patient demographic ID
     * @param maxResults    int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisConsentOverrideLog&gt; matching overrides
     */
    public List<OlisConsentOverrideLog> findByDemographicNo(Integer demographicNo, int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisConsentOverrideLog> query = entityManager.createQuery(
                "SELECT c FROM OlisConsentOverrideLog c WHERE c.demographicNo = :demographicNo "
                        + "ORDER BY c.createdAt DESC, c.id DESC",
                OlisConsentOverrideLog.class);
        query.setParameter("demographicNo", demographicNo);
        query.setMaxResults(limit);
        return query.getResultList();
    }
}
