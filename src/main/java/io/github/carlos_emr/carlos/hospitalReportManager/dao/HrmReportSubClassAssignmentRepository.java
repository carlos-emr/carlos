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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import java.util.Collections;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository managing {@link HRMDocumentSubClass} assignments attached to
 * Hospital Report Manager (HRM) documents in table {@code HRMDocumentSubClass}.
 *
 * @since 2026-12-19
 */
@Repository
public class HrmReportSubClassAssignmentRepository extends AbstractDaoImpl<HRMDocumentSubClass> {

    /**
     * Constructs the repository bound to {@link HRMDocumentSubClass}.
     */
    public HrmReportSubClassAssignmentRepository() {
        super(HRMDocumentSubClass.class);
    }

    /**
     * Returns all subclass assignment rows for {@code hrmDocumentId}, ordered by {@code id ASC}.
     *
     * @param hrmDocumentId Integer owning HRM document ID
     * @return List of {@link HRMDocumentSubClass} rows ordered by {@code id ASC}
     */
    public List<HRMDocumentSubClass> findByDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentSubClass> query = entityManager.createQuery(
                "SELECT s FROM HRMDocumentSubClass s "
                        + "WHERE s.hrmDocumentId = :hrmDocumentId ORDER BY s.id ASC",
                HRMDocumentSubClass.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Returns active ({@code isActive = true}) subclass assignment rows for {@code hrmDocumentId},
     * ordered by {@code id ASC}.
     *
     * @param hrmDocumentId Integer owning HRM document ID
     * @return List of active {@link HRMDocumentSubClass} rows ordered by {@code id ASC}
     */
    public List<HRMDocumentSubClass> findActiveByDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentSubClass> query = entityManager.createQuery(
                "SELECT s FROM HRMDocumentSubClass s "
                        + "WHERE s.hrmDocumentId = :hrmDocumentId AND s.isActive = true "
                        + "ORDER BY s.id ASC",
                HRMDocumentSubClass.class);
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Bulk-deactivates all subclass assignments for {@code hrmDocumentId}.
     *
     * @param hrmDocumentId Integer owning HRM document ID
     * @return boolean {@code true} if at least one row was updated
     */
    public boolean deactivateAllForDocument(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return false;
        }
        Query query = entityManager.createQuery(
                "UPDATE HRMDocumentSubClass s SET s.isActive = false WHERE s.hrmDocumentId = :hrmDocumentId");
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.executeUpdate() > 0;
    }
}
