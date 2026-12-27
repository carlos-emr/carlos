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
     * Lists recent audit rows ordered newest first, bounded by {@code maxResults}.
     *
     * @param maxResults int bounded page limit (1..500)
     * @return List&lt;SmartAuditLog&gt; recent audit entries
     */
    public List<SmartAuditLog> findRecent(int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 500));
        return entityManager.createQuery(
                "SELECT a FROM SmartAuditLog a ORDER BY a.createdAt DESC, a.id DESC",
                SmartAuditLog.class)
                .setMaxResults(limit)
                .getResultList();
    }
}
