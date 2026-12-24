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

    /**
     * Reads work queue rows from the most recently changed to the oldest, either the open referrals
     * or the closed (completed or revoked) ones. The id settles the order of rows changed at the
     * same time, so the place of the last row read is enough to continue after it.
     *
     * @param demographicNo Integer optional patient filter
     * @param closed        boolean whether to read the closed referrals instead of the open ones
     * @param changedBefore LocalDateTime last change of the row to continue after, or {@code null} to start
     * @param afterId       Long id of the row to continue after, or {@code null} to start
     * @param maxResults    int maximum rows to return
     * @return List the next rows, fewer than {@code maxResults} only when there are no more
     */
    public List<EReferralRequest> findForWorkqueue(
            Integer demographicNo, boolean closed, LocalDateTime changedBefore, Long afterId, int maxResults) {
        boolean continued = changedBefore != null && afterId != null;
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE "
                        + (closed ? "" : "NOT ")
                        + "(r.revoked = TRUE OR LOWER(r.status) IN ('completed', 'revoked'))"
                        + (demographicNo != null ? " AND r.demographicNo = :demoNo" : "")
                        + (continued ? " AND (r.lastUpdateDate < :changed"
                                + " OR (r.lastUpdateDate = :changed AND r.id < :afterId))" : "")
                        + " ORDER BY r.lastUpdateDate DESC, r.id DESC",
                EReferralRequest.class);
        if (demographicNo != null) {
            query.setParameter("demoNo", demographicNo);
        }
        if (continued) {
            query.setParameter("changed", changedBefore);
            query.setParameter("afterId", afterId);
        }
        query.setMaxResults(maxResults);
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
        jakarta.persistence.criteria.CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        jakarta.persistence.criteria.CriteriaQuery<EReferralRequest> cq = cb.createQuery(EReferralRequest.class);
        jakarta.persistence.criteria.Root<EReferralRequest> root = cq.from(EReferralRequest.class);
        List<jakarta.persistence.criteria.Predicate> predicates = buildActivePredicates(
                cb, root, demographicNo, status, taskStatus, workflowKind, identifier);
        cq.select(root)
                .where(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]))
                .orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
        TypedQuery<EReferralRequest> query = entityManager.createQuery(cq);
        if (identifier != null) {
            // Post-filter in Java for exact case- and accent-sensitive matching under MariaDB utf8mb4_general_ci.
            List<EReferralRequest> candidates = query.getResultList();
            List<EReferralRequest> exact = new java.util.ArrayList<>();
            for (EReferralRequest row : candidates) {
                if (identifier.equals(row.getPlacerIdentifier())
                        || identifier.equals(row.getFhirServiceRequestId())) {
                    exact.add(row);
                }
            }
            int from = Math.max(0, Math.min(offset, exact.size()));
            int to = maxResults > 0 ? Math.min(from + maxResults, exact.size()) : exact.size();
            return exact.subList(from, to);
        }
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
        if (identifier != null) {
            return searchActive(demographicNo, status, taskStatus, workflowKind, identifier, 0, 0).size();
        }
        jakarta.persistence.criteria.CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        jakarta.persistence.criteria.CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        jakarta.persistence.criteria.Root<EReferralRequest> root = cq.from(EReferralRequest.class);
        List<jakarta.persistence.criteria.Predicate> predicates = buildActivePredicates(
                cb, root, demographicNo, status, taskStatus, workflowKind, null);
        cq.select(cb.count(root)).where(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        Long count = entityManager.createQuery(cq).getSingleResult();
        return count != null ? count : 0L;
    }

    private static List<jakarta.persistence.criteria.Predicate> buildActivePredicates(
            jakarta.persistence.criteria.CriteriaBuilder cb,
            jakarta.persistence.criteria.Root<EReferralRequest> root,
            Integer demographicNo,
            String status,
            String taskStatus,
            String workflowKind,
            String identifier) {
        List<jakarta.persistence.criteria.Predicate> predicates = new java.util.ArrayList<>();
        predicates.add(cb.isFalse(root.get("revoked")));
        if (demographicNo != null) {
            predicates.add(cb.equal(root.get("demographicNo"), demographicNo));
        }
        if (status != null) {
            predicates.add(cb.equal(cb.lower(root.get("status")), status));
        }
        if (taskStatus != null) {
            predicates.add(cb.equal(cb.lower(root.get("taskStatus")), taskStatus));
        }
        if (workflowKind != null) {
            predicates.add(cb.equal(cb.lower(root.get("workflowKind")), workflowKind));
        }
        if (identifier != null) {
            predicates.add(cb.or(
                    cb.equal(root.get("placerIdentifier"), identifier),
                    cb.equal(root.get("fhirServiceRequestId"), identifier)));
        }
        return predicates;
    }

    public Optional<EReferralRequest> findByFhirServiceRequestIdForUpdate(String fhirServiceRequestId) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.fhirServiceRequestId = :srId",
                EReferralRequest.class);
        query.setParameter("srId", fhirServiceRequestId);
        query.setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        List<EReferralRequest> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    /**
     * Turns an eConsult into an eReferral. Its status does not matter: the wish to see the patient normally follows
     * the completed consult.
     *
     * @return int 1 when converted, 0 when the row is missing, revoked or not an eConsult
     */
    public int convertToReferralIfActive(String fhirServiceRequestId, String actorUser, LocalDateTime now) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralRequest r "
                                + "SET r.workflowKind = :kind, r.lastUpdateUser = :actor, r.lastUpdateDate = :now "
                                + "WHERE r.fhirServiceRequestId = :srId AND r.revoked = FALSE "
                                + "AND r.workflowKind = :consult")
                .setParameter("kind", EReferralRequest.WORKFLOW_EREFERRAL)
                .setParameter("consult", EReferralRequest.WORKFLOW_ECONSULT)
                .setParameter("actor", actorUser)
                .setParameter("now", now)
                .setParameter("srId", fhirServiceRequestId)
                .executeUpdate();
    }

    public int reconcileCorrectionIfActive(String fhirServiceRequestId, String actorUser, LocalDateTime now) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralRequest r "
                                + "SET r.status = :status, r.lastUpdateUser = :actor, r.lastUpdateDate = :now "
                                + "WHERE r.fhirServiceRequestId = :srId AND r.revoked = FALSE")
                .setParameter("status", "active")
                .setParameter("actor", actorUser)
                .setParameter("now", now)
                .setParameter("srId", fhirServiceRequestId)
                .executeUpdate();
    }

    public int erasePayloadOnRevocation(Long requestId, LocalDateTime revokedAt, String actorUser) {
        if (requestId == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralRequest r "
                                + "SET r.payloadJson = NULL, r.appointmentsJson = NULL, "
                                + "r.revoked = TRUE, r.revokedAt = :revokedAt, "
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
