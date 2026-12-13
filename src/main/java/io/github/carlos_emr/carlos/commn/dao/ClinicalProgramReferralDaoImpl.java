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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramReferral;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JPA implementation of {@link ClinicalProgramReferralDao}.
 *
 * @since 2026-12-13
 */
@Repository
public class ClinicalProgramReferralDaoImpl extends AbstractDaoImpl<ClinicalProgramReferral>
        implements ClinicalProgramReferralDao {

    public ClinicalProgramReferralDaoImpl() {
        super(ClinicalProgramReferral.class);
    }

    @Override
    public ReferralAuthProjection findAuthProjection(Integer referralId) {
        if (referralId == null) {
            return null;
        }
        TypedQuery<Object[]> query = entityManager.createQuery(
                "SELECT r.programId, r.demographicNo, p.siteId, p.confidential "
                        + "FROM ClinicalProgramReferral r, ClinicalProgram p "
                        + "WHERE r.id = :id AND p.id = r.programId",
                Object[].class);
        query.setParameter("id", referralId);
        query.setMaxResults(1);
        List<Object[]> results = query.getResultList();
        if (results.isEmpty()) {
            return null;
        }
        Object[] row = results.get(0);
        return new ReferralAuthProjection(
                (Integer) row[0],
                (Integer) row[1],
                (Integer) row[2],
                Boolean.TRUE.equals(row[3]));
    }

    @Override
    public int linkTicklerIfUnset(Integer referralId, Integer ticklerId) {
        if (referralId == null || ticklerId == null) {
            return 0;
        }
        return entityManager.createQuery(
                "UPDATE ClinicalProgramReferral r SET r.ticklerId = :ticklerId "
                        + "WHERE r.id = :id AND r.ticklerId IS NULL")
                .setParameter("ticklerId", ticklerId)
                .setParameter("id", referralId)
                .executeUpdate();
    }

    @Override
    public ClinicalProgramReferral findForUpdate(Integer id) {
        if (id == null) {
            return null;
        }
        return entityManager.find(ClinicalProgramReferral.class, id, LockModeType.PESSIMISTIC_WRITE);
    }

    @Override
    public ClinicalProgramReferral findActiveByProgramAndDemographic(Integer programId, Integer demographicNo) {
        if (programId == null || demographicNo == null) {
            return null;
        }
        return findActiveByProgramAndDemographics(programId, Collections.singleton(demographicNo));
    }

    @Override
    public ClinicalProgramReferral findActiveByProgramAndDemographics(
            Integer programId,
            Collection<Integer> demographicNos) {
        if (programId == null || demographicNos == null || demographicNos.isEmpty()) {
            return null;
        }
        TypedQuery<ClinicalProgramReferral> query = entityManager.createQuery(
                "SELECT r FROM ClinicalProgramReferral r "
                        + "WHERE r.programId = :programId AND r.demographicNo IN :demographicNos "
                        + "AND r.activeKey = :activeKey",
                ClinicalProgramReferral.class);
        query.setParameter("programId", programId);
        query.setParameter("demographicNos", demographicNos);
        query.setParameter("activeKey", ClinicalProgramReferral.ACTIVE_KEY_ACTIVE);
        query.setMaxResults(1);
        List<ClinicalProgramReferral> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    @Override
    public long countEnrolledByProgram(Integer programId) {
        if (programId == null) {
            return 0L;
        }
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(r) FROM ClinicalProgramReferral r "
                        + "WHERE r.programId = :programId AND r.status = :status",
                Long.class);
        query.setParameter("programId", programId);
        query.setParameter("status", ClinicalProgramReferral.STATUS_ENROLLED);
        Long count = query.getSingleResult();
        return count != null ? count : 0L;
    }

    @Override
    public Map<Integer, Long> countEnrolledByProgramIds(Collection<Integer> programIds) {
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyMap();
        }
        TypedQuery<Object[]> query = entityManager.createQuery(
                "SELECT r.programId, COUNT(r) FROM ClinicalProgramReferral r "
                        + "WHERE r.programId IN :programIds AND r.status = :status "
                        + "GROUP BY r.programId",
                Object[].class);
        query.setParameter("programIds", programIds);
        query.setParameter("status", ClinicalProgramReferral.STATUS_ENROLLED);
        Map<Integer, Long> result = new HashMap<>();
        for (Object[] row : query.getResultList()) {
            if (row[0] instanceof Integer pid && row[1] instanceof Number cnt) {
                result.put(pid, cnt.longValue());
            }
        }
        return result;
    }

    @Override
    public List<ClinicalProgramReferral> findPendingWaitlistByProgramIds(Collection<Integer> programIds) {
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramReferral> query = entityManager.createQuery(
                "SELECT r FROM ClinicalProgramReferral r "
                        + "WHERE r.programId IN :programIds AND r.status = :status",
                ClinicalProgramReferral.class);
        query.setParameter("programIds", programIds);
        query.setParameter("status", ClinicalProgramReferral.STATUS_WAITLISTED);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramReferral> findByDemographicNos(Collection<Integer> demographicNos) {
        if (demographicNos == null || demographicNos.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramReferral> query = entityManager.createQuery(
                "SELECT r FROM ClinicalProgramReferral r "
                        + "WHERE r.demographicNo IN :demographicNos "
                        + "ORDER BY r.activeKey DESC, r.referredAt DESC, r.id DESC",
                ClinicalProgramReferral.class);
        query.setParameter("demographicNos", demographicNos);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramReferral> findForWaitlist(
            Collection<Integer> programIds,
            Collection<String> statuses,
            String assignedProviderNo) {
        if (programIds == null || programIds.isEmpty() || statuses == null || statuses.isEmpty()) {
            return Collections.emptyList();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM ClinicalProgramReferral r WHERE r.programId IN :programIds AND r.status IN :statuses");
        String trimmedAssigned = StringUtils.trimToNull(assignedProviderNo);
        if (trimmedAssigned != null) {
            jpql.append(" AND r.assignedProviderNo = :assignedProviderNo");
        }
        jpql.append(" ORDER BY CASE WHEN r.priority = 'URGENT' THEN 0 WHEN r.priority = 'PRIORITY' THEN 1 ELSE 2 END ASC, ")
                .append("r.referredAt ASC, r.id ASC");

        TypedQuery<ClinicalProgramReferral> query = entityManager.createQuery(
                jpql.toString(), ClinicalProgramReferral.class);
        query.setParameter("programIds", programIds);
        query.setParameter("statuses", statuses);
        if (trimmedAssigned != null) {
            query.setParameter("assignedProviderNo", trimmedAssigned);
        }
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramReferral> findForReport(
            Collection<Integer> programIds,
            Date startDate,
            Date endDate) {
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyList();
        }
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM ClinicalProgramReferral r WHERE r.programId IN :programIds");
        if (startDate != null) {
            jpql.append(" AND r.referredAt >= :startDate");
        }
        if (endDate != null) {
            jpql.append(" AND r.referredAt <= :endDate");
        }
        jpql.append(" ORDER BY r.programId ASC, r.referredAt ASC");

        TypedQuery<ClinicalProgramReferral> query = entityManager.createQuery(
                jpql.toString(), ClinicalProgramReferral.class);
        query.setParameter("programIds", programIds);
        if (startDate != null) {
            query.setParameter("startDate", startDate);
        }
        if (endDate != null) {
            query.setParameter("endDate", endDate);
        }
        return query.getResultList();
    }
}
