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
import io.github.carlos_emr.carlos.integration.ereferral.model.EReferralQuestionnaireResponse;
import jakarta.persistence.TypedQuery;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * JPA DAO for {@link EReferralQuestionnaireResponse} rows stored in
 * {@code ereferral_questionnaire_response}.
 *
 * @since 2026-12-21
 */
public class EReferralQuestionnaireResponseDao extends AbstractDaoImpl<EReferralQuestionnaireResponse> {

    public EReferralQuestionnaireResponseDao() {
        super(EReferralQuestionnaireResponse.class);
    }

    public Optional<EReferralQuestionnaireResponse> findByFhirQrId(String fhirQrId) {
        if (fhirQrId == null || fhirQrId.isBlank()) {
            return Optional.empty();
        }
        TypedQuery<EReferralQuestionnaireResponse> query = entityManager.createQuery(
                "SELECT q FROM EReferralQuestionnaireResponse q WHERE q.fhirQrId = :qrId",
                EReferralQuestionnaireResponse.class);
        query.setParameter("qrId", fhirQrId);
        List<EReferralQuestionnaireResponse> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public List<EReferralQuestionnaireResponse> findByEReferralRequestId(Long ereferralRequestId) {
        if (ereferralRequestId == null) {
            return List.of();
        }
        TypedQuery<EReferralQuestionnaireResponse> query = entityManager.createQuery(
                "SELECT q FROM EReferralQuestionnaireResponse q WHERE q.ereferralRequestId = :reqId ORDER BY q.id ASC",
                EReferralQuestionnaireResponse.class);
        query.setParameter("reqId", ereferralRequestId);
        return query.getResultList();
    }

    public int erasePhiByRequestId(Long ereferralRequestId, LocalDateTime now, String actorUser) {
        if (ereferralRequestId == null) {
            return 0;
        }
        return entityManager.createQuery(
                        "UPDATE EReferralQuestionnaireResponse q "
                                + "SET q.responseJson = NULL, q.narrativeHtml = NULL, q.status = :status, "
                                + "q.lastUpdateUser = :actor, q.lastUpdateDate = :now "
                                + "WHERE q.ereferralRequestId = :reqId")
                .setParameter("status", "entered-in-error")
                .setParameter("actor", actorUser)
                .setParameter("now", now)
                .setParameter("reqId", ereferralRequestId)
                .executeUpdate();
    }
}
