/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Spring JPA repository for {@link HRMDocument}.
 *
 * <p>Provides pessimistic locking for concurrent link/route mutations, cache-bypassing repair
 * queries, parent-child version lookup, and strict allowlisted DataTables inbox queries.</p>
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentDao extends AbstractDaoImpl<HRMDocument> {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String HINT_CACHEABLE = "org.hibernate.cacheable";
    private static final String HINT_QUERY_TIMEOUT = "jakarta.persistence.query.timeout";
    private static final int REPAIR_TIMEOUT_MS = 3000;
    private static final String UNMATCHED_PROVIDER_SENTINEL = "-1";

    private static final Map<String, String> ORDER_COLUMN_ALLOWLIST = Map.of(
            "formattedName", "x.formattedName",
            "dob", "x.dob",
            "reportDate", "x.reportDate",
            "timeReceived", "x.timeReceived",
            "sourceFacility", "x.sourceFacility");

    public HRMDocumentDao() {
        super(HRMDocument.class);
    }

    public List<HRMDocument> findAll() {
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x ORDER BY x.id ASC", HRMDocument.class);
        return query.getResultList();
    }

    public List<HRMDocument> findAll(int offset, int limit) {
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x ORDER BY x.id ASC", HRMDocument.class);
        query.setFirstResult(Math.max(0, offset));
        query.setMaxResults(Math.max(0, limit));
        return query.getResultList();
    }

    public List<HRMDocument> findById(int id) {
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x WHERE x.id = :id", HRMDocument.class);
        query.setParameter("id", id);
        return query.getResultList();
    }

    public HRMDocument findForUpdate(int id) {
        return entityManager.find(HRMDocument.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    public String reportFileForRepair(int id) {
        Query query = entityManager.createNativeQuery("SELECT reportFile FROM HRMDocument WHERE id = :id");
        query.setParameter("id", id);
        query.setHint(HINT_CACHEABLE, false);
        query.setHint(HINT_QUERY_TIMEOUT, REPAIR_TIMEOUT_MS);
        @SuppressWarnings("unchecked")
        List<Object> rows = query.getResultList();
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        Object first = rows.get(0);
        return first == null ? null : String.valueOf(first);
    }

    public void requireRepairAdmission() {
        Query query = entityManager.createNativeQuery("SELECT id FROM HRMDocument");
        query.setMaxResults(1);
        query.setHint(HINT_CACHEABLE, false);
        query.setHint(HINT_QUERY_TIMEOUT, REPAIR_TIMEOUT_MS);
        query.getResultList();
    }

    public List<Integer> findByHash(String hash) {
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT DISTINCT x.id FROM HRMDocument x WHERE x.reportHash = :hash ORDER BY x.id ASC",
                Integer.class);
        query.setParameter("hash", hash);
        return query.getResultList();
    }

    public List<Integer> findAllWithSameNoDemographicInfoHash(String hash) {
        TypedQuery<Integer> parentQuery = entityManager.createQuery(
                "SELECT DISTINCT x.parentReport FROM HRMDocument x WHERE x.reportLessDemographicInfoHash = :hash",
                Integer.class);
        parentQuery.setParameter("hash", hash);
        List<Integer> rawParents = parentQuery.getResultList();
        if (rawParents == null || rawParents.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> nonNullParents = new ArrayList<>();
        for (Integer parentId : rawParents) {
            if (parentId != null) {
                nonNullParents.add(parentId);
            }
        }
        if (!nonNullParents.isEmpty()) {
            return nonNullParents;
        }
        TypedQuery<Integer> idQuery = entityManager.createQuery(
                "SELECT DISTINCT x.id FROM HRMDocument x WHERE x.reportLessDemographicInfoHash = :hash "
                        + "ORDER BY x.id ASC",
                Integer.class);
        idQuery.setParameter("hash", hash);
        List<Integer> ids = idQuery.getResultList();
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> clean = new ArrayList<>(ids.size());
        for (Integer id : ids) {
            if (id != null) {
                clean.add(id);
            }
        }
        return clean;
    }

    public List<HRMDocument> findAllDocumentsWithRelationship(Integer docId) {
        if (docId == null) {
            return Collections.emptyList();
        }
        HRMDocument doc = find(docId);
        if (doc == null) {
            return Collections.emptyList();
        }
        Integer parentId = doc.getParentReport();
        Integer rootId = (parentId != null && parentId > 0 && !parentId.equals(docId)) ? parentId : docId;

        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x WHERE x.id = :rootId OR x.parentReport = :rootId ORDER BY x.id ASC",
                HRMDocument.class);
        query.setParameter("rootId", rootId);
        return query.getResultList();
    }

    public List<HRMDocument> getAllChildrenOf(Integer docId) {
        if (docId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x WHERE x.parentReport = :docId AND x.id <> :docId ORDER BY x.id ASC",
                HRMDocument.class);
        query.setParameter("docId", docId);
        return query.getResultList();
    }

    public List<HRMDocument> query(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {

        StringBuilder jpql = new StringBuilder("SELECT x FROM HRMDocument x");
        appendFilterWhereClause(jpql, providerNo, providerUnmatched, noSignOff, demographicUnmatched);
        appendValidatedOrderBy(jpql, orderColumn, orderDirection);

        TypedQuery<HRMDocument> query = entityManager.createQuery(jpql.toString(), HRMDocument.class);
        bindFilterParameters(query, providerNo, providerUnmatched, noSignOff);
        query.setFirstResult(Math.max(0, start));
        query.setMaxResults(Math.max(0, length));
        return query.getResultList();
    }

    public long queryForCount(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {

        StringBuilder jpql = new StringBuilder("SELECT COUNT(DISTINCT x.id) FROM HRMDocument x");
        appendFilterWhereClause(jpql, providerNo, providerUnmatched, noSignOff, demographicUnmatched);

        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bindFilterParameters(query, providerNo, providerUnmatched, noSignOff);
        Long count = query.getSingleResult();
        return count == null ? 0L : count;
    }

    private static void appendFilterWhereClause(
            StringBuilder jpql,
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched) {

        jpql.append(" WHERE (x.parentReport IS NULL OR x.parentReport <= 0)");

        if (providerUnmatched) {
            jpql.append(" AND EXISTS (SELECT 1 FROM HRMDocumentToProvider p "
                    + "WHERE p.hrmDocumentId = x.id AND p.providerNo = :unmatchedProvider)");
        } else if (providerNo != null || noSignOff) {
            jpql.append(" AND EXISTS (SELECT 1 FROM HRMDocumentToProvider p WHERE p.hrmDocumentId = x.id");
            if (providerNo != null) {
                jpql.append(" AND p.providerNo = :providerNo");
            }
            if (noSignOff) {
                jpql.append(" AND p.signedOff = 0");
            }
            jpql.append(')');
        }

        if (demographicUnmatched) {
            jpql.append(" AND NOT EXISTS (SELECT 1 FROM HRMDocumentToDemographic dm "
                    + "WHERE dm.hrmDocumentId = x.id)");
        }
    }

    private static void bindFilterParameters(
            Query query,
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff) {
        if (providerUnmatched) {
            query.setParameter("unmatchedProvider", UNMATCHED_PROVIDER_SENTINEL);
        } else if (providerNo != null) {
            query.setParameter("providerNo", providerNo);
        }
    }

    private static void appendValidatedOrderBy(
            StringBuilder jpql, String orderColumn, String orderDirection) {
        if (orderColumn == null && orderDirection == null) {
            return;
        }
        String mappedColumn = orderColumn == null ? null : ORDER_COLUMN_ALLOWLIST.get(orderColumn);
        String normalizedDir = null;
        if (orderDirection != null) {
            String upper = orderDirection.trim().toUpperCase(Locale.ROOT);
            if ("ASC".equals(upper) || "DESC".equals(upper)) {
                normalizedDir = upper;
            }
        }
        if ((orderColumn != null && mappedColumn == null)
                || (orderDirection != null && normalizedDir == null)) {
            LOGGER.warn("Ignoring invalid HRMDocumentDao sort parameters column={} direction={}",
                    LogSafe.sanitize(orderColumn), LogSafe.sanitize(orderDirection));
            return;
        }
        if (mappedColumn != null) {
            String dir = normalizedDir == null ? "ASC" : normalizedDir;
            jpql.append(" ORDER BY ").append(mappedColumn).append(' ').append(dir).append(", x.id ASC");
        }
    }
}
