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

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Spring JPA repository for {@link HRMDocumentToDemographic}.
 *
 * <p>Uses bulk JPQL {@code DELETE} for Hibernate 7 persistence-context safety alongside
 * {@link HRMDocumentDao#findForUpdate(int)} and fail-closed patient ownership queries.</p>
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentToDemographicDao extends AbstractDaoImpl<HRMDocumentToDemographic> {

    private static final Logger LOGGER = MiscUtils.getLogger();

    public HRMDocumentToDemographicDao() {
        super(HRMDocumentToDemographic.class);
    }

    public int deleteByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return 0;
        }
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToDemographic d WHERE d.hrmDocumentId = :docId");
        query.setParameter("docId", hrmDocumentId);
        return query.executeUpdate();
    }

    public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo) {
        int parsedDemo = Integer.parseInt(demographicNo);
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT link FROM HRMDocumentToDemographic link, HRMDocument doc "
                        + "WHERE link.hrmDocumentId = doc.id AND link.demographicNo = :demoNo "
                        + "ORDER BY doc.reportDate DESC, link.id DESC",
                HRMDocumentToDemographic.class);
        query.setParameter("demoNo", parsedDemo);
        return query.getResultList();
    }

    public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId) {
        if (hrmDocumentId == null) {
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT d FROM HRMDocumentToDemographic d WHERE d.hrmDocumentId = :docId ORDER BY d.id ASC",
                HRMDocumentToDemographic.class);
        query.setParameter("docId", hrmDocumentId);
        return query.getResultList();
    }

    @Deprecated
    public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId) {
        if (hrmDocumentId == null || hrmDocumentId.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return findByHrmDocumentId(Integer.valueOf(hrmDocumentId.trim()));
        } catch (NumberFormatException ex) {
            return Collections.emptyList();
        }
    }

    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid) {
        if (fdid == null || fdid.isBlank() || "null".equalsIgnoreCase(fdid.trim())) {
            return Collections.emptyList();
        }
        int parsedFdid;
        try {
            parsedFdid = Integer.parseInt(fdid.trim());
        } catch (NumberFormatException ex) {
            LOGGER.warn("Ignoring invalid numeric fdid={} in HRM eForm attachment query",
                    LogSafe.sanitize(fdid));
            return Collections.emptyList();
        }
        TypedQuery<HRMDocumentToDemographic> query = entityManager.createQuery(
                "SELECT link FROM HRMDocumentToDemographic link "
                        + "WHERE link.hrmDocumentId IN ("
                        + "SELECT ef.documentNo FROM EFormDocs ef "
                        + "WHERE ef.fdid = :fdid AND ef.docType = 'H' AND ef.deleted IS NULL"
                        + ") ORDER BY link.id ASC",
                HRMDocumentToDemographic.class);
        query.setParameter("fdid", parsedFdid);
        return query.getResultList();
    }

    public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds) {
        if (demographicNo == null || hrmDocumentIds == null || hrmDocumentIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT DISTINCT d.hrmDocumentId FROM HRMDocumentToDemographic d "
                        + "WHERE d.demographicNo = :demoNo AND d.hrmDocumentId IN (:docIds) "
                        + "ORDER BY d.hrmDocumentId ASC",
                Integer.class);
        query.setParameter("demoNo", demographicNo);
        query.setParameter("docIds", hrmDocumentIds);
        return query.getResultList();
    }
}
