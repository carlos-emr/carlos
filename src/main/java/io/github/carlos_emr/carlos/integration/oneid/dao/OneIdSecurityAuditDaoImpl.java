/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * JPA implementation of {@link OneIdSecurityAuditDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdSecurityAuditDaoImpl extends AbstractDaoImpl<OneIdSecurityAudit>
        implements OneIdSecurityAuditDao {

    public OneIdSecurityAuditDaoImpl() {
        super(OneIdSecurityAudit.class);
    }

    @Override
    public List<OneIdSecurityAudit> findFiltered(
            byte[] deploymentId, Integer securityNo, String eventType, String supportRef, int offset, int limit) {
        if (deploymentId == null || limit <= 0) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT a FROM OneIdSecurityAudit a WHERE a.deploymentId = :deploymentId");
        appendOptionalPredicates(jpql, securityNo, eventType, supportRef);
        jpql.append(" ORDER BY a.eventTime DESC, a.id DESC");

        TypedQuery<OneIdSecurityAudit> query = entityManager.createQuery(jpql.toString(), OneIdSecurityAudit.class);
        bindParameters(query, deploymentId, securityNo, eventType, supportRef);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countFiltered(byte[] deploymentId, Integer securityNo, String eventType, String supportRef) {
        if (deploymentId == null) {
            return 0L;
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT COUNT(a) FROM OneIdSecurityAudit a WHERE a.deploymentId = :deploymentId");
        appendOptionalPredicates(jpql, securityNo, eventType, supportRef);

        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bindParameters(query, deploymentId, securityNo, eventType, supportRef);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    private static void appendOptionalPredicates(
            StringBuilder jpql, Integer securityNo, String eventType, String supportRef) {
        if (securityNo != null) {
            jpql.append(" AND a.securityNo = :securityNo");
        }
        if (eventType != null && !eventType.isBlank()) {
            jpql.append(" AND a.eventType = :eventType");
        }
        if (supportRef != null && !supportRef.isBlank()) {
            jpql.append(" AND a.supportRef = :supportRef");
        }
    }

    private static void bindParameters(
            TypedQuery<?> query, byte[] deploymentId, Integer securityNo, String eventType, String supportRef) {
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        if (securityNo != null) {
            query.setParameter("securityNo", securityNo);
        }
        if (eventType != null && !eventType.isBlank()) {
            query.setParameter("eventType", eventType.trim());
        }
        if (supportRef != null && !supportRef.isBlank()) {
            query.setParameter("supportRef", supportRef.trim());
        }
    }
}
