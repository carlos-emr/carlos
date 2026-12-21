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

import io.github.carlos_emr.carlos.commn.model.ClinicalProgram;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * JPA implementation of {@link ClinicalProgramDao}.
 *
 * @since 2026-12-13
 */
@Repository
public class ClinicalProgramDaoImpl extends AbstractDaoImpl<ClinicalProgram> implements ClinicalProgramDao {

    public ClinicalProgramDaoImpl() {
        super(ClinicalProgram.class);
    }

    @Override
    public List<ClinicalProgram> findAllOrdered() {
        TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                "SELECT p FROM ClinicalProgram p ORDER BY p.active DESC, p.name ASC, p.id ASC",
                ClinicalProgram.class);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgram> findActive() {
        TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                "SELECT p FROM ClinicalProgram p WHERE p.active = true ORDER BY p.name ASC, p.id ASC",
                ClinicalProgram.class);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgram> findBySiteIds(Collection<Integer> siteIds) {
        if (siteIds == null || siteIds.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                "SELECT p FROM ClinicalProgram p WHERE p.siteId IN :siteIds ORDER BY p.active DESC, p.name ASC, p.id ASC",
                ClinicalProgram.class);
        query.setParameter("siteIds", siteIds);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgram> findActiveBySiteIds(Collection<Integer> siteIds) {
        if (siteIds == null || siteIds.isEmpty()) {
            TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                    "SELECT p FROM ClinicalProgram p WHERE p.active = true AND p.siteId IS NULL ORDER BY p.name ASC, p.id ASC",
                    ClinicalProgram.class);
            return query.getResultList();
        }
        TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                "SELECT p FROM ClinicalProgram p WHERE p.active = true AND (p.siteId IS NULL OR p.siteId IN :siteIds) ORDER BY p.name ASC, p.id ASC",
                ClinicalProgram.class);
        query.setParameter("siteIds", siteIds);
        return query.getResultList();
    }

    @Override
    public List<ClinicalProgram> findByIds(Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        TypedQuery<ClinicalProgram> query = entityManager.createQuery(
                "SELECT p FROM ClinicalProgram p WHERE p.id IN :ids ORDER BY p.name ASC, p.id ASC",
                ClinicalProgram.class);
        query.setParameter("ids", ids);
        return query.getResultList();
    }

    @Override
    public ClinicalProgram findForUpdate(Integer id) {
        if (id == null) {
            return null;
        }
        return entityManager.find(ClinicalProgram.class, id, LockModeType.PESSIMISTIC_WRITE);
    }
}
