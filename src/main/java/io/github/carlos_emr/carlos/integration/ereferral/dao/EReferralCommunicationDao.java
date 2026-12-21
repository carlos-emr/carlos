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
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * JPA DAO for {@link EReferralCommunication} rows stored in {@code ereferral_communication}.
 *
 * @since 2026-12-21
 */
public class EReferralCommunicationDao extends AbstractDaoImpl<EReferralCommunication> {

    public EReferralCommunicationDao() {
        super(EReferralCommunication.class);
    }

    public Optional<EReferralCommunication> findByFhirCommunicationId(String fhirCommunicationId) {
        if (fhirCommunicationId == null || fhirCommunicationId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralCommunication> query = entityManager.createQuery(
                "SELECT c FROM EReferralCommunication c WHERE c.fhirCommunicationId = :commId",
                EReferralCommunication.class);
        query.setParameter("commId", fhirCommunicationId);
        List<EReferralCommunication> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralCommunication> findByEReferralRequestId(Long ereferralRequestId) {
        if (ereferralRequestId == null) {
            return List.of();
        }
        TypedQuery<EReferralCommunication> query = entityManager.createQuery(
                "SELECT c FROM EReferralCommunication c WHERE c.ereferralRequestId = :reqId ORDER BY c.sentAt ASC",
                EReferralCommunication.class);
        query.setParameter("reqId", ereferralRequestId);
        return query.getResultList();
    }

    public int eraseMessageTextByRequestId(Long ereferralRequestId, LocalDateTime now, String actorUser) {
        if (ereferralRequestId == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralCommunication c "
                                + "SET c.messageText = NULL, c.payloadRedacted = TRUE, "
                                + "c.lastUpdateUser = :actor, c.lastUpdateDate = :now "
                                + "WHERE c.ereferralRequestId = :reqId")
                .setParameter("actor", actorUser)
                .setParameter("now", now)
                .setParameter("reqId", ereferralRequestId)
                .executeUpdate();
    }
}
