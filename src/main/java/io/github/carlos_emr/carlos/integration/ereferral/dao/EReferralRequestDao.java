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
package io.github.carlos_emr.carlos.integration.ereferral.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * JPA DAO for {@link EReferralRequest} rows stored in {@code ereferral_request}.
 *
 * @since 2026-12-21
 */
public class EReferralRequestDao extends AbstractDaoImpl<EReferralRequest> {

    public EReferralRequestDao() {
        super(EReferralRequest.class);
    }

    public Optional<EReferralRequest> findByFhirServiceRequestId(String fhirServiceRequestId) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.fhirServiceRequestId = :srId",
                EReferralRequest.class);
        query.setParameter("srId", fhirServiceRequestId);
        List<EReferralRequest> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public Optional<EReferralRequest> findByConsultationRequestId(Integer consultationRequestId) {
        if (consultationRequestId == null) {
            return Optional.empty();
        }
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.consultationRequestId = :consultId ORDER BY r.id DESC",
                EReferralRequest.class);
        query.setParameter("consultId", consultationRequestId);
        query.setMaxResults(1);
        List<EReferralRequest> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralRequest> findByDemographicNo(int demographicNo, int maxResults) {
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.demographicNo = :demoNo ORDER BY r.createdAt DESC",
                EReferralRequest.class);
        query.setParameter("demoNo", demographicNo);
        if (maxResults > 0) {
            query.setMaxResults(maxResults);
        }
        return query.getResultList();
    }

    public List<EReferralRequest> findByProviderNo(String providerNo, int maxResults) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.providerNo = :providerNo ORDER BY r.createdAt DESC",
                EReferralRequest.class);
        query.setParameter("providerNo", providerNo);
        if (maxResults > 0) {
            query.setMaxResults(maxResults);
        }
        return query.getResultList();
    }

    public List<EReferralRequest> findRecent(int maxResults) {
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r ORDER BY r.lastUpdateDate DESC",
                EReferralRequest.class);
        query.setMaxResults(Math.max(1, Math.min(maxResults, 200)));
        return query.getResultList();
    }

    /**
     * Searches non-revoked {@link EReferralRequest} rows with all FHIR search predicates applied in
     * SQL before offset/limit pagination, so older records past 100 rows remain searchable and
     * reachable across pages.
     *
     * @param demographicNo Integer optional patient demographic number filter
     * @param status        String optional lower-case ServiceRequest status filter
     * @param taskStatus    String optional lower-case Task status filter
     * @param workflowKind  String optional lower-case workflow kind filter
     * @param identifier    String optional placer identifier or FHIR ServiceRequest id filter
     * @param offset        int zero-based result offset
     * @param maxResults    int maximum rows to return ({@code <= 0} returns all matching rows)
     * @return List matching non-revoked {@link EReferralRequest} rows
     */
    public List<EReferralRequest> searchActive(
            Integer demographicNo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier,
            int offset,
            int maxResults) {
        String jpql = buildActiveWhereClause(
                "SELECT r FROM EReferralRequest r WHERE r.revoked = FALSE",
                demographicNo, status, taskStatus, workflowKind, identifier)
                + " ORDER BY r.createdAt DESC, r.id DESC";
        TypedQuery<EReferralRequest> query = entityManager.createQuery(jpql, EReferralRequest.class);
        bindActiveSearchParams(query, demographicNo, status, taskStatus, workflowKind, identifier);
        if (offset > 0) {
            query.setFirstResult(offset);
        }
        if (maxResults > 0) {
            query.setMaxResults(maxResults);
        }
        return query.getResultList();
    }

    /**
     * Counts non-revoked {@link EReferralRequest} rows matching the given FHIR search predicates.
     *
     * @param demographicNo Integer optional patient demographic number filter
     * @param status        String optional lower-case ServiceRequest status filter
     * @param taskStatus    String optional lower-case Task status filter
     * @param workflowKind  String optional lower-case workflow kind filter
     * @param identifier    String optional placer identifier or FHIR ServiceRequest id filter
     * @return long total matching non-revoked rows
     */
    public long countActive(
            Integer demographicNo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier) {
        String jpql = buildActiveWhereClause(
                "SELECT COUNT(r) FROM EReferralRequest r WHERE r.revoked = FALSE",
                demographicNo, status, taskStatus, workflowKind, identifier);
        TypedQuery<Long> query = entityManager.createQuery(jpql, Long.class);
        bindActiveSearchParams(query, demographicNo, status, taskStatus, workflowKind, identifier);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    private static String buildActiveWhereClause(
            String prefix,
            Integer demographicNo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier) {
        StringBuilder sb = new StringBuilder(prefix);
        if (demographicNo != null) {
            sb.append(" AND r.demographicNo = :demoNo");
        }
        if (status != null) {
            sb.append(" AND LOWER(r.status) = :status");
        }
        if (taskStatus != null) {
            sb.append(" AND LOWER(r.taskStatus) = :taskStatus");
        }
        if (workflowKind != null) {
            sb.append(" AND LOWER(r.workflowKind) = :workflowKind");
        }
        if (identifier != null) {
            sb.append(" AND (r.placerIdentifier = :identifier OR r.fhirServiceRequestId = :identifier)");
        }
        return sb.toString();
    }

    private static void bindActiveSearchParams(
            TypedQuery<?> query,
            Integer demographicNo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier) {
        if (demographicNo != null) {
            query.setParameter("demoNo", demographicNo);
        }
        if (status != null) {
            query.setParameter("status", status);
        }
        if (taskStatus != null) {
            query.setParameter("taskStatus", taskStatus);
        }
        if (workflowKind != null) {
            query.setParameter("workflowKind", workflowKind);
        }
        if (identifier != null) {
            query.setParameter("identifier", identifier);
        }
    }

    public int erasePayloadOnRevocation(Long requestId, LocalDateTime revokedAt, String actorUser) {
        if (requestId == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralRequest r "
                                + "SET r.payloadJson = NULL, r.revoked = TRUE, r.revokedAt = :revokedAt, "
                                + "r.status = :status, r.taskStatus = :taskStatus, "
                                + "r.lastUpdateUser = :actor, r.lastUpdateDate = :revokedAt "
                                + "WHERE r.id = :id")
                .setParameter("revokedAt", revokedAt)
                .setParameter("status", EReferralRequest.STATUS_REVOKED)
                .setParameter("taskStatus", "cancelled")
                .setParameter("actor", actorUser)
                .setParameter("id", requestId)
                .executeUpdate();
    }
}
