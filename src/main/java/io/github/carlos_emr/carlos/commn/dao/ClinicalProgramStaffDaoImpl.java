/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgramStaff;
import jakarta.persistence.TypedQuery;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * JPA implementation of {@link ClinicalProgramStaffDao}.
 *
 * @since 2026-12-13
 */
@Repository
public class ClinicalProgramStaffDaoImpl extends AbstractDaoImpl<ClinicalProgramStaff>
        implements ClinicalProgramStaffDao {

    public ClinicalProgramStaffDaoImpl() {
        super(ClinicalProgramStaff.class);
    }

    @Override
    public List<ClinicalProgramStaff> findByProgramId(Integer programId) {
        if (programId == null) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramStaff> query = entityManager.createQuery(
                "SELECT s FROM ClinicalProgramStaff s WHERE s.programId = :programId ORDER BY s.lead DESC, s.providerNo ASC",
                ClinicalProgramStaff.class);
        query.setParameter("programId", programId);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramStaff> findActiveByProgramId(Integer programId) {
        if (programId == null) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramStaff> query = entityManager.createQuery(
                "SELECT s FROM ClinicalProgramStaff s WHERE s.programId = :programId AND s.active = true ORDER BY s.lead DESC, s.providerNo ASC",
                ClinicalProgramStaff.class);
        query.setParameter("programId", programId);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramStaff> findActiveByProgramIds(Collection<Integer> programIds) {
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramStaff> query = entityManager.createQuery(
                "SELECT s FROM ClinicalProgramStaff s WHERE s.programId IN :programIds AND s.active = true",
                ClinicalProgramStaff.class);
        query.setParameter("programIds", programIds);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgramStaff> findByProgramIds(Collection<Integer> programIds) {
        if (programIds == null || programIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgramStaff> query = entityManager.createQuery(
                "SELECT s FROM ClinicalProgramStaff s WHERE s.programId IN :programIds",
                ClinicalProgramStaff.class);
        query.setParameter("programIds", programIds);
        return query.getResultList();
    }

    @Override
    public Set<Integer> findActiveProgramIdsByProviderNo(String providerNo) {
        if (StringUtils.isBlank(providerNo)) {
            return Collections.emptySet();
        }
        TypedQuery<Integer> query = entityManager.createQuery(
                "SELECT s.programId FROM ClinicalProgramStaff s WHERE s.providerNo = :providerNo AND s.active = true",
                Integer.class);
        query.setParameter("providerNo", providerNo.trim());
        return new LinkedHashSet<>(query.getResultList());
    }

    @Override
    public ClinicalProgramStaff findByProgramAndProvider(Integer programId, String providerNo) {
        if (programId == null || StringUtils.isBlank(providerNo)) {
            return null;
        }
        TypedQuery<ClinicalProgramStaff> query = entityManager.createQuery(
                "SELECT s FROM ClinicalProgramStaff s WHERE s.programId = :programId AND s.providerNo = :providerNo",
                ClinicalProgramStaff.class);
        query.setParameter("programId", programId);
        query.setParameter("providerNo", providerNo.trim());
        query.setMaxResults(1);
        List<ClinicalProgramStaff> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    @Override
    public boolean isActiveStaff(Integer programId, String providerNo) {
        if (programId == null || StringUtils.isBlank(providerNo)) {
            return false;
        }
        TypedQuery<Long> query = entityManager.createQuery(
                "SELECT COUNT(s) FROM ClinicalProgramStaff s WHERE s.programId = :programId AND s.providerNo = :providerNo AND s.active = true",
                Long.class);
        query.setParameter("programId", programId);
        query.setParameter("providerNo", providerNo.trim());
        Long count = query.getSingleResult();
        return count != null && count > 0L;
    }
}
