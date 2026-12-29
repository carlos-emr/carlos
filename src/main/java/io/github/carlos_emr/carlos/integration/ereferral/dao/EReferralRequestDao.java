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
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralRequest;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * JPA DAO for {@link EReferralRequest} rows stored in {@code ereferral_request}.
 *
 * @since 2026-12-21
 */
public class EReferralRequestDao extends AbstractDaoImpl<EReferralRequest> {

    /**
     * The performer answered that the patient needs to be seen, or a clinician here turned the consult into a referral.
     * Both normally happen to a consult whose Task is completed. It counts until the performer reports again, or the
     * one who asked completes the referral. A referral completed before is still open: nobody has seen the answer. The
     * order of Tasks goes by the performer's clock, and that of messages from both sides by their arrival here.
     */
    private static final String STILL_TO_BE_SEEN =
            "(EXISTS (SELECT c.id FROM EReferralCommunication c WHERE c.ereferralRequestId = r.id"
                    + " AND c.senderRole = :answerRole AND c.messageText = 'true'"
                    + " AND (r.taskAppliedAt IS NULL OR COALESCE(c.answerVisibleThrough, c.sentAt) >= r.taskAppliedAt)"
                    + " AND (LOWER(r.status) <> 'completed' OR r.contentAppliedAt IS NULL"
                    + " OR c.lastUpdateDate >= r.contentAppliedAt))"
                    + " OR EXISTS (SELECT m.id FROM EReferralMessageLog m WHERE m.serviceRequestRef = r.fhirServiceRequestId"
                    + " AND m.direction = :outbound AND m.messageHeaderId LIKE :conversion"
                    + " AND (r.taskAppliedAt IS NULL OR m.createdAt >= r.taskAppliedAt)"
                    + " AND (LOWER(r.status) <> 'completed' OR r.contentAppliedAt IS NULL"
                    + " OR m.createdAt >= r.contentAppliedAt)))";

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

    /**
     * Reads work queue rows from the most recently changed to the oldest, either the open referrals
     * or the closed (completed, cancelled or revoked) ones. A referral with a correction that waits for a clinician is
     * open until the decision, and a completed one whose patient still has to be seen until the performer reports
     * again or the one who asked completes it, unless it is revoked. The id settles the order of rows changed at the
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
                        + "(r.revoked = TRUE OR (r.pendingCorrectionAt IS NULL"
                        + " AND (LOWER(r.status) = 'revoked' OR ((LOWER(r.status) = 'completed'"
                        + " OR COALESCE(LOWER(r.taskStatus), '') IN ('cancelled', 'completed'))"
                        + " AND NOT " + STILL_TO_BE_SEEN + "))))"
                        + (demographicNo != null ? " AND r.demographicNo = :demoNo" : "")
                        + (continued ? " AND (r.lastUpdateDate < :changed"
                                + " OR (r.lastUpdateDate = :changed AND r.id < :afterId))" : "")
                        + " ORDER BY r.lastUpdateDate DESC, r.id DESC",
                EReferralRequest.class);
        query.setParameter("answerRole", EReferralCommunicationDao.ROLE_NEEDS_TO_BE_SEEN);
        query.setParameter("outbound", EReferralMessageLog.DIRECTION_OUTBOUND);
        query.setParameter("conversion", EReferralMessageLog.CONVERSION_HEADER_PREFIX + "%");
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
     * Searches the referrals that are not revoked, the newest first. All criteria are applied before the page is
     * cut, so older referrals stay reachable.
     *
     * @param wanted     EReferralRequestCriteria what the referrals must match
     * @param offset     int zero-based result offset
     * @param maxResults int maximum rows to return ({@code <= 0} returns all matching rows)
     * @return List matching {@link EReferralRequest} rows
     */
    public List<EReferralRequest> searchActive(EReferralRequestCriteria wanted, int offset, int maxResults) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<EReferralRequest> cq = cb.createQuery(EReferralRequest.class);
        Root<EReferralRequest> root = cq.from(EReferralRequest.class);
        cq.select(root)
                .where(buildActivePredicates(cb, root, wanted))
                .orderBy(cb.desc(root.get("createdAt")), cb.desc(root.get("id")));
        TypedQuery<EReferralRequest> query = entityManager.createQuery(cq);
        if (offset > 0) {
            query.setFirstResult(offset);
        }
        if (maxResults > 0) {
            query.setMaxResults(maxResults);
        }
        return query.getResultList();
    }

    /**
     * Counts the referrals that {@link #searchActive} finds without a page limit.
     *
     * @param wanted EReferralRequestCriteria what the referrals must match
     * @return long total matching rows
     */
    public long countActive(EReferralRequestCriteria wanted) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Long> cq = cb.createQuery(Long.class);
        Root<EReferralRequest> root = cq.from(EReferralRequest.class);
        cq.select(cb.count(root)).where(buildActivePredicates(cb, root, wanted));
        Long count = entityManager.createQuery(cq).getSingleResult();
        return count != null ? count : 0L;
    }

    private static Predicate[] buildActivePredicates(
            CriteriaBuilder cb, Root<EReferralRequest> root, EReferralRequestCriteria wanted) {
        List<Predicate> predicates = new ArrayList<>();
        predicates.add(cb.isFalse(root.get("revoked")));
        if (wanted.demographicNo() != null) {
            predicates.add(cb.equal(root.get("demographicNo"), wanted.demographicNo()));
        }
        if (wanted.status() != null) {
            predicates.add(cb.or(cb.isNotNull(root.get("pendingCorrectionAt")),
                    holds(cb, root.get("status"), wanted.status())));
        }
        if (wanted.statusWhileChangeWaits() != null) {
            predicates.add(cb.or(cb.isNull(root.get("pendingCorrectionAt")),
                    holds(cb, root.get("status"), wanted.statusWhileChangeWaits())));
        }
        if (wanted.taskStatus() != null) {
            predicates.add(holds(cb, root.get("taskStatus"), wanted.taskStatus()));
        }
        if (wanted.workflowKinds() != null) {
            predicates.add(root.get("workflowKind").in(wanted.workflowKinds()));
        }
        if (wanted.identifiers() != null) {
            // Apply the same exact comparisons to the count and the page. A logical
            // id is only meaningful here when the query is already bound to a patient.
            List<Predicate> matches = new ArrayList<>();
            for (String value : wanted.identifiers()) {
                matches.add(exactIdentifier(cb, root.get("placerIdentifier"), value));
                if (wanted.demographicNo() != null) {
                    matches.add(exactIdentifier(cb, root.get("fhirServiceRequestId"), value));
                }
            }
            predicates.add(cb.or(matches.toArray(Predicate[]::new)));
        }
        return predicates.toArray(new Predicate[0]);
    }

    private static Predicate holds(
            CriteriaBuilder cb, Expression<String> column, EReferralRequestCriteria.StoredWords wanted) {
        Expression<String> word = cb.lower(cb.trim(cb.coalesce(column, "")));
        Predicate blank = cb.equal(word, "");
        Predicate listed = wanted.words().isEmpty() ? cb.disjunction() : word.in(wanted.words());
        Predicate accepted = cb.and(cb.not(blank), wanted.others() ? cb.not(listed) : listed);
        return wanted.blank() ? cb.or(blank, accepted) : accepted;
    }

    private static Predicate exactIdentifier(CriteriaBuilder cb, Expression<String> column, String value) {
        // Keep ordinary equality available for index lookup. MariaDB's utf8mb4_general_ci
        // also equates case, accents and trailing spaces, so compare bytes before COUNT or LIMIT.
        return cb.and(cb.equal(column, value),
                cb.equal(column.cast(byte[].class), value.getBytes(StandardCharsets.UTF_8)));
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
                                + "SET r.workflowKind = :kind, r.inPersonVisitRequired = TRUE, "
                                + "r.lastUpdateUser = :actor, r.lastUpdateDate = :now "
                                + "WHERE r.fhirServiceRequestId = :srId AND r.revoked = FALSE "
                                + "AND r.workflowKind = :econsult "
                                + "AND LOWER(r.status) NOT IN ('rejected', 'revoked', 'entered-in-error')")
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
                                + "SET r.payloadJson = NULL, r.reconciliationHcn = NULL, r.appointmentsJson = NULL, "
                                + "r.pendingCorrectionJson = NULL, r.pendingCorrectionAt = NULL, "
                                + "r.revoked = TRUE, r.revokedAt = :revokedAt, "
                                + "r.status = :status, r.taskStatus = :taskStatus, "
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
