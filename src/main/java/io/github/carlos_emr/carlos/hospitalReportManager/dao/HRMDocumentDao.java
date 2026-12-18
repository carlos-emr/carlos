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

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

/**
 * Spring JPA repository for {@link HRMDocument} records.
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentDao extends AbstractDaoImpl<HRMDocument> {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int REPAIR_QUERY_TIMEOUT_MS = 3000;
    private static final String UNMATCHED_PROVIDER_SENTINEL = "-1";
    private static final Map<String, String> ORDER_COLUMN_HQL = Map.of(
            "formattedName", "x.formattedName",
            "dob", "x.dob",
            "reportDate", "x.reportDate",
            "timeReceived", "x.timeReceived",
            "sourceFacility", "x.sourceFacility");

    public HRMDocumentDao() {
        super(HRMDocument.class);
    }

    @NativeSql({"HRMDocument"})
    public String reportFileForRepair(int id) {
        Query query = entityManager.createNativeQuery(
                "SELECT d.reportFile FROM HRMDocument d WHERE d.id = ?1", String.class);
        query.setParameter(1, id);
        query.setHint("org.hibernate.cacheable", false);
        query.setHint("jakarta.persistence.query.timeout", REPAIR_QUERY_TIMEOUT_MS);
        List<?> rows = query.getResultList();
        if (rows.isEmpty() || rows.get(0) == null) {
            return null;
        }
        return rows.get(0).toString();
    }

    @NativeSql({"HRMDocument"})
    public void requireRepairAdmission() {
        Query query = entityManager.createNativeQuery(
                "SELECT d.id FROM HRMDocument d ORDER BY d.id LIMIT 1", Integer.class);
        query.setHint("org.hibernate.cacheable", false);
        query.setHint("jakarta.persistence.query.timeout", REPAIR_QUERY_TIMEOUT_MS);
        query.getResultList();
    }

    public HRMDocument findForUpdate(int id) {
        return entityManager.find(HRMDocument.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> findById(int id) {
        Query query = entityManager.createQuery("SELECT x FROM HRMDocument x WHERE x.id = ?1");
        query.setParameter(1, id);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> findAll(int offset, int limit) {
        Query query = entityManager.createQuery("SELECT x FROM HRMDocument x ORDER BY x.id ASC");
        query.setFirstResult(offset);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> findAll() {
        Query query = entityManager.createQuery("SELECT x FROM HRMDocument x ORDER BY x.id ASC");
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Integer> findByHash(String hash) {
        Query query = entityManager.createQuery(
                "SELECT DISTINCT x.id FROM HRMDocument x WHERE x.reportHash = ?1");
        query.setParameter(1, hash);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Integer> findAllWithSameNoDemographicInfoHash(String hash) {
        Query parentQuery = entityManager.createQuery(
                "SELECT DISTINCT x.parentReport FROM HRMDocument x "
                        + "WHERE x.reportLessDemographicInfoHash = ?1");
        parentQuery.setParameter(1, hash);
        List<Integer> parentIds = parentQuery.getResultList();
        if (parentIds.size() == 1 && parentIds.get(0) == null) {
            Query idQuery = entityManager.createQuery(
                    "SELECT DISTINCT x.id FROM HRMDocument x "
                            + "WHERE x.reportLessDemographicInfoHash = ?1");
            idQuery.setParameter(1, hash);
            return idQuery.getResultList();
        }
        return parentIds;
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> findAllDocumentsWithRelationship(Integer docId) {
        if (docId == null) {
            return Collections.emptyList();
        }
        HRMDocument doc = find(docId);
        if (doc == null) {
            return Collections.emptyList();
        }
        Integer parentId = doc.getParentReport();
        if (parentId != null && !parentId.equals(docId)) {
            List<HRMDocument> combined = new ArrayList<>();
            Query parentQuery = entityManager.createQuery(
                    "SELECT x FROM HRMDocument x WHERE x.id = ?1 ORDER BY x.id ASC");
            parentQuery.setParameter(1, parentId);
            combined.addAll(parentQuery.getResultList());

            Query childrenQuery = entityManager.createQuery(
                    "SELECT x FROM HRMDocument x WHERE x.parentReport = ?1 ORDER BY x.id ASC");
            childrenQuery.setParameter(1, parentId);
            combined.addAll(childrenQuery.getResultList());
            return combined;
        }
        Query familyQuery = entityManager.createQuery(
                "SELECT x FROM HRMDocument x WHERE x.parentReport = ?1 OR x.id = ?1 ORDER BY x.id ASC");
        familyQuery.setParameter(1, docId);
        return familyQuery.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> getAllChildrenOf(Integer docId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocument x WHERE x.parentReport = ?1 AND x.id <> ?1 ORDER BY x.id ASC");
        query.setParameter(1, docId);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocument> query(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {
        String baseJpql = buildFilterJpql("SELECT x", providerNo, providerUnmatched, noSignOff, demographicUnmatched);
        String finalJpql = appendOrderBy(baseJpql, orderColumn, orderDirection);
        Query query = entityManager.createQuery(finalJpql);
        bindFilterParameters(query, providerNo, providerUnmatched);
        query.setFirstResult(start);
        query.setMaxResults(length);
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
        String countJpql = buildFilterJpql("SELECT COUNT(x)", providerNo, providerUnmatched, noSignOff, demographicUnmatched);
        Query query = entityManager.createQuery(countJpql);
        bindFilterParameters(query, providerNo, providerUnmatched);
        Object single = query.getSingleResult();
        return single instanceof Number number ? number.longValue() : 0L;
    }

    private static String buildFilterJpql(
            String selectClause,
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched) {
        StringBuilder jpql = new StringBuilder(256);
        jpql.append(selectClause)
                .append(" FROM HRMDocument x JOIN x.matchedProviders p WHERE x.parentReport IS NULL");
        if (demographicUnmatched) {
            jpql.append(" AND SIZE(x.matchedDemographics) = 0");
        }
        if (providerUnmatched) {
            jpql.append(" AND p.providerNo = :pNo");
        } else {
            if (providerNo != null) {
                jpql.append(" AND p.providerNo = :pNo");
            }
            if (noSignOff) {
                jpql.append(" AND p.signedOff = 0");
            }
        }
        return jpql.toString();
    }

    private static void bindFilterParameters(Query query, String providerNo, boolean providerUnmatched) {
        if (providerUnmatched) {
            query.setParameter("pNo", UNMATCHED_PROVIDER_SENTINEL);
        } else if (providerNo != null) {
            query.setParameter("pNo", providerNo);
        }
    }

    private String appendOrderBy(String jpql, String orderColumn, String orderDirection) {
        if (orderColumn == null && orderDirection == null) {
            return jpql;
        }
        if (orderColumn == null || orderDirection == null) {
            logger.warn("Ignoring incomplete HRMDocument sort specification: column={}, direction={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(orderColumn), LogSafe.sanitize(orderDirection));
            return jpql;
        }
        String mappedColumn = ORDER_COLUMN_HQL.get(orderColumn);
        String normalizedDir = normalizeDirection(orderDirection);
        if (mappedColumn == null || normalizedDir == null) {
            logger.warn("Ignoring disallowed HRMDocument sort specification: column={}, direction={}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(orderColumn), LogSafe.sanitize(orderDirection));
            return jpql;
        }
        return jpql + " ORDER BY " + mappedColumn + " " + normalizedDir + ", x.id ASC";
    }

    private static String normalizeDirection(String orderDirection) {
        String upper = orderDirection.trim().toUpperCase(Locale.ROOT);
        if ("ASC".equals(upper) || "DESC".equals(upper)) {
            return upper;
        }
        return null;
    }
}
