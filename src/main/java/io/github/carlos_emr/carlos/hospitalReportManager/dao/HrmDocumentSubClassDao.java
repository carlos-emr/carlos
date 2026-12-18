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

import jakarta.persistence.Query;
import java.util.List;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentSubClass;
import org.springframework.stereotype.Repository;

/**
 * Clean-room Spring JPA repository for {@link HRMDocumentSubClass} assignments.
 *
 * @since 2026-12-18
 */
@Repository
public class HrmDocumentSubClassDao extends AbstractDaoImpl<HRMDocumentSubClass> {

    public HrmDocumentSubClassDao() {
        super(HRMDocumentSubClass.class);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentSubClass> findByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentSubClass x WHERE x.hrmDocumentId = :id ORDER BY x.id ASC");
        query.setParameter("id", hrmDocumentId);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentSubClass> findActiveByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentSubClass x "
                        + "WHERE x.hrmDocumentId = :id AND x.isActive = true ORDER BY x.id ASC");
        query.setParameter("id", hrmDocumentId);
        return query.getResultList();
    }

    public boolean deactivateAllForDocument(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "UPDATE HRMDocumentSubClass x SET x.isActive = false WHERE x.hrmDocumentId = :id");
        query.setParameter("id", hrmDocumentId);
        return query.executeUpdate() > 0;
    }
}
