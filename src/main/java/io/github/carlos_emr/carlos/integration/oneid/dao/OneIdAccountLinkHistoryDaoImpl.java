/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * JPA implementation of {@link OneIdAccountLinkHistoryDao}.
 *
 * @since 2026-12-05
 */
@Repository
@Lazy
public class OneIdAccountLinkHistoryDaoImpl extends AbstractDaoImpl<OneIdAccountLinkHistory>
        implements OneIdAccountLinkHistoryDao {

    public OneIdAccountLinkHistoryDaoImpl() {
        super(OneIdAccountLinkHistory.class);
    }

    @Override
    public List<OneIdAccountLinkHistory> findBySecurityNo(Integer securityNo, int limit) {
        if (securityNo == null || limit <= 0) {
            return List.of();
        }
        TypedQuery<OneIdAccountLinkHistory> query = entityManager.createQuery(
                "SELECT h FROM OneIdAccountLinkHistory h WHERE h.securityNo = :securityNo "
                        + "ORDER BY h.eventTime DESC, h.id DESC",
                OneIdAccountLinkHistory.class);
        query.setParameter("securityNo", securityNo);
        query.setMaxResults(limit);
        return query.getResultList();
    }

    @Override
    public List<OneIdAccountLinkHistory> findByDeploymentAndSubjectFingerprint(
            byte[] deploymentId, String subjectFingerprint, int limit) {
        if (deploymentId == null || subjectFingerprint == null || subjectFingerprint.isBlank() || limit <= 0) {
            return List.of();
        }
        TypedQuery<OneIdAccountLinkHistory> query = entityManager.createQuery(
                "SELECT h FROM OneIdAccountLinkHistory h "
                        + "WHERE h.deploymentId = :deploymentId AND h.subjectFingerprint = :fp "
                        + "ORDER BY h.eventTime DESC, h.id DESC",
                OneIdAccountLinkHistory.class);
        query.setParameter("deploymentId", OneIdExactBytes.copy(deploymentId));
        query.setParameter("fp", subjectFingerprint);
        query.setMaxResults(limit);
        return query.getResultList();
    }
}
