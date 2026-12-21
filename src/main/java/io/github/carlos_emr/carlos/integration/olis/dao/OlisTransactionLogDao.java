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
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import jakarta.persistence.TypedQuery;
import java.util.List;

/**
 * Persistence DAO for PHIPA transaction audit rows in {@code olis_transaction_log}.
 *
 * @since 2026-12-20
 */
public class OlisTransactionLogDao extends AbstractDaoImpl<OlisTransactionLog> {

    /** Constructs the DAO bound to {@link OlisTransactionLog}. */
    public OlisTransactionLogDao() {
        super(OlisTransactionLog.class);
    }

    /**
     * Persists a new transaction audit record.
     *
     * @param log OlisTransactionLog entity
     * @return OlisTransactionLog persisted entity
     */
    public OlisTransactionLog save(OlisTransactionLog log) {
        entityManager.persist(log);
        entityManager.flush();
        return log;
    }

    /**
     * Returns recent OLIS transaction audit rows ordered newest-first.
     *
     * @param maxResults int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisTransactionLog&gt; recent transactions
     */
    public List<OlisTransactionLog> findRecent(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisTransactionLog> query = entityManager.createQuery(
                "SELECT t FROM OlisTransactionLog t ORDER BY t.createdAt DESC, t.id DESC",
                OlisTransactionLog.class);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    /**
     * Returns recent OLIS transaction audit rows for a specific patient demographic ID.
     *
     * @param demographicNo Integer patient demographic number
     * @param maxResults    int maximum number of rows (bounded to 1..500)
     * @return List&lt;OlisTransactionLog&gt; matching transactions
     */
    public List<OlisTransactionLog> findByDemographicNo(Integer demographicNo, int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        TypedQuery<OlisTransactionLog> query = entityManager.createQuery(
                "SELECT t FROM OlisTransactionLog t WHERE t.demographicNo = :demographicNo "
                        + "ORDER BY t.createdAt DESC, t.id DESC",
                OlisTransactionLog.class);
        query.setParameter("demographicNo", demographicNo);
        query.setMaxResults(limit);
        return query.getResultList();
    }
}
