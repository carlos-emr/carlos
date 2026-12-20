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
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link DhdrConsentOverrideDao}.
 *
 * @since 2026-12-08
 */
@Repository
@Lazy
public class DhdrConsentOverrideDaoImpl extends AbstractDaoImpl<DhdrConsentOverride>
        implements DhdrConsentOverrideDao {

    public DhdrConsentOverrideDaoImpl() {
        super(DhdrConsentOverride.class);
    }

    @Override
    public List<DhdrConsentOverride> findReport(
            Instant from, Instant to, Collection<Integer> demographicNos, int offset, int limit) {
        if (limit <= 0 || (demographicNos != null && demographicNos.isEmpty())) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder("SELECT o FROM DhdrConsentOverride o WHERE 1 = 1");
        appendPredicates(jpql, from, to, demographicNos);
        // The identifier breaks ties between decisions recorded in the same millisecond.
        jpql.append(" ORDER BY o.createdAt DESC, o.id DESC");
        TypedQuery<DhdrConsentOverride> query = entityManager.createQuery(jpql.toString(), DhdrConsentOverride.class);
        bind(query, from, to, demographicNos);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countReport(Instant from, Instant to, Collection<Integer> demographicNos) {
        if (demographicNos != null && demographicNos.isEmpty()) {
            return 0L;
        }
        StringBuilder jpql = new StringBuilder("SELECT COUNT(o) FROM DhdrConsentOverride o WHERE 1 = 1");
        appendPredicates(jpql, from, to, demographicNos);
        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bind(query, from, to, demographicNos);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public Optional<DhdrConsentOverride> findBySearchTransactionId(Long searchTransactionId) {
        if (searchTransactionId == null) {
            return Optional.empty();
        }
        TypedQuery<DhdrConsentOverride> query = entityManager.createQuery(
                "SELECT o FROM DhdrConsentOverride o WHERE o.searchTransactionId = :searchTransactionId",
                DhdrConsentOverride.class);
        query.setParameter("searchTransactionId", searchTransactionId);
        // The unique key on search_transaction_id leaves at most one row.
        return first(query.getResultList());
    }

    @Override
    public Optional<DhdrConsentOverride> findOpenByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<DhdrConsentOverride> query = entityManager.createQuery(
                "SELECT o FROM DhdrConsentOverride o WHERE o.openProviderNo = :providerNo",
                DhdrConsentOverride.class);
        query.setParameter("providerNo", providerNo.trim());
        // The unique key on open_provider_no leaves at most one row.
        return first(query.getResultList());
    }

    @Override
    public Optional<DhdrConsentOverride> findLatestOpenedByGrantAndProvider(
            Long grantId, String providerNo, Long excludedId) {
        if (grantId == null || providerNo == null || providerNo.isBlank()) {
            return Optional.empty();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT o FROM DhdrConsentOverride o WHERE o.grantId = :grantId"
                        + " AND o.providerNo = :providerNo"
                        + " AND o.patientOpenedAt IS NOT NULL");
        if (excludedId != null) {
            jpql.append(" AND o.id <> :excludedId");
        }
        // The identifier breaks ties between sessions opened in the same millisecond.
        jpql.append(" ORDER BY o.patientOpenedAt DESC, o.id DESC");
        TypedQuery<DhdrConsentOverride> query = entityManager.createQuery(jpql.toString(), DhdrConsentOverride.class);
        query.setParameter("grantId", grantId);
        query.setParameter("providerNo", providerNo.trim());
        if (excludedId != null) {
            query.setParameter("excludedId", excludedId);
        }
        query.setMaxResults(1);
        return first(query.getResultList());
    }

    private static Optional<DhdrConsentOverride> first(List<DhdrConsentOverride> rows) {
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    private static void appendPredicates(
            StringBuilder jpql, Instant from, Instant to, Collection<Integer> demographicNos) {
        if (from != null) {
            jpql.append(" AND o.createdAt >= :fromInstant");
        }
        if (to != null) {
            jpql.append(" AND o.createdAt < :toInstant");
        }
        if (demographicNos != null) {
            jpql.append(" AND o.demographicNo IN (:demographicNos)");
        }
    }

    private static void bind(TypedQuery<?> query, Instant from, Instant to, Collection<Integer> demographicNos) {
        if (from != null) {
            query.setParameter("fromInstant", from);
        }
        if (to != null) {
            query.setParameter("toInstant", to);
        }
        if (demographicNos != null) {
            query.setParameter("demographicNos", demographicNos);
        }
    }
}
