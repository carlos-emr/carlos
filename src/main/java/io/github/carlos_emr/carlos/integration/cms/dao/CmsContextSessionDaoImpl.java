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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import jakarta.persistence.TypedQuery;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * JPA implementation of {@link CmsContextSessionDao}.
 *
 * @since 2026-12-08
 */
@Repository
@Lazy
public class CmsContextSessionDaoImpl extends AbstractDaoImpl<CmsContextSession>
        implements CmsContextSessionDao {

    public CmsContextSessionDaoImpl() {
        super(CmsContextSession.class);
    }

    @Override
    public Optional<CmsContextSession> findByGrantId(Long grantId) {
        if (grantId == null) {
            return Optional.empty();
        }
        TypedQuery<CmsContextSession> query = entityManager.createQuery(
                "SELECT s FROM CmsContextSession s WHERE s.grantId = :grantId", CmsContextSession.class);
        query.setParameter("grantId", grantId);
        // The unique key on grant_id leaves at most one row.
        List<CmsContextSession> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }
}
