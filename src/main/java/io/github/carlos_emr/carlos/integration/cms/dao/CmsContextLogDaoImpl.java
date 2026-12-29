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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextLog;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;

/**
 * JPA implementation of {@link CmsContextLogDao}.
 *
 * @since 2026-12-08
 */
@Repository
@Lazy
public class CmsContextLogDaoImpl extends AbstractDaoImpl<CmsContextLog> implements CmsContextLogDao {

    public CmsContextLogDaoImpl() {
        super(CmsContextLog.class);
    }

    @Override
    public List<CmsContextLog> findFiltered(
            String providerNo,
            Integer demographicNo,
            String reference,
            Instant from,
            Instant to,
            int offset,
            int limit) {
        if (limit <= 0) {
            return List.of();
        }
        StringBuilder jpql = new StringBuilder("SELECT c FROM CmsContextLog c WHERE 1 = 1");
        appendPredicates(jpql, providerNo, demographicNo, reference, from, to);
        // The identifier breaks ties between attempts logged in the same millisecond.
        jpql.append(" ORDER BY c.createdAt DESC, c.id DESC");
        TypedQuery<CmsContextLog> query = entityManager.createQuery(jpql.toString(), CmsContextLog.class);
        bind(query, providerNo, demographicNo, reference, from, to);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public long countFiltered(String providerNo, Integer demographicNo, String reference, Instant from, Instant to) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(c) FROM CmsContextLog c WHERE 1 = 1");
        appendPredicates(jpql, providerNo, demographicNo, reference, from, to);
        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bind(query, providerNo, demographicNo, reference, from, to);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    private static void appendPredicates(
            StringBuilder jpql, String providerNo, Integer demographicNo, String reference, Instant from, Instant to) {
        if (hasText(providerNo)) {
            jpql.append(" AND c.providerNo = :providerNo");
        }
        if (demographicNo != null) {
            jpql.append(" AND c.demographicNo = :demographicNo");
        }
        if (hasText(reference)) {
            jpql.append(" AND (c.xRequestId = :reference OR c.supportRef = :reference)");
        }
        if (from != null) {
            jpql.append(" AND c.createdAt >= :fromInstant");
        }
        if (to != null) {
            jpql.append(" AND c.createdAt < :toInstant");
        }
    }

    private static void bind(
            TypedQuery<?> query, String providerNo, Integer demographicNo, String reference, Instant from, Instant to) {
        if (hasText(providerNo)) {
            query.setParameter("providerNo", providerNo.trim());
        }
        if (demographicNo != null) {
            query.setParameter("demographicNo", demographicNo);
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
