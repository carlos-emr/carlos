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
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

/**
 * JPA implementation of {@link OneIdGatewayTransactionLogDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdGatewayTransactionLogDaoImpl extends AbstractDaoImpl<OneIdGatewayTransactionLog>
        implements OneIdGatewayTransactionLogDao {

    public OneIdGatewayTransactionLogDaoImpl() {
        super(OneIdGatewayTransactionLog.class);
    }

    @Override
    public List<OneIdGatewayTransactionLog> findFiltered(
            byte[] deploymentId,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant,
            int offset,
            int limit) {
        if (deploymentId == null || limit <= 0) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT g FROM OneIdGatewayTransactionLog g WHERE g.deploymentId = :deploymentId");
        appendOptionalPredicates(
                jpql, initiatingProviderNo, demographicNo, serviceCode, outcomeCategory,
                requestOrSupportRef, fromInstant, toInstant);
        jpql.append(" ORDER BY g.startedAt DESC, g.id DESC");

        TypedQuery<OneIdGatewayTransactionLog> query = entityManager.createQuery(
                jpql.toString(), OneIdGatewayTransactionLog.class);
        bindParameters(
                query, deploymentId, initiatingProviderNo, demographicNo, serviceCode, outcomeCategory,
                requestOrSupportRef, fromInstant, toInstant);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countFiltered(
            byte[] deploymentId,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant) {
        if (deploymentId == null) {
            return 0L;
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT COUNT(g) FROM OneIdGatewayTransactionLog g WHERE g.deploymentId = :deploymentId");
        appendOptionalPredicates(
                jpql, initiatingProviderNo, demographicNo, serviceCode, outcomeCategory,
                requestOrSupportRef, fromInstant, toInstant);

        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bindParameters(
                query, deploymentId, initiatingProviderNo, demographicNo, serviceCode, outcomeCategory,
                requestOrSupportRef, fromInstant, toInstant);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    private static void appendOptionalPredicates(
            StringBuilder jpql,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant) {
        if (initiatingProviderNo != null && !initiatingProviderNo.isBlank()) {
            jpql.append(" AND g.initiatingProviderNo = :providerNo");
        }
        if (demographicNo != null) {
            jpql.append(" AND g.demographicNo = :demographicNo");
        }
        if (serviceCode != null && !serviceCode.isBlank()) {
            jpql.append(" AND g.serviceCode = :serviceCode");
        }
        if (outcomeCategory != null && !outcomeCategory.isBlank()) {
            jpql.append(" AND g.outcomeCategory = :outcomeCategory");
        }
        if (requestOrSupportRef != null && !requestOrSupportRef.isBlank()) {
            jpql.append(" AND (g.xRequestId = :ref OR g.supportRef = :ref)");
        }
        if (fromInstant != null) {
            jpql.append(" AND g.startedAt >= :fromInstant");
        }
        if (toInstant != null) {
            jpql.append(" AND g.startedAt <= :toInstant");
        }
    }

    private static void bindParameters(
            TypedQuery<?> query,
            byte[] deploymentId,
            String initiatingProviderNo,
            Integer demographicNo,
            String serviceCode,
            String outcomeCategory,
            String requestOrSupportRef,
            Instant fromInstant,
            Instant toInstant) {
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        if (initiatingProviderNo != null && !initiatingProviderNo.isBlank()) {
            query.setParameter("providerNo", initiatingProviderNo.trim());
        }
        if (demographicNo != null) {
            query.setParameter("demographicNo", demographicNo);
        }
        if (serviceCode != null && !serviceCode.isBlank()) {
            query.setParameter("serviceCode", serviceCode.trim());
        }
        if (outcomeCategory != null && !outcomeCategory.isBlank()) {
            query.setParameter("outcomeCategory", outcomeCategory.trim());
        }
        if (requestOrSupportRef != null && !requestOrSupportRef.isBlank()) {
            query.setParameter("ref", requestOrSupportRef.trim());
        }
        if (fromInstant != null) {
            query.setParameter("fromInstant", fromInstant);
        }
        if (toInstant != null) {
            query.setParameter("toInstant", toInstant);
        }
    }
}
