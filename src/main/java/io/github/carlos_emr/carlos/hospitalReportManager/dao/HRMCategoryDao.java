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

import java.util.List;

import jakarta.persistence.TypedQuery;
import org.springframework.stereotype.Repository;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;

/**
 * Spring JPA repository for {@link HRMCategory}.
 *
 * @since 2026-12-18
 */
@Repository
public class HRMCategoryDao extends AbstractDaoImpl<HRMCategory> {

    public HRMCategoryDao() {
        super(HRMCategory.class);
    }

    public List<HRMCategory> findById(int id) {
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c WHERE c.id = :id", HRMCategory.class);
        query.setParameter("id", id);
        return query.getResultList();
    }

    public List<HRMCategory> findAll() {
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c ORDER BY c.id ASC", HRMCategory.class);
        return query.getResultList();
    }

    public HRMCategory findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic) {
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c WHERE c.subClassNameMnemonic = :mnemonic "
                        + "AND c.sendingFacilityId = :facility ORDER BY c.id ASC",
                HRMCategory.class);
        query.setParameter("mnemonic", subClassNameMnemonic);
        query.setParameter("facility", sendingFacilityId);
        query.setMaxResults(1);
        List<HRMCategory> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    public HRMCategory findBySubClassNameMnemonic(String subClassNameMnemonic) {
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c WHERE c.subClassNameMnemonic = :mnemonic ORDER BY c.id ASC",
                HRMCategory.class);
        query.setParameter("mnemonic", subClassNameMnemonic);
        query.setMaxResults(1);
        List<HRMCategory> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    public List<HRMCategory> search(String q) {
        String prefix = (q == null ? "" : q) + "%";
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c WHERE c.categoryName LIKE :prefix "
                        + "OR c.subClassNameMnemonic LIKE :prefix ORDER BY c.id ASC",
                HRMCategory.class);
        query.setParameter("prefix", prefix);
        return query.getResultList();
    }
}
