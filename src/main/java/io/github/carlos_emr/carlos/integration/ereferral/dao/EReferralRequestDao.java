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
import jakarta.persistence.LockModeType;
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
        return findExactServiceRequest(fhirServiceRequestId, LockModeType.NONE);
    }

    public Optional<EReferralRequest> findByFhirServiceRequestIdForUpdate(String fhirServiceRequestId) {
        return findExactServiceRequest(fhirServiceRequestId, LockModeType.PESSIMISTIC_WRITE);
    }

    /**
     * Checks the Ontario unique index before an ADD. Its case- and accent-insensitive collation
     * can match a different FHIR ID, which the caller must distinguish from an idempotent ADD.
     *
     * @param fhirServiceRequestId proposed ServiceRequest ID
     * @return existing request that would prevent inserting the proposed ID, if any
     */
    public Optional<EReferralRequest> findServiceRequestIdCollisionForAdd(String fhirServiceRequestId) {
        return findServiceRequestCandidate(fhirServiceRequestId, LockModeType.NONE);
    }

    private Optional<EReferralRequest> findExactServiceRequest(String fhirServiceRequestId, LockModeType lockMode) {
        return findServiceRequestCandidate(fhirServiceRequestId, lockMode)
                .filter(row -> fhirServiceRequestId.equals(row.getFhirServiceRequestId()));
    }

    private Optional<EReferralRequest> findServiceRequestCandidate(String fhirServiceRequestId, LockModeType lockMode) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralRequest> query = entityManager.createQuery(
                "SELECT r FROM EReferralRequest r WHERE r.fhirServiceRequestId = :srId",
                EReferralRequest.class);
        query.setParameter("srId", fhirServiceRequestId);
        if (lockMode != LockModeType.NONE) {
            query.setLockMode(lockMode);
        }
        return Optional.ofNullable(query.getSingleResultOrNull());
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
     * @param identifier    String optional placer value. Only patient-bound lookups also accept the logical ID.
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
            // MariaDB's collation can equate distinct identifiers. Check the original values
            // before pagination and stop once the requested exact matches have been read.
            try (var candidates = query.getResultStream()) {
                return candidates.filter(row -> identifier.equals(row.getPlacerIdentifier())
                                || (demographicNo != null && identifier.equals(row.getFhirServiceRequestId())))
                        .skip(Math.max(0, offset))
                        .limit(maxResults > 0 ? maxResults : Long.MAX_VALUE)
                        .toList();
            }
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
     * @param identifier    String optional placer value. Only patient-bound lookups also accept the logical ID.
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
            // Match the R4 projection before counting or paging. The revoked flag above
            // always excludes erased orders, including from a search for closed requests.
            var stored = cb.lower(cb.trim(root.<String>get("status")));
            predicates.add(switch (status) {
                case "on-hold" -> stored.in("on-hold", "data-correction-pending");
                case "revoked" -> stored.in("revoked", "rejected");
                case "data-correction-pending", "rejected" -> cb.disjunction();
                default -> cb.equal(stored, status);
            });
        }
        if (taskStatus != null) {
            predicates.add(cb.equal(cb.lower(root.get("taskStatus")), taskStatus));
        }
        if (workflowKind != null) {
            predicates.add(cb.equal(cb.lower(root.get("workflowKind")), workflowKind));
        }
        if (identifier != null) {
            // A logical ID on one chart may equal a placer value on another chart.
            var placer = cb.equal(root.get("placerIdentifier"), identifier);
            predicates.add(demographicNo == null ? placer
                    : cb.or(placer, cb.equal(root.get("fhirServiceRequestId"), identifier)));
        }
        return predicates;
    }

    public int convertToReferralIfActive(String fhirServiceRequestId, String actorUser, LocalDateTime now) {
        if (fhirServiceRequestId == null || fhirServiceRequestId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralRequest r "
                                + "SET r.workflowKind = :kind, r.inPersonVisitRequired = TRUE, "
                                + "r.lastUpdateUser = :actor, r.lastUpdateDate = :now "
                                + "WHERE r.fhirServiceRequestId = :srId AND r.revoked = FALSE "
                                + "AND r.workflowKind = :econsult "
                                + "AND r.status NOT IN ('completed', 'rejected', 'revoked', 'entered-in-error')")
                .setParameter("kind", EReferralRequest.WORKFLOW_EREFERRAL)
                .setParameter("econsult", EReferralRequest.WORKFLOW_ECONSULT)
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
                                + "SET r.status = COALESCE(r.statusAfterCorrection, "
                                + "CASE WHEN r.taskStatus = 'on-hold' THEN 'on-hold' ELSE 'active' END), "
                                + "r.statusAfterCorrection = NULL, r.lastUpdateUser = :actor, r.lastUpdateDate = :now "
                                + "WHERE r.fhirServiceRequestId = :srId AND r.revoked = FALSE "
                                + "AND r.status = 'data-correction-pending'")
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
                                + "SET r.payloadJson = NULL, r.reconciliationHcn = NULL, "
                                + "r.revoked = TRUE, r.revokedAt = :revokedAt, "
                                + "r.status = :status, r.taskStatus = :taskStatus, r.statusAfterCorrection = NULL, "
                                + "r.inPersonVisitRequired = FALSE, "
                                + "r.lastUpdateUser = :actor, r.lastUpdateDate = :revokedAt "
                                + "WHERE r.id = :id AND r.revoked = FALSE")
                .setParameter("revokedAt", revokedAt)
                .setParameter("status", EReferralRequest.STATUS_REVOKED)
                .setParameter("taskStatus", "cancelled")
                .setParameter("actor", actorUser)
                .setParameter("id", requestId)
                .executeUpdate();
    }
}
