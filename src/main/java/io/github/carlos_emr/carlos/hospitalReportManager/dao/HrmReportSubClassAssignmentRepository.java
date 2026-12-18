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

import java.util.Collections;
import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;

/**
 * Clean-room Spring JPA repository managing accompanying subclass rows in {@code HRMDocumentSubClass}.
 *
 * @since 2026-12-18
 */
@Repository
public class HrmReportSubClassAssignmentRepository extends AbstractDaoImpl<HRMDocumentSubClass> {

    public HrmReportSubClassAssignmentRepository() {
        super(HRMDocumentSubClass.class);
    }

    /**
     * Lists all subclass assignments for the given HRM report ordered by {@code id ASC}.
     *
     * @param hrmDocumentId owning HRM document ID
     * @return ordered list of subclass rows
     */
    public List<HRMDocumentSubClass> findByDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentSubClass> query = entityManager.createQuery(
                "SELECT s FROM HRMDocumentSubClass s WHERE s.hrmDocumentId = :docId ORDER BY s.id ASC",
                HRMDocumentSubClass.class);
        query.setParameter("docId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Lists active ({@code isActive = true}) subclass assignments for the given HRM report
     * ordered by {@code id ASC}.
     *
     * @param hrmDocumentId owning HRM document ID
     * @return ordered list of active subclass rows
     */
    public List<HRMDocumentSubClass> findActiveByDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentSubClass> query = entityManager.createQuery(
                "SELECT s FROM HRMDocumentSubClass s "
                        + "WHERE s.hrmDocumentId = :docId AND s.isActive = true ORDER BY s.id ASC",
                HRMDocumentSubClass.class);
        query.setParameter("docId", hrmDocumentId);
        return query.getResultList();
    }

    /**
     * Bulk-deactivates all subclass rows belonging to {@code hrmDocumentId}.
     *
     * @param hrmDocumentId owning HRM document ID
     * @return {@code true} if at least one row was deactivated
     */
    public boolean deactivateAllForDocument(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return false;
        }
        Query query = entityManager.createQuery(
                "UPDATE HRMDocumentSubClass s SET s.isActive = false WHERE s.hrmDocumentId = :docId");
        query.setParameter("docId", hrmDocumentId);
        return query.executeUpdate() > 0;
    }
}
