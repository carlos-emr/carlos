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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * JPA implementation of {@link DhdrTransactionLogDao}.
 *
 * @since 2026-12-08
 */
@Repository
@Lazy
public class DhdrTransactionLogDaoImpl extends AbstractDaoImpl<DhdrTransactionLog>
        implements DhdrTransactionLogDao {

    public DhdrTransactionLogDaoImpl() {
        super(DhdrTransactionLog.class);
    }

    @Override
    public List<DhdrTransactionLog> findFiltered(
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        if (limit <= 0) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder("SELECT t FROM DhdrTransactionLog t WHERE 1 = 1");
        appendPredicates(jpql, providerNo, demographicNo, outcome, reference, from, to);
        // The identifier breaks ties between rows that started in the same millisecond, so
        // offset pages never overlap or skip.
        jpql.append(" ORDER BY t.startedAt DESC, t.id DESC");
        TypedQuery<DhdrTransactionLog> query = entityManager.createQuery(jpql.toString(), DhdrTransactionLog.class);
        bind(query, providerNo, demographicNo, outcome, reference, from, to);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countFiltered(
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(t) FROM DhdrTransactionLog t WHERE 1 = 1");
        appendPredicates(jpql, providerNo, demographicNo, outcome, reference, from, to);
        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bind(query, providerNo, demographicNo, outcome, reference, from, to);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public List<DhdrTransactionLog> findByIds(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        TypedQuery<DhdrTransactionLog> query = entityManager.createQuery(
                "SELECT t FROM DhdrTransactionLog t WHERE t.id IN (:ids) ORDER BY t.id ASC",
                DhdrTransactionLog.class);
        query.setParameter("ids", ids);
        return query.getResultList();
    }

    private static void appendPredicates(
            StringBuilder jpql,
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to) {
        if (hasText(providerNo)) {
            jpql.append(" AND t.providerNo = :providerNo");
        }
        if (demographicNo != null) {
            jpql.append(" AND t.demographicNo = :demographicNo");
        }
        if (hasText(outcome)) {
            jpql.append(" AND t.outcome = :outcome");
        }
        if (hasText(reference)) {
            jpql.append(" AND (t.emrTransactionId = :reference OR t.gatewayTransactionId = :reference"
                    + " OR t.supportRef = :reference)");
        }
        if (from != null) {
            jpql.append(" AND t.startedAt >= :fromInstant");
        }
        if (to != null) {
            jpql.append(" AND t.startedAt < :toInstant");
        }
    }

    private static void bind(
            TypedQuery<?> query,
            String providerNo,
            Integer demographicNo,
            String outcome,
            String reference,
            Instant from,
            Instant to) {
        if (hasText(providerNo)) {
            query.setParameter("providerNo", providerNo.trim());
        }
        if (demographicNo != null) {
            query.setParameter("demographicNo", demographicNo);
        }
        if (hasText(outcome)) {
            query.setParameter("outcome", outcome.trim());
        }
        if (hasText(reference)) {
            query.setParameter("reference", reference.trim());
        }
        if (from != null) {
            query.setParameter("fromInstant", from);
        }
        if (to != null) {
            query.setParameter("toInstant", to);
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
