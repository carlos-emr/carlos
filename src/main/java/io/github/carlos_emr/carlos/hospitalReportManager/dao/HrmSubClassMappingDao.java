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
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmSubClassMapping;
import org.springframework.stereotype.Repository;

/**
 * Clean-room Spring JPA repository for facility subclass-to-category mappings in table {@code HRMSubClass}.
 *
 * @since 2026-12-18
 */
@Repository
public class HrmSubClassMappingDao extends AbstractDaoImpl<HrmSubClassMapping> {

    public HrmSubClassMappingDao() {
        super(HrmSubClassMapping.class);
    }

    @SuppressWarnings("unchecked")
    public List<HrmSubClassMapping> findAll() {
        Query query = entityManager.createQuery("SELECT x FROM HrmSubClassMapping x ORDER BY x.id ASC");
        return query.getResultList();
    }

    /**
     * Exact lookup by report class, subclass, sending facility, and optional mnemonic.
     *
     * @param className String report class name
     * @param subClassName String report subclass name
     * @param subClassMnemonic String optional mnemonic (filtered only when non-null)
     * @param sendingFacilityId String sending facility code
     * @return HrmSubClassMapping first matching mapping ordered by id, or {@code null}
     */
    @SuppressWarnings("unchecked")
    public HrmSubClassMapping findExact(
            String className,
            String subClassName,
            String subClassMnemonic,
            String sendingFacilityId) {
        StringBuilder jpql = new StringBuilder(200);
        jpql.append("SELECT x FROM HrmSubClassMapping x "
                + "WHERE x.className = :className "
                + "AND x.subClassName = :subClassName "
                + "AND x.sendingFacilityId = :sendingFacilityId");
        if (subClassMnemonic != null) {
            jpql.append(" AND x.subClassMnemonic = :subClassMnemonic");
        }
        jpql.append(" ORDER BY x.id ASC");

        Query query = entityManager.createQuery(jpql.toString());
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        query.setParameter("sendingFacilityId", sendingFacilityId);
        if (subClassMnemonic != null) {
            query.setParameter("subClassMnemonic", subClassMnemonic);
        }
        query.setMaxResults(1);
        List<HrmSubClassMapping> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    /**
     * Resolves the best applicable mapping: attempts an exact sending-facility match first, then
     * falls back to a facility-agnostic match on class, subclass, and optional mnemonic.
     *
     * @param className String report class name
     * @param subClassName String report subclass name
     * @param subClassMnemonic String optional mnemonic (filtered only when non-null)
     * @param sendingFacilityId String sending facility code
     * @return HrmSubClassMapping matched mapping, or {@code null}
     */
    @SuppressWarnings("unchecked")
    public HrmSubClassMapping findApplicable(
            String className,
            String subClassName,
            String subClassMnemonic,
            String sendingFacilityId) {
        if (sendingFacilityId != null) {
            HrmSubClassMapping exact = findExact(className, subClassName, subClassMnemonic, sendingFacilityId);
            if (exact != null) {
                return exact;
            }
        }
        StringBuilder jpql = new StringBuilder(180);
        jpql.append("SELECT x FROM HrmSubClassMapping x "
                + "WHERE x.className = :className "
                + "AND x.subClassName = :subClassName");
        if (subClassMnemonic != null) {
            jpql.append(" AND x.subClassMnemonic = :subClassMnemonic");
        }
        jpql.append(" ORDER BY x.id ASC");

        Query query = entityManager.createQuery(jpql.toString());
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        if (subClassMnemonic != null) {
            query.setParameter("subClassMnemonic", subClassMnemonic);
        }
        query.setMaxResults(1);
        List<HrmSubClassMapping> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }
}
