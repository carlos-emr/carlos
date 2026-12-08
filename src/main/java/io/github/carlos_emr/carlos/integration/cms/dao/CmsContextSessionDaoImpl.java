/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
        List<CmsContextSession> rows = query.getResultList();
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.get(0));
    }

    @Override
    public List<CmsContextSession> findWithOpenPatientByProviderNo(String providerNo) {
        if (providerNo == null || providerNo.isBlank()) {
            return List.of();
        }
        TypedQuery<CmsContextSession> query = entityManager.createQuery(
                "SELECT s FROM CmsContextSession s WHERE s.providerNo = :providerNo"
                        + " AND s.openDemographicNo IS NOT NULL"
                        + " ORDER BY s.patientOpenedAt ASC, s.id ASC",
                CmsContextSession.class);
        query.setParameter("providerNo", providerNo.trim());
        return query.getResultList();
    }
}
