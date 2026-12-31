/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.CacheRetrieveMode;
import jakarta.persistence.CacheStoreMode;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository for {@link HRMDocument} records, providing pessimistic row
 * locking, cache-bypassing repair probes, deterministic listing/version queries, and
 * allowlisted DataTables inbox queries.
 *
 * @since 2026-12-19
 */
@Repository
public class HRMDocumentDao extends AbstractDaoImpl<HRMDocument> {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int ID_BATCH_SIZE = 500;
    private static final int REPAIR_PROBE_TIMEOUT_MS = 5000;
    private static final String UNCLAIMED_PROVIDER_NO = "-1";

    /**
     * A new version has routing rows of its own and leaves those of the original alone, so the list of
     * originals looks at the rows of every version. Collecting the originals of the matching rows keeps
     * the subquery independent of the outer row; checking the versions of each original in turn takes
     * minutes on a large table.
     */
    private static final String ORIGINAL_OF_A_ROUTED_VERSION =
            "d.id IN (SELECT CASE WHEN v.parentReport > 0 THEN v.parentReport ELSE v.id END "
                    + "FROM HRMDocument v, HRMDocumentToProvider dp WHERE dp.hrmDocumentId = v.id";

    private static final Map<String, String> ALLOWED_SORT_COLUMNS = Map.of(
            "dob", "d.dob",
            "formattedName", "d.formattedName",
            "reportDate", "d.reportDate",
            "sourceFacility", "d.sourceFacility",
            "timeReceived", "d.timeReceived");

    /**
     * Constructs the repository bound to {@link HRMDocument}.
     */
    public HRMDocumentDao() {
        super(HRMDocument.class);
    }

    /**
     * Returns a page of {@link HRMDocument} records ordered deterministically by primary key ascending.
     *
     * @param offset int zero-based starting offset
     * @param limit  int maximum number of records to return
     * @return List of {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findAll(int offset, int limit) {
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d ORDER BY d.id ASC", HRMDocument.class);
        if (offset > 0) {
            query.setFirstResult(offset);
        }
        if (limit > 0) {
            query.setMaxResults(limit);
        }
        return query.getResultList();
    }

    /**
     * Returns distinct document IDs matching the given full {@code reportHash}.
     *
     * @param hash String full report hash
     * @return List of distinct matching document IDs ordered by {@code id ASC}
     */
    public List<Integer> findByHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Collections.emptyList();
        }
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT DISTINCT d.id FROM HRMDocument d WHERE d.reportHash = :hash ORDER BY d.id ASC",
                Integer.class);
        query.setParameter("hash", hash);
        return query.getResultList();
    }

    /**
     * Loads a report and its subclasses for detached display and eNotification classification.
     *
     * @param id int HRM document ID
     * @return List containing the matching document or empty list
     */
    public List<HRMDocument> findById(int id) {
        return findByIds(List.of(id));
    }

    /**
     * Batch-loads report metadata and the subclasses used for chart display. Patient and
     * provider links are read separately by the list callers and may remain uninitialized.
     *
     * @param ids java.util.Collection of HRM document primary keys
     * @return List of matching {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findByIds(java.util.Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> distinctIds = ids.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<HRMDocument> results = new ArrayList<>();
        for (List<Integer> batch : Lists.partition(distinctIds, ID_BATCH_SIZE)) {
            results.addAll(entityManager.createQuery("""
                    SELECT d FROM HRMDocument d LEFT JOIN FETCH d.accompanyingSubClasses
                    WHERE d.id IN :ids ORDER BY d.id ASC
                    """, HRMDocument.class).setParameter("ids", batch).getResultList());
        }
        return results;
    }

    /**
     * Loads an {@link HRMDocument} while acquiring a {@link LockModeType#PESSIMISTIC_WRITE} row lock.
     *
     * @param id int HRM document ID
     * @return HRMDocument locked entity or {@code null} if not found
     */
    public HRMDocument findForUpdate(int id) {
        // Lock only the single HRMDocument row first so MariaDB does not emit a multi-table
        // LEFT JOIN ... FOR UPDATE if callers request child associations.
        Query lockQuery = entityManager.createNativeQuery(
                "SELECT id FROM HRMDocument WHERE id = :id FOR UPDATE");
        lockQuery.setParameter("id", Integer.valueOf(id));
        if (lockQuery.getResultList().isEmpty()) {
            return null;
        }
        return entityManager.find(HRMDocument.class, Integer.valueOf(id));
    }

    /**
     * Reads the current {@code reportFile} column directly from the database for repair
     * admission checks, bypassing persistence/query caches with a short bounded timeout.
     *
     * @param id int HRM document ID
     * @return String current {@code reportFile} value, or {@code null} when no row exists
     */
    public String reportFileForRepair(int id) {
        Query query = entityManager.createNativeQuery(
                "SELECT reportFile FROM HRMDocument WHERE id = :id");
        applyLiveRepairProbeHints(query);
        query.setParameter("id", Integer.valueOf(id));
        query.setMaxResults(1);
        List<?> rows = query.getResultList();
        if (rows.isEmpty() || rows.get(0) == null) {
            return null;
        }
        return rows.get(0).toString();
    }

    /**
     * Executes a lightweight cache-bypassing, short-timeout probe against {@code HRMDocument}
     * to verify database and transaction admission even when the table is empty.
     */
    public void requireRepairAdmission() {
        Query query = entityManager.createNativeQuery("SELECT id FROM HRMDocument");
        applyLiveRepairProbeHints(query);
        query.setMaxResults(1);
        query.getResultList();
    }

    /**
     * Queries root HRM documents for the DataTables HRM inbox with strict sort-column
     * allowlisting and non-duplicating provider/demographic filters. The provider and sign-off filters
     * match when any version of the report satisfies them.
     *
     * @param providerNo           String optional provider number filter (ignored when {@code providerUnmatched} is true)
     * @param providerUnmatched    boolean when {@code true}, restricts to unclaimed ({@code "-1"}) provider routing
     * @param noSignOff            boolean when {@code true} and {@code providerUnmatched} is {@code false}, requires {@code signedOff = 0}
     * @param demographicUnmatched boolean when {@code true}, restricts to documents without demographic links
     * @param start                int zero-based page offset
     * @param length               int maximum rows to return
     * @param orderColumn          String optional sort key validated against the strict allowlist
     * @param orderDirection       String optional sort direction ({@code ASC} or {@code DESC})
     * @return List of distinct matching root {@link HRMDocument} rows
     */
    public List<HRMDocument> query(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {
        StringBuilder jpql = new StringBuilder("SELECT d.id FROM HRMDocument d WHERE ");
        appendInboxPredicates(jpql, providerNo, providerUnmatched, noSignOff, demographicUnmatched);
        appendSafeOrderBy(jpql, orderColumn, orderDirection);

        TypedQuery<Integer> query = entityManager.createQuery(jpql.toString(), Integer.class);
        bindInboxParameters(query, providerNo, providerUnmatched);
        if (start > 0) {
            query.setFirstResult(start);
        }
        if (length > 0) {
            query.setMaxResults(length);
        }
        // Page before fetching collections. The three queries hydrate the same managed
        // roots for detached access checks, routing and classification, without multiplying
        // each provider by each demographic and each subclass in one result set.
        List<Integer> ids = query.getResultList();
        Map<Integer, HRMDocument> byId = new HashMap<>();
        for (HRMDocument document : findByIds(ids)) {
            byId.put(document.getId(), document);
        }
        for (List<Integer> batch : Lists.partition(ids, ID_BATCH_SIZE)) {
            entityManager.createQuery("""
                    SELECT d FROM HRMDocument d LEFT JOIN FETCH d.matchedDemographics WHERE d.id IN :ids
                    """, HRMDocument.class).setParameter("ids", batch).getResultList();
            entityManager.createQuery("""
                    SELECT d FROM HRMDocument d LEFT JOIN FETCH d.matchedProviders WHERE d.id IN :ids
                    """, HRMDocument.class).setParameter("ids", batch).getResultList();
        }
        // findByIds orders by primary key. Restore the requested inbox order.
        return ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
    }

    /**
     * Counts distinct root HRM documents matching the exact filter criteria of {@link #query}.
     *
     * @param providerNo           String optional provider number filter
     * @param providerUnmatched    boolean unclaimed provider filter
     * @param noSignOff            boolean unsigned filter
     * @param demographicUnmatched boolean unlinked patient filter
     * @param start                int unused paging offset retained for signature parity
     * @param length               int unused paging limit retained for signature parity
     * @param orderColumn          String ignored for count (validated only for safety)
     * @param orderDirection       String ignored for count (validated only for safety)
     * @return long count of distinct matching root {@link HRMDocument} rows
     */
    public long queryForCount(
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched,
            int start,
            int length,
            String orderColumn,
            String orderDirection) {
        StringBuilder jpql = new StringBuilder("SELECT COUNT(d.id) FROM HRMDocument d WHERE ");
        appendInboxPredicates(jpql, providerNo, providerUnmatched, noSignOff, demographicUnmatched);

        TypedQuery<Long> query = entityManager.createQuery(jpql.toString(), Long.class);
        bindInboxParameters(query, providerNo, providerUnmatched);
        Long count = query.getSingleResult();
        return count == null ? 0L : count.longValue();
    }

    /**
     * Finds child report versions linked to the specified root {@code parentReportId},
     * ordered deterministically by primary key ascending.
     *
     * @param parentReportId Integer root report ID
     * @return List of child {@link HRMDocument} records ordered by {@code id ASC}
     */
    public List<HRMDocument> findChildrenOfParent(Integer parentReportId) {
        if (parentReportId == null || parentReportId.intValue() <= 0) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d WHERE d.parentReport = :parentId ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("parentId", parentReportId);
        return query.getResultList();
    }

    /**
     * The later versions of a report without loading them, for a change that locks each one with
     * {@link #findForUpdate(int)} first: a report that is loaded already would keep what it held before the lock.
     *
     * @param parentReportId Integer the first version
     * @return List of ids, the oldest first
     */
    public List<Integer> findChildIdsOfParent(Integer parentReportId) {
        return entityManager.createQuery(
                "SELECT d.id FROM HRMDocument d WHERE d.parentReport = :parentId ORDER BY d.id ASC", Integer.class)
                .setParameter("parentId", parentReportId)
                .getResultList();
    }

    /**
     * Finds HRM documents matching {@code reportLessDemographicInfoHash}, ordered by {@code id ASC}.
     *
     * @param hash String demographic-excluded report hash
     * @return List of matching {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findByNonDemographicHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d WHERE d.reportLessDemographicInfoHash = :hash ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("hash", hash);
        return query.getResultList();
    }

    /**
     * Finds root HRM documents ({@code parentReport IS NULL OR parentReport <= 0}) matching
     * {@code reportLessDemographicInfoHash}, ordered by {@code id ASC}.
     *
     * @param hash String demographic-excluded report hash
     * @return List of matching root {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findRootReportsByNonDemographicHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d "
                        + "WHERE d.reportLessDemographicInfoHash = :hash "
                        + "AND (d.parentReport IS NULL OR d.parentReport <= 0) "
                        + "ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("hash", hash);
        return query.getResultList();
    }

    /**
     * Finds HRM documents matching {@code reportLessTransactionInfoHash}, ordered by {@code id ASC}.
     *
     * @param hash String transaction-excluded report hash
     * @return List of matching {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findByTransactionFreeHash(String hash) {
        if (hash == null || hash.isBlank()) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d WHERE d.reportLessTransactionInfoHash = :hash ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("hash", hash);
        return query.getResultList();
    }

    /**
     * Finds HRM documents matching source facility, source report number, and report date,
     * ordered by {@code id ASC}.
     *
     * @param sourceFacility         String sending facility identifier
     * @param sourceFacilityReportNo String facility report number
     * @param reportDate             Date clinical report date
     * @return List of matching {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findByFacilityReportKey(
            String sourceFacility, String sourceFacilityReportNo, Date reportDate) {
        if (sourceFacility == null || sourceFacilityReportNo == null || reportDate == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d "
                        + "WHERE d.sourceFacility = :facility "
                        + "AND d.sourceFacilityReportNo = :reportNo "
                        + "AND d.reportDate = :reportDate "
                        + "ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("facility", sourceFacility);
        query.setParameter("reportNo", sourceFacilityReportNo);
        query.setParameter("reportDate", reportDate);
        return query.getResultList();
    }

    /**
     * Finds HRM documents matching a sending facility and facility report number regardless of
     * {@code reportDate}, allowing callers to resolve amended versions whose report timestamp
     * drifted while enforcing patient-level scoping in application code.
     *
     * @param sourceFacility         String sending facility identifier
     * @param sourceFacilityReportNo String sending facility report number
     * @return List of matching {@link HRMDocument} rows ordered by {@code id ASC}
     */
    public List<HRMDocument> findByFacilityAndReportNo(
            String sourceFacility, String sourceFacilityReportNo) {
        if (sourceFacility == null || sourceFacility.isBlank()
                || sourceFacilityReportNo == null || sourceFacilityReportNo.isBlank()) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocument> query = entityManager.createQuery(
                "SELECT d FROM HRMDocument d "
                        + "WHERE d.sourceFacility = :facility "
                        + "AND d.sourceFacilityReportNo = :reportNo "
                        + "ORDER BY d.id ASC",
                HRMDocument.class);
        query.setParameter("facility", sourceFacility);
        query.setParameter("reportNo", sourceFacilityReportNo);
        query.setMaxResults(50);
        return query.getResultList();
    }

    /**
     * A stored report that shares its facility and facility report number with another report of the
     * same inbox view, once per patient it is filed to.
     *
     * @param documentId    int HRM document ID
     * @param reportFile    String stored XML file name
     * @param demographicNo int patient the report is filed to
     * @param originalId    int first version the report is linked to, or its own ID when it has none
     * @param independent   boolean whether only that link, not the report number, names its other versions
     */
    public record VersionCandidate(int documentId, String reportFile, int demographicNo, int originalId,
            boolean independent) {
    }

    /**
     * Finds the reports of an inbox view that may be versions of one another. Which one is newest, and
     * often whether they are versions at all, only the report file says, so the caller decides that.
     *
     * <p>A provider's view holds the reports routed to that provider. The unclaimed view also returns
     * the versions other providers hold, because a claimed newer version replaces an unclaimed
     * older one. Reports filed to no patient are left out: they are never versions of one another.</p>
     *
     * @param providerNo String provider number, {@code "-1"} for unclaimed, null or {@code "%"} for any
     * @param signedOff  Integer 0 or 1 to leave out reports with no version in that sign-off state;
     *                   null or any other value for all
     * @return List of {@link VersionCandidate} rows ordered by document ID
     */
    public List<VersionCandidate> findVersionCandidates(String providerNo, Integer signedOff) {
        boolean unclaimed = UNCLAIMED_PROVIDER_NO.equals(providerNo);
        boolean oneProvider = providerNo != null && !unclaimed && !"%".equals(providerNo);
        boolean oneState = signedOff != null && (signedOff.intValue() == 0 || signedOff.intValue() == 1);

        // The routing tables store the document ID as text: joining from them to HRMDocument uses its
        // primary key, joining the other way would scan them once per report.
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT d.id AS documentId, d.reportFile AS reportFile, l.demographicNo AS demographicNo, "
                        + "CASE WHEN d.parentReport > 0 THEN d.parentReport ELSE d.id END AS originalId, "
                        + "CASE WHEN d.independent THEN 1 ELSE 0 END AS independent "
                        + "FROM HRMDocumentToProvider r "
                        + "JOIN HRMDocument d ON d.id = r.hrmDocumentId "
                        + "JOIN HRMDocumentToDemographic l ON l.hrmDocumentId = r.hrmDocumentId "
                        + "LEFT JOIN (SELECT v.sourceFacility, v.sourceFacilityReportNo "
                        + "FROM HRMDocumentToProvider p JOIN HRMDocument v ON v.id = p.hrmDocumentId "
                        + "WHERE LENGTH(v.sourceFacility) > 0 AND LENGTH(v.sourceFacilityReportNo) > 0");
        if (oneProvider) {
            sql.append(" AND p.providerNo = :providerNo");
        }
        sql.append(" GROUP BY v.sourceFacility, v.sourceFacilityReportNo HAVING COUNT(DISTINCT v.id) > 1");
        appendVersionClusterFilter(sql, unclaimed, oneState);
        sql.append(") g ON g.sourceFacility = d.sourceFacility "
                + "AND g.sourceFacilityReportNo = d.sourceFacilityReportNo "
                + "LEFT JOIN (SELECT CASE WHEN v.parentReport > 0 THEN v.parentReport ELSE v.id END AS originalId "
                + "FROM HRMDocumentToProvider p JOIN HRMDocument v ON v.id = p.hrmDocumentId "
                + "WHERE (v.parentReport > 0 OR v.id IN (SELECT ch.parentReport FROM HRMDocument ch WHERE ch.parentReport > 0))");
        if (oneProvider) {
            sql.append(" AND p.providerNo = :providerNo");
        }
        sql.append(" GROUP BY CASE WHEN v.parentReport > 0 THEN v.parentReport ELSE v.id END "
                + "HAVING COUNT(DISTINCT v.id) > 1");
        appendVersionClusterFilter(sql, unclaimed, oneState);
        sql.append(") c ON c.originalId = CASE WHEN d.parentReport > 0 THEN d.parentReport ELSE d.id END "
                + "WHERE l.demographicNo IS NOT NULL "
                + "AND TRIM(CONCAT('', l.demographicNo)) REGEXP '^[0]*[1-9][0-9]*$' "
                + "AND (g.sourceFacility IS NOT NULL OR c.originalId IS NOT NULL)");
        if (oneProvider) {
            sql.append(" AND r.providerNo = :providerNo");
        }
        sql.append(" ORDER BY documentId");

        // nosemgrep: java.lang.security.audit.formatted-sql-string.formatted-sql-string -- fixed clauses only; both values are bound below.
        Query query = entityManager.createNativeQuery(sql.toString(), Tuple.class);
        if (oneProvider || unclaimed) {
            query.setParameter("providerNo", providerNo);
        }
        if (oneState) {
            query.setParameter("signedOff", signedOff);
        }
        List<VersionCandidate> candidates = new ArrayList<>();
        for (Object row : query.getResultList()) {
            Tuple tuple = (Tuple) row;
            Integer demographicNo = parsePositiveDemographicNo(tuple.get("demographicNo"));
            if (demographicNo == null) {
                continue;
            }
            candidates.add(new VersionCandidate(
                    ((Number) tuple.get("documentId")).intValue(),
                    (String) tuple.get("reportFile"),
                    demographicNo,
                    ((Number) tuple.get("originalId")).intValue(),
                    ((Number) tuple.get("independent")).intValue() == 1));
        }
        return candidates;
    }

    private static void appendVersionClusterFilter(StringBuilder sql, boolean unclaimed, boolean oneState) {
        if (unclaimed || oneState) {
            sql.append(" AND SUM(CASE WHEN 1 = 1");
            if (unclaimed) {
                sql.append(" AND p.providerNo = :providerNo");
            }
            if (oneState) {
                sql.append(" AND p.signedOff = :signedOff");
            }
            sql.append(" THEN 1 ELSE 0 END) > 0");
        }
    }

    /**
     * Parses a positive chart demographic number from the legacy text/numeric column without throwing
     * on corrupt non-numeric values.
     */
    static Integer parsePositiveDemographicNo(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number number) {
            long value = number.longValue();
            return value > 0 && value <= Integer.MAX_VALUE ? (int) value : null;
        }
        String text = raw.toString().trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            int value = Integer.parseInt(text);
            return value > 0 ? value : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static void applyLiveRepairProbeHints(Query query) {
        query.setHint("jakarta.persistence.cache.retrieveMode", CacheRetrieveMode.BYPASS);
        query.setHint("jakarta.persistence.cache.storeMode", CacheStoreMode.BYPASS);
        query.setHint("org.hibernate.cacheable", Boolean.FALSE);
        query.setHint("jakarta.persistence.query.timeout", Integer.valueOf(REPAIR_PROBE_TIMEOUT_MS));
    }

    private static void appendInboxPredicates(
            StringBuilder jpql,
            String providerNo,
            boolean providerUnmatched,
            boolean noSignOff,
            boolean demographicUnmatched) {
        jpql.append("(d.parentReport IS NULL OR d.parentReport <= 0)");

        if (demographicUnmatched) {
            jpql.append(" AND NOT EXISTS (SELECT dd.id FROM HRMDocumentToDemographic dd WHERE dd.hrmDocumentId = d.id)");
        }

        if (providerUnmatched) {
            jpql.append(" AND ").append(ORIGINAL_OF_A_ROUTED_VERSION)
                    .append(" AND dp.providerNo = :unclaimedProviderNo)");
        } else if (providerNo != null || noSignOff) {
            jpql.append(" AND ").append(ORIGINAL_OF_A_ROUTED_VERSION);
            if (providerNo != null) {
                jpql.append(" AND dp.providerNo = :providerNo");
            }
            if (noSignOff) {
                jpql.append(" AND dp.signedOff = 0");
            }
            jpql.append(')');
        }
    }

    private static void bindInboxParameters(TypedQuery<?> query, String providerNo, boolean providerUnmatched) {
        if (providerUnmatched) {
            query.setParameter("unclaimedProviderNo", UNCLAIMED_PROVIDER_NO);
        } else if (providerNo != null) {
            query.setParameter("providerNo", providerNo);
        }
    }

    private static void appendSafeOrderBy(StringBuilder jpql, String orderColumn, String orderDirection) {
        if (orderColumn == null || orderColumn.isBlank()) {
            return;
        }
        String mappedColumn = ALLOWED_SORT_COLUMNS.get(orderColumn.trim());
        if (mappedColumn == null) {
            logger.warn("Ignoring disallowed HRMDocument sort column: {}", LogSafe.sanitize(orderColumn));
            return;
        }
        String normalizedDir;
        if (orderDirection == null || orderDirection.isBlank()) {
            normalizedDir = "ASC";
        } else {
            String upper = orderDirection.trim().toUpperCase(Locale.ROOT);
            if (!"ASC".equals(upper) && !"DESC".equals(upper)) {
                logger.warn("Ignoring disallowed HRMDocument sort direction: {}", LogSafe.sanitize(orderDirection));
                return;
            }
            normalizedDir = upper;
        }
        jpql.append(" ORDER BY ").append(mappedColumn).append(' ').append(normalizedDir).append(", d.id ASC");
    }
}
