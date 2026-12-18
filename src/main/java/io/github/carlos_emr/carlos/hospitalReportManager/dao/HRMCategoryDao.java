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
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * Spring JPA repository for {@link HRMCategory} records.
 *
 * @since 2026-12-18
 */
@Repository
public class HRMCategoryDao extends AbstractDaoImpl<HRMCategory> {

    public HRMCategoryDao() {
        super(HRMCategory.class);
    }

    @SuppressWarnings("unchecked")
    public List<HRMCategory> findById(int id) {
        Query query = entityManager.createQuery("SELECT x FROM HRMCategory x WHERE x.id = ?1");
        query.setParameter(1, id);
        return query.getResultList();
    }

    @SuppressWarnings("unchecked")
    public List<HRMCategory> findAll() {
        Query query = entityManager.createQuery("SELECT x FROM HRMCategory x ORDER BY x.id ASC");
        return query.getResultList();
    }

    public HRMCategory findBySubClassNameMnemonic(String sendingFacilityId, String subClassNameMnemonic) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMCategory x "
                        + "WHERE x.subClassNameMnemonic = ?1 AND x.sendingFacilityId = ?2 "
                        + "ORDER BY x.id ASC");
        query.setParameter(1, subClassNameMnemonic);
        query.setParameter(2, sendingFacilityId);
        return getSingleResultOrNull(query);
    }

    public HRMCategory findBySubClassNameMnemonic(String subClassNameMnemonic) {
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMCategory x WHERE x.subClassNameMnemonic = ?1 ORDER BY x.id ASC");
        query.setParameter(1, subClassNameMnemonic);
        return getSingleResultOrNull(query);
    }

    @SuppressWarnings("unchecked")
    public List<HRMCategory> search(String q) {
        String prefix = StringUtils.defaultString(q) + "%";
        Query query = entityManager.createQuery(
                "SELECT x FROM HRMCategory x "
                        + "WHERE x.categoryName LIKE ?1 OR x.subClassNameMnemonic LIKE ?2 "
                        + "ORDER BY x.id ASC");
        query.setParameter(1, prefix);
        query.setParameter(2, prefix);
        return query.getResultList();
    }
}
