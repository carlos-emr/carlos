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
import io.github.carlos_emr.carlos.hospitalReportManager.model.HrmFacilitySubClassRule;
import jakarta.persistence.TypedQuery;
import java.util.List;
import org.springframework.stereotype.Repository;

/**
 * Persistence repository managing facility-scoped and wildcard HRM subclass classification
 * rules stored in SQL table {@code HRMSubClass}.
 *
 * @since 2026-12-19
 */
@Repository
public class HrmFacilitySubClassRuleRepository extends AbstractDaoImpl<HrmFacilitySubClassRule> {

    private static final String WILDCARD_FACILITY = "*";

    /**
     * Constructs the repository bound to {@link HrmFacilitySubClassRule}.
     */
    public HrmFacilitySubClassRuleRepository() {
        super(HrmFacilitySubClassRule.class);
    }

    /**
     * Lists all configured subclass rules ordered deterministically by primary key ascending.
     *
     * @return List of all {@link HrmFacilitySubClassRule} rows ordered by {@code id ASC}
     */
    public List<HrmFacilitySubClassRule> findAllOrdered() {
        TypedQuery<HrmFacilitySubClassRule> query = entityManager.createQuery(
                "SELECT r FROM HrmFacilitySubClassRule r ORDER BY r.id ASC",
                HrmFacilitySubClassRule.class);
        return query.getResultList();
    }

    /**
     * Looks up a rule matching exact {@code className}, {@code subClassName},
     * {@code sendingFacilityId}, and optional {@code subClassMnemonic} (applied only when
     * non-null), ordered by {@code id ASC}.
     *
     * @param className         String HRM report class name
     * @param subClassName      String HRM report subclass name
     * @param sendingFacilityId String exact sending facility identifier
     * @param subClassMnemonic  String optional subclass mnemonic ({@code null} skips mnemonic predicate)
     * @return HrmFacilitySubClassRule first matching rule, or {@code null} if absent
     */
    public HrmFacilitySubClassRule findExact(
            String className, String subClassName, String sendingFacilityId, String subClassMnemonic) {
        String normalizedMnemonic = normalizeMnemonic(subClassMnemonic);
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM HrmFacilitySubClassRule r "
                        + "WHERE r.className = :className "
                        + "AND r.subClassName = :subClassName "
                        + "AND r.sendingFacilityId = :facility");
        if (normalizedMnemonic != null) {
            jpql.append(" AND r.subClassMnemonic = :mnemonic");
        } else {
            jpql.append(" AND (r.subClassMnemonic IS NULL OR TRIM(r.subClassMnemonic) = '')");
        }
        jpql.append(" ORDER BY r.id ASC");

        TypedQuery<HrmFacilitySubClassRule> query =
                entityManager.createQuery(jpql.toString(), HrmFacilitySubClassRule.class);
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        query.setParameter("facility", sendingFacilityId);
        if (normalizedMnemonic != null) {
            query.setParameter("mnemonic", normalizedMnemonic);
        }
        query.setMaxResults(1);
        List<HrmFacilitySubClassRule> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * Finds the applicable classification rule by trying an exact facility match first,
     * then falling back to a wildcard ({@code "*"} / blank) or facility-agnostic rule matching
     * {@code className}, {@code subClassName}, and {@code subClassMnemonic} (falling back from a
     * non-blank mnemonic to a blank-mnemonic rule only when no exact-mnemonic rule matches),
     * ordered deterministically by {@code id ASC}.
     *
     * @param className         String HRM report class name
     * @param subClassName      String HRM report subclass name
     * @param sendingFacilityId String incoming report sending facility identifier
     * @param subClassMnemonic  String optional subclass mnemonic
     * @return HrmFacilitySubClassRule best matching rule, or {@code null} if absent
     */
    public HrmFacilitySubClassRule findApplicable(
            String className, String subClassName, String sendingFacilityId, String subClassMnemonic) {
        String normalizedMnemonic = normalizeMnemonic(subClassMnemonic);
        HrmFacilitySubClassRule matched = findApplicableForMnemonic(
                className, subClassName, sendingFacilityId, normalizedMnemonic);
        if (matched != null || normalizedMnemonic == null) {
            return matched;
        }
        // Fall back to blank-mnemonic default rule for this class/subclass when no specific mnemonic rule exists.
        return findApplicableForMnemonic(className, subClassName, sendingFacilityId, null);
    }

    private HrmFacilitySubClassRule findApplicableForMnemonic(
            String className, String subClassName, String sendingFacilityId, String normalizedMnemonic) {
        if (sendingFacilityId != null && !sendingFacilityId.isBlank()) {
            HrmFacilitySubClassRule exact =
                    findExact(className, subClassName, sendingFacilityId, normalizedMnemonic);
            if (exact != null) {
                return exact;
            }
        }

        // First try explicit wildcard / blank facility rules.
        HrmFacilitySubClassRule wildcard =
                findWildcardOrBlankFacility(className, subClassName, normalizedMnemonic);
        if (wildcard != null) {
            return wildcard;
        }

        // Finally fall back to any facility-agnostic rule matching class/subclass and exact mnemonic tier.
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM HrmFacilitySubClassRule r "
                        + "WHERE r.className = :className "
                        + "AND r.subClassName = :subClassName");
        if (normalizedMnemonic != null) {
            jpql.append(" AND r.subClassMnemonic = :mnemonic");
        } else {
            jpql.append(" AND (r.subClassMnemonic IS NULL OR TRIM(r.subClassMnemonic) = '')");
        }
        jpql.append(" ORDER BY r.id ASC");

        TypedQuery<HrmFacilitySubClassRule> query =
                entityManager.createQuery(jpql.toString(), HrmFacilitySubClassRule.class);
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        if (normalizedMnemonic != null) {
            query.setParameter("mnemonic", normalizedMnemonic);
        }
        query.setMaxResults(1);
        List<HrmFacilitySubClassRule> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private HrmFacilitySubClassRule findWildcardOrBlankFacility(
            String className, String subClassName, String normalizedMnemonic) {
        StringBuilder jpql = new StringBuilder(
                "SELECT r FROM HrmFacilitySubClassRule r "
                        + "WHERE r.className = :className "
                        + "AND r.subClassName = :subClassName "
                        + "AND (r.sendingFacilityId = :wildcard OR TRIM(r.sendingFacilityId) = '')");
        if (normalizedMnemonic != null) {
            jpql.append(" AND r.subClassMnemonic = :mnemonic");
        } else {
            jpql.append(" AND (r.subClassMnemonic IS NULL OR TRIM(r.subClassMnemonic) = '')");
        }
        jpql.append(" ORDER BY r.id ASC");

        TypedQuery<HrmFacilitySubClassRule> query =
                entityManager.createQuery(jpql.toString(), HrmFacilitySubClassRule.class);
        query.setParameter("className", className);
        query.setParameter("subClassName", subClassName);
        query.setParameter("wildcard", WILDCARD_FACILITY);
        if (normalizedMnemonic != null) {
            query.setParameter("mnemonic", normalizedMnemonic);
        }
        query.setMaxResults(1);
        List<HrmFacilitySubClassRule> rows = query.getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static String normalizeMnemonic(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }
}
