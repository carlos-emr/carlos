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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository for {@link HRMCategory} records.
 *
 * @since 2026-12-19
 */
@Repository
public class HRMCategoryDao extends AbstractDaoImpl<HRMCategory> {

    /**
     * Constructs the repository bound to {@link HRMCategory}.
     */
    public HRMCategoryDao() {
        super(HRMCategory.class);
    }

    /**
     * Searches categories using a parameterized prefix match against both category name
     * and subclass mnemonic, ordered deterministically by primary key ascending.
     *
     * @param q String search prefix (treated as empty prefix when {@code null})
     * @return List of matching {@link HRMCategory} records ordered by {@code id ASC}
     */
    public List<HRMCategory> search(String q) {
        String prefix = (q == null ? "" : q) + "%";
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c "
                        + "WHERE c.categoryName LIKE :prefix OR c.subClassNameMnemonic LIKE :prefix "
                        + "ORDER BY c.id ASC",
                HRMCategory.class);
        query.setParameter("prefix", prefix);
        return query.getResultList();
    }

    /**
     * Lists all configured HRM categories ordered deterministically by primary key ascending.
     *
     * @return List of all {@link HRMCategory} rows ordered by {@code id ASC}
     */
    public List<HRMCategory> listAllOrdered() {
        TypedQuery<HRMCategory> query = entityManager.createQuery(
                "SELECT c FROM HRMCategory c ORDER BY c.id ASC",
                HRMCategory.class);
        return query.getResultList();
    }

    /**
     * Locks every category until the transaction ends. The mappings of report types have no unique key, so whoever
     * changes one takes this lock first: the next one then sees what the last one has stored.
     */
    public void lockAll() {
        entityManager.createQuery("SELECT c FROM HRMCategory c ORDER BY c.id ASC", HRMCategory.class)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE).getResultList();
    }

    /**
     * Finds the first HRM category matching the given subclass mnemonic and sending facility
     * identifier, returning {@code null} when none exists.
     *
     * @param sendingFacilityId    String sending facility identifier; {@code null} or blank finds only a category
     *                             that is not limited to one facility
     * @param subClassNameMnemonic String subclass mnemonic to match
     * @return HRMCategory first matching row ordered by {@code id ASC}, or {@code null}
     */
    public HRMCategory findByFacilityAndMnemonic(String sendingFacilityId, String subClassNameMnemonic) {
        if (subClassNameMnemonic == null || subClassNameMnemonic.isBlank()) {
            return null;
        }
        boolean hasFacility = sendingFacilityId != null && !sendingFacilityId.isBlank();
        String jpql = hasFacility
                ? "SELECT c FROM HRMCategory c WHERE c.sendingFacilityId = :facility "
                        + "AND c.subClassNameMnemonic = :mnemonic ORDER BY c.id ASC"
                : "SELECT c FROM HRMCategory c WHERE (c.sendingFacilityId IS NULL OR TRIM(c.sendingFacilityId) IN ('', '*')) "
                        + "AND c.subClassNameMnemonic = :mnemonic ORDER BY c.id ASC";
        TypedQuery<HRMCategory> query = entityManager.createQuery(jpql, HRMCategory.class);
        if (hasFacility) {
            query.setParameter("facility", sendingFacilityId);
        }
        query.setParameter("mnemonic", subClassNameMnemonic);
        query.setMaxResults(1);
        List<HRMCategory> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    /**
     * Batch-loads {@link HRMCategory} records for the given primary keys, chunked to avoid
     * oversized {@code IN} clauses.
     *
     * @param ids java.util.Collection of category primary keys
     * @return List of matching {@link HRMCategory} rows ordered by {@code id ASC}
     */
    public List<HRMCategory> findByIds(java.util.Collection<Integer> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<Integer> distinctIds = ids.stream().filter(java.util.Objects::nonNull).distinct().sorted().toList();
        if (distinctIds.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        List<HRMCategory> results = new java.util.ArrayList<>();
        final int batchSize = 500;
        for (int start = 0; start < distinctIds.size(); start += batchSize) {
            List<Integer> batch = distinctIds.subList(start, Math.min(start + batchSize, distinctIds.size()));
            TypedQuery<HRMCategory> query = entityManager.createQuery(
                    "SELECT c FROM HRMCategory c WHERE c.id IN :ids ORDER BY c.id ASC", HRMCategory.class);
            query.setParameter("ids", batch);
            results.addAll(query.getResultList());
        }
        return results;
    }
}
