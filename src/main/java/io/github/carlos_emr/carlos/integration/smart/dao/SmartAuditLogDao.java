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
import io.github.carlos_emr.carlos.integration.smart.model.SmartAuditLog;
import jakarta.persistence.TypedQuery;
import java.util.List;

/**
 * Persistence DAO for PHIPA non-PHI structured SMART/eReferral audit records
 * ({@code fhir_smart_audit_log}).
 *
 * @since 2026-12-21
 */
public class SmartAuditLogDao extends AbstractDaoImpl<SmartAuditLog> {

    /** Constructs the DAO bound to {@link SmartAuditLog}. */
    public SmartAuditLogDao() {
        super(SmartAuditLog.class);
    }

    /**
     * Lists audit rows ordered newest first, a page at a time.
     *
     * @param demographicNo Integer the patient, or null for the rows of everybody and of nobody
     * @param afterId       Long id of the last row of the page before, or null for the first page
     * @param maxResults    int bounded page limit (1..500)
     * @return List&lt;SmartAuditLog&gt; the next audit entries
     */
    public List<SmartAuditLog> findNewestFirst(Integer demographicNo, Long afterId, int maxResults) {
        SmartAuditLog last = afterId == null ? null : entityManager.find(SmartAuditLog.class, afterId);
        String patient = demographicNo == null ? "" : " AND a.demographicNo = :demographicNo";
        // Rows of one request share their time; both conditions on the time together let the index be used.
        String place = last == null ? ""
                : " AND a.createdAt <= :lastTime AND (a.createdAt < :lastTime OR a.id < :lastId)";
        TypedQuery<SmartAuditLog> query = entityManager.createQuery(
                "SELECT a FROM SmartAuditLog a WHERE 1 = 1" + patient + place + " ORDER BY a.createdAt DESC, a.id DESC", // NOSONAR java:S2077 - only the fixed texts above; every value is bound
                SmartAuditLog.class);
        if (demographicNo != null) {
            query.setParameter("demographicNo", demographicNo);
        }
        if (last != null) {
            query.setParameter("lastTime", last.getCreatedAt());
            query.setParameter("lastId", last.getId());
        }
        return query.setMaxResults(Math.clamp(maxResults, 1, 500)).getResultList();
    }
}
