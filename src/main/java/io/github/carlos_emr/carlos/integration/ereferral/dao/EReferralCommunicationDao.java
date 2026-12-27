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
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralCommunication;
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralMessageLog;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * JPA DAO for {@link EReferralCommunication} rows stored in {@code ereferral_communication}.
 *
 * <p>The performer's answer "the patient needs to be seen in person" is kept in the same table, one row per referral
 * with its own sender role, so that a revocation erases it with the messages. Such a row is not a message: the finders
 * for messages leave it out, and only {@link #saveNeedsToBeSeen}, {@link #findNeedsToBeSeen} and the work queue of
 * {@link EReferralRequestDao} use it.</p>
 *
 * @since 2026-12-21
 */
public class EReferralCommunicationDao extends AbstractDaoImpl<EReferralCommunication> {

    static final String ROLE_NEEDS_TO_BE_SEEN = "NEEDS_TO_BE_SEEN";

    public EReferralCommunicationDao() {
        super(EReferralCommunication.class);
    }

    public Optional<EReferralCommunication> findByFhirCommunicationId(String fhirCommunicationId) {
        if (fhirCommunicationId == null || fhirCommunicationId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralCommunication> query = entityManager.createQuery(
                "SELECT c FROM EReferralCommunication c "
                        + "WHERE c.fhirCommunicationId = :commId AND c.senderRole <> :answerRole",
                EReferralCommunication.class);
        query.setParameter("answerRole", ROLE_NEEDS_TO_BE_SEEN);
        query.setParameter("commId", fhirCommunicationId);
        List<EReferralCommunication> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralCommunication> findByEReferralRequestId(Long ereferralRequestId) {
        if (ereferralRequestId == null) {
            return List.of();
        }
        TypedQuery<EReferralCommunication> query = entityManager.createQuery(
                "SELECT c FROM EReferralCommunication c "
                        + "WHERE c.ereferralRequestId = :reqId AND c.senderRole <> :answerRole ORDER BY c.sentAt ASC",
                EReferralCommunication.class);
        query.setParameter("answerRole", ROLE_NEEDS_TO_BE_SEEN);
        query.setParameter("reqId", ereferralRequestId);
        return query.getResultList();
    }

    public int eraseMessageTextByRequestId(Long ereferralRequestId, LocalDateTime now, String actorUser) {
        if (ereferralRequestId == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralCommunication c "
                                + "SET c.messageText = NULL, c.earlierTextsJson = NULL, c.payloadRedacted = TRUE, "
                                + "c.lastUpdateUser = :actor, c.lastUpdateDate = :now "
                                + "WHERE c.ereferralRequestId = :reqId")
                .setParameter("actor", actorUser)
                .setParameter("now", now)
                .setParameter("reqId", ereferralRequestId)
                .executeUpdate();
    }

    /**
     * Keeps the performer's answer whether the patient needs to be seen in person; a new answer replaces the old one.
     *
     * @param ereferralRequestId Long referral the answer belongs to
     * @param needed             boolean the answer
     * @param answeredAt         LocalDateTime when the answer was given, on the same clock as
     *                           {@code EReferralRequest.taskAppliedAt}: a later report ends the wait of the referral
     * @param visibleThrough     LocalDateTime latest Task time already known when a late yes arrived, otherwise null
     * @param actorUser          String acting user
     * @param now                LocalDateTime current UTC timestamp, kept as the arrival of the answer: the one who
     *                           asked can only finish the referral after it
     */
    public void saveNeedsToBeSeen(
            Long ereferralRequestId, boolean needed, LocalDateTime answeredAt, LocalDateTime visibleThrough,
            String actorUser, LocalDateTime now) {
        TypedQuery<EReferralCommunication> query = entityManager.createQuery(
                "SELECT c FROM EReferralCommunication c "
                        + "WHERE c.ereferralRequestId = :reqId AND c.senderRole = :answerRole",
                EReferralCommunication.class);
        query.setParameter("reqId", ereferralRequestId);
        query.setParameter("answerRole", ROLE_NEEDS_TO_BE_SEEN);
        List<EReferralCommunication> rows = query.getResultList();
        if (rows.isEmpty()) {
            EReferralCommunication row = new EReferralCommunication();
            row.setFhirCommunicationId("needs-to-be-seen-" + UUID.randomUUID());
            row.setEreferralRequestId(ereferralRequestId);
            row.setDirection(EReferralMessageLog.DIRECTION_INBOUND);
            row.setSenderRole(ROLE_NEEDS_TO_BE_SEEN);
            answer(row, needed, answeredAt, visibleThrough, actorUser, now);
            entityManager.persist(row);
        }
        // Two Tasks handled at the same moment can have left two rows; both must carry the new answer.
        rows.forEach(row -> answer(row, needed, answeredAt, visibleThrough, actorUser, now));
    }

    /** Whether an answer of the performer is known, yes or no, that was given at this time or later. */
    public boolean hasNeedsToBeSeenAnswerSince(Long ereferralRequestId, LocalDateTime since) {
        return entityManager.createQuery(
                        "SELECT COUNT(c) FROM EReferralCommunication c "
                                + "WHERE c.ereferralRequestId = :reqId AND c.senderRole = :answerRole "
                                + "AND c.sentAt >= :since",
                        Long.class)
                .setParameter("reqId", ereferralRequestId)
                .setParameter("since", since)
                .setParameter("answerRole", ROLE_NEEDS_TO_BE_SEEN)
                .getSingleResult() > 0;
    }

    private static void answer(EReferralCommunication row, boolean needed, LocalDateTime answeredAt,
            LocalDateTime visibleThrough, String actorUser, LocalDateTime now) {
        row.setSentAt(answeredAt);
        row.setAnswerVisibleThrough(visibleThrough);
        row.setMessageText(Boolean.toString(needed));
        row.setLastUpdateUser(actorUser);
        row.setLastUpdateDate(now);
    }

    /**
     * Returns those of the given referrals whose performer answered that the patient needs to be seen in person.
     *
     * @param ereferralRequestIds Collection of referral ids
     * @return Set of the ids answered with "yes"; an erased answer counts as none
     */
    public Set<Long> findNeedsToBeSeen(Collection<Long> ereferralRequestIds) {
        if (ereferralRequestIds == null || ereferralRequestIds.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(entityManager.createQuery(
                        "SELECT c.ereferralRequestId FROM EReferralCommunication c "
                                + "WHERE c.ereferralRequestId IN (:reqIds) AND c.senderRole = :answerRole "
                                + "AND c.messageText = 'true'",
                        Long.class)
                .setParameter("reqIds", ereferralRequestIds)
                .setParameter("answerRole", ROLE_NEEDS_TO_BE_SEEN)
                .getResultList());
    }
}
