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
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Repository;

/**
 * Spring JPA repository for {@link HRMDocumentToDemographic} records.
 *
 * @since 2026-12-18
 */
@Repository
public class HRMDocumentToDemographicDao extends AbstractDaoImpl<HRMDocumentToDemographic> {

    private static final Logger logger = MiscUtils.getLogger();

    public HRMDocumentToDemographicDao() {
        super(HRMDocumentToDemographic.class);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findByDemographicNo(String demographicNo) {
        Integer parsed = parseIntegerOrNull(demographicNo);
        if (parsed == null) {
            return Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToDemographic x, HRMDocument h "
                        + "WHERE x.hrmDocumentId = h.id AND x.demographicNo = ?1 "
                        + "ORDER BY h.reportDate DESC, x.id DESC");
        query.setParameter(1, parsed);
        return query.getResultList();
    }

    @Deprecated
    public List<HRMDocumentToDemographic> findByHrmDocumentId(String hrmDocumentId) {
        Integer parsed = parseIntegerOrNull(hrmDocumentId);
        if (parsed == null) {
            return Collections.emptyList();
        }
        return findByHrmDocumentId(parsed);
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToDemographic x WHERE x.hrmDocumentId = ?1 ORDER BY x.id ASC");
        query.setParameter(1, hrmDocumentId);
        return query.getResultList();
    }

    public int deleteByHrmDocumentId(Integer hrmDocumentId) {
        Query query = entityManager.createQuery(
                "DELETE FROM HRMDocumentToDemographic x WHERE x.hrmDocumentId = :hrmDocumentId");
        query.setParameter("hrmDocumentId", hrmDocumentId);
        return query.executeUpdate();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToConsultation(String consultationId) {
        Integer parsedId = parseNonNullSentinelInteger(consultationId);
        if (parsedId == null) {
            return Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToDemographic x "
                        + "WHERE x.hrmDocumentId IN ("
                        + "SELECT cd.documentNo FROM ConsultDocs cd "
                        + "WHERE cd.requestId = :id AND cd.docType = 'H' AND cd.deleted IS NULL"
                        + ") ORDER BY x.id ASC");
        query.setParameter("id", parsedId);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMDocumentToDemographic> findHRMDocumentsAttachedToEForm(String fdid) {
        Integer parsedId = parseNonNullSentinelInteger(fdid);
        if (parsedId == null) {
            return Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMDocumentToDemographic x "
                        + "WHERE x.hrmDocumentId IN ("
                        + "SELECT ed.documentNo FROM EFormDocs ed "
                        + "WHERE ed.fdid = :id AND ed.docType = 'H' AND ed.deleted IS NULL"
                        + ") ORDER BY x.id ASC");
        query.setParameter("id", parsedId);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<Integer> findHrmIdsForDemographic(Integer demographicNo, Collection<Integer> hrmDocumentIds) {
        if (demographicNo == null || hrmDocumentIds == null || hrmDocumentIds.isEmpty()) {
            return Collections.emptyList();
        }
        Query query = entityManager.createQuery(
                "SELECT DISTINCT x.hrmDocumentId FROM HRMDocumentToDemographic x "
                        + "WHERE x.demographicNo = :demographicNo AND x.hrmDocumentId IN (:hrmDocumentIds)");
        query.setParameter("demographicNo", demographicNo);
        query.setParameter("hrmDocumentIds", hrmDocumentIds);
        return query.getResultList();
    }

    private static Integer parseNonNullSentinelInteger(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed.toLowerCase(Locale.ROOT))) {
            return null;
        }
        return parseIntegerOrNull(trimmed);
    }

    private static Integer parseIntegerOrNull(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            logger.warn("Ignoring non-integer HRM lookup identifier: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(trimmed));
            return null;
        }
    }
}
