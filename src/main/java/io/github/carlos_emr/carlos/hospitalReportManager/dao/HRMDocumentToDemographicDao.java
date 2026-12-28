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

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogConst;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository for {@link HRMDocumentToDemographic} patient-to-HRM link rows.
 *
 * @since 2026-12-19
 */
@Repository
public class HRMDocumentToDemographicDao extends AbstractDaoImpl<HRMDocumentToDemographic> {

    /**
     * Constructs the repository bound to {@link HRMDocumentToDemographic}.
     */
    public HRMDocumentToDemographicDao() {
        super(HRMDocumentToDemographic.class);
    }

    /**
     * Executes a Hibernate 7-safe bulk delete of all patient links for {@code hrmDocumentId}
     * without invoking {@code entityManager.remove(...)}.
     *
     * @param hrmDocumentId Integer owning HRM document ID
     * @return int number of deleted link rows
     */
    public int deleteByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return 0;
        }
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToDemographic dd WHERE dd.hrmDocumentId = :hrmDocumentId");
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.executeUpdate();
    }

    /**
     * Returns all HRM links for a patient ordered by clinical report date descending
     * with a deterministic link ID descending tie-breaker.
     *
     * @param demographicNo String numeric patient demographic identifier
     * @return List of {@link HRMDocumentToDemographic} rows
     */
    public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo) {
        Integer parsedDemo = parseIntegerOrNull(demographicNo);
        if (parsedDemo == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT dd FROM HRMDocumentToDemographic dd, HRMDocument d "
                        + "WHERE dd.hrmDocumentId = d.id AND dd.demographicNo = :demographicNo "
                        + "ORDER BY d.reportDate DESC, dd.id DESC",
                HRMDocumentToDemographic.class);
        query.setParameter("demographicNo", parsedDemo);
        return query.getResultList();
    }

    /**
     * Returns all patient links for {@code hrmDocumentId}, ordered by primary key ascending.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @return List of {@link HRMDocumentToDemographic} rows ordered by {@code id ASC}
     */
    public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT dd FROM HRMDocumentToDemographic dd "
                        + "WHERE dd.hrmDocumentId = :hrmDocumentId ORDER BY dd.id ASC",
                HRMDocumentToDemographic.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Batch-loads all patient links for the given {@code hrmDocumentIds}, ordered deterministically
     * by {@code hrmDocumentId ASC, id ASC}.
     *
     * @param hrmDocumentIds Collection of HRM document IDs
     * @return List of {@link HRMDocumentToDemographic} rows
     */
    public List<HRMDocumentToDemographic> findByHrmDocumentIds(Collection<Integer> hrmDocumentIds) {
        if (hrmDocumentIds == null || hrmDocumentIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Integer> distinctIds = hrmDocumentIds.stream().filter(java.util.Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<HRMDocumentToDemographic> results = new java.util.ArrayList<>();
        final int batchSize = 500;
        for (int start = 0; start < distinctIds.size(); start += batchSize) {
            List<Integer> batch = distinctIds.subList(start, Math.min(start + batchSize, distinctIds.size()));
            TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                    "SELECT dd FROM HRMDocumentToDemographic dd WHERE dd.hrmDocumentId IN :ids",
                    HRMDocumentToDemographic.class);
            query.setParameter("ids", batch);
            results.addAll(query.getResultList());
        }
        // MariaDB stores the document ID as text. Order the mapped numbers so links for
        // "012" and "12" keep the same first patient as the single-document lookup.
        results.sort(Comparator.comparing(HRMDocumentToDemographic::getHrmDocumentId)
                .thenComparing(HRMDocumentToDemographic::getId));
        return results;
    }

    /**
     * Tells whether a user took a report out of a patient's chart, by removing it or by moving it to another
     * chart. The link rows only say where the report is now, so the audit log answers this.
     *
     * @param hrmDocumentId Integer HRM document ID
     * @param demographicNo Integer the patient
     * @return boolean {@code true} when the audit log has a row for it
     */
    public boolean wasTakenOutOfChart(Integer hrmDocumentId, Integer demographicNo) {
        if (hrmDocumentId == null || demographicNo == null) {
            return false;
        }
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT l.id FROM OscarLog l WHERE l.contentId = :report AND l.content = :content "
                        + "AND l.demographicId = :chart AND l.action IN (:removed, :moved)",
                Long.class);
        query.setParameter("report", hrmDocumentId.toString());
        query.setParameter("content", LogConst.CON_HRM);
        query.setParameter("chart", demographicNo);
        query.setParameter("removed", LogConst.UNLINK);
        query.setParameter("moved", LogConst.REASSIGN_PATIENT);
        query.setMaxResults(1);
        return !query.getResultList().isEmpty();
    }

    /**
     * Legacy string-parameter overload retained for backward compatibility with callers
     * passing numeric document IDs as strings. Parses to {@link Integer} before querying.
     *
     * @param hrmDocumentId String numeric HRM document ID
     * @return List of {@link HRMDocumentToDemographic} rows, or empty list on invalid input
     * @deprecated Use {@link #findByHrmDocumentId(Integer)} instead.
     */
    @Deprecated
    public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId) {
        Integer parsed = parseIntegerOrNull(hrmDocumentId);
        if (parsed == null) {
            return Collections.emptyList();
        }
        return findByHrmDocumentId(parsed);
    }

    /**
     * Finds HRM document links attached to an eForm instance ({@code EFormDocs.docType = 'H'}
     * and {@code deleted IS NULL}), returning an empty list without querying when {@code fdid}
     * is null, blank, or non-numeric.
     *
     * @param fdid String numeric eForm data ID
     * @return List of attached {@link HRMDocumentToDemographic} rows
     */
    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid) {
        Integer parsedFdid = parseIntegerOrNull(fdid);
        if (parsedFdid == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT dd FROM HRMDocumentToDemographic dd, EFormDocs ef "
                        + "WHERE dd.hrmDocumentId = ef.documentNo "
                        + "AND ef.fdid = :fdid "
                        + "AND ef.docType = 'H' "
                        + "AND ef.deleted IS NULL "
                        + "ORDER BY dd.id ASC",
                HRMDocumentToDemographic.class);
        query.setParameter("fdid", parsedFdid);
        return query.getResultList();
    }

    /**
     * Anti-IDOR ownership filter returning distinct HRM document IDs from {@code hrmDocumentIds}
     * that belong to {@code demographicNo}. Fails closed to an empty list without querying
     * whenever either argument is null or {@code hrmDocumentIds} is empty.
     *
     * @param demographicNo  Integer owning patient demographic ID
     * @param hrmDocumentIds Collection of candidate HRM document IDs
     * @return List of distinct owned HRM document IDs ordered by ID ascending
     */
    public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds) {
        if (demographicNo == null || hrmDocumentIds == null || hrmDocumentIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT DISTINCT dd.hrmDocumentId FROM HRMDocumentToDemographic dd "
                        + "WHERE dd.demographicNo = :demographicNo "
                        + "AND dd.hrmDocumentId IN :ids "
                        + "ORDER BY dd.hrmDocumentId ASC",
                Integer.class);
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("ids", hrmDocumentIds);
        return query.getResultList();
    }

    private static Integer parseIntegerOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
