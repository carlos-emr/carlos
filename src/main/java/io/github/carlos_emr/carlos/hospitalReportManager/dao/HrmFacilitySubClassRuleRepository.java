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
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;

/**
 * Clean-room Spring JPA repository managing facility subclass classification rules
 * stored in SQL table {@code HRMSubClass}.
 *
 * @since 2026-12-18
 */
@Repository
public class HrmFacilitySubClassRuleRepository extends AbstractDaoImpl<HrmFacilitySubClassRule> {

    public HrmFacilitySubClassRuleRepository() {
        super(HrmFacilitySubClassRule.class);
    }

    /**
     * Lists all facility subclass classification rules ordered by {@code id ASC}.
     *
     * @return ordered list of rules
     */
    public List<HrmFacilitySubClassRule> findAllOrdered() {
        TypedQuery<HrmFacilitySubClassRule> query = entityManager.createQuery(
                "SELECT r FROM HrmFacilitySubClassRule r ORDER BY r.id ASC",
                HrmFacilitySubClassRule.class);
        return query.getResultList();
    }

    /**
     * Finds the first exact matching rule for {@code (className, subClassName, sendingFacilityId)}
     * plus optional {@code subClassMnemonic} (filtered only when non-null).
     *
     * @param className         report class name
     * @param subClassName      report subclass name
     * @param sendingFacilityId exact sending facility identifier
     * @param subClassMnemonic  optional subclass mnemonic (ignored when {@code null})
     * @return matching rule or {@code null}
     */
    public HrmFacilitySubClassRule findExactMatch(
            String className,
            String subClassName,
            String sendingFacilityId,
            String subClassMnemonic) {
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM HrmFacilitySubClassRule r "
                        + "WHERE r.className = :className "
                        + "AND r.subClassName = :subClassName "
                        + "AND r.sendingFacilityId = :facility");
        if (subClassMnemonic != null) {
            jpql.append(" AND r.subClassMnemonic = :mnemonic");
        }
        jpql.append(" ORDER BY r.id ASC");

        TypedQuery<HrmFacilitySubClassRule> query =
                entityManager.createQuery(jpql.toString(), HrmFacilitySubClassRule.class);
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        query.setParameter("facility", sendingFacilityId);
        if (subClassMnemonic != null) {
            query.setParameter("mnemonic", subClassMnemonic);
        }
        query.setMaxResults(1);
        List<HrmFacilitySubClassRule> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }

    /**
     * Resolves the most applicable classification rule: attempts exact match for
     * {@code sendingFacilityId} first, then falls back to facility-agnostic matching
     * (wildcard {@code "*"}, blank/null facility, or any facility matching the class/subclass).
     *
     * @param className         report class name
     * @param subClassName      report subclass name
     * @param sendingFacilityId preferred sending facility identifier (may be {@code null})
     * @param subClassMnemonic  optional subclass mnemonic (ignored when {@code null})
     * @return matching rule or {@code null}
     */
    public HrmFacilitySubClassRule findApplicableRule(
            String className,
            String subClassName,
            String sendingFacilityId,
            String subClassMnemonic) {
        if (sendingFacilityId != null && !sendingFacilityId.isBlank()) {
            HrmFacilitySubClassRule exact = findExactMatch(
                    className, subClassName, sendingFacilityId, subClassMnemonic);
            if (exact != null) {
                return exact;
            }
        }

        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM HrmFacilitySubClassRule r "
                        + "WHERE r.className = :className "
                        + "AND r.subClassName = :subClassName");
        if (subClassMnemonic != null) {
            jpql.append(" AND r.subClassMnemonic = :mnemonic");
        }
        jpql.append(" ORDER BY CASE WHEN r.sendingFacilityId = '*' "
                + "OR r.sendingFacilityId IS NULL OR r.sendingFacilityId = '' THEN 0 ELSE 1 END, r.id ASC");

        TypedQuery<HrmFacilitySubClassRule> query =
                entityManager.createQuery(jpql.toString(), HrmFacilitySubClassRule.class);
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        if (subClassMnemonic != null) {
            query.setParameter("mnemonic", subClassMnemonic);
        }
        query.setMaxResults(1);
        List<HrmFacilitySubClassRule> results = query.getResultList();
        return results.isEmpty() ? null : results.get(0);
    }
}
