/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.dao;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.integration.olis.model.OlisResultNomenclature;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Persistence DAO for OLIS Test Result ({@code LOINC}) nomenclature rows in
 * {@code olis_result_nomenclature}.
 *
 * @since 2026-12-20
 */
public class OlisResultNomenclatureDao extends AbstractDaoImpl<OlisResultNomenclature> {

    /** Constructs the DAO bound to {@link OlisResultNomenclature}. */
    public OlisResultNomenclatureDao() {
        super(OlisResultNomenclature.class);
    }

    /**
     * Finds a result nomenclature row by exact LOINC code.
     *
     * @param code String OLIS Test Result LOINC code
     * @return Optional containing matching row if present
     */
    public Optional<OlisResultNomenclature> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(entityManager.find(OlisResultNomenclature.class, code.trim()));
    }

    /**
     * Idempotently inserts or updates a result nomenclature entry.
     *
     * @param entry OlisResultNomenclature entity
     * @return OlisResultNomenclature persisted entity
     */
    public OlisResultNomenclature upsert(OlisResultNomenclature entry) {
        OlisResultNomenclature existing = entityManager.find(OlisResultNomenclature.class, entry.getCode());
        if (existing == null) {
            entityManager.persist(entry);
            return entry;
        }
        existing.setName(entry.getName());
        existing.setCategory(entry.getCategory());
        existing.setUnits(entry.getUnits());
        existing.setActive(entry.isActive());
        existing.setNomenclatureVersion(entry.getNomenclatureVersion());
        existing.setLastUpdateUser(entry.getLastUpdateUser());
        existing.setLastUpdateDate(entry.getLastUpdateDate());
        return entityManager.merge(existing);
    }

    /**
     * Searches active result nomenclature entries by code or name substring (case-insensitive).
     * What was typed in full comes first, then what begins with it: the published lists hold more
     * matches for a common test than the cap lets through, and it must not cut off the test itself.
     *
     * @param query      String search term (blank returns first {@code maxResults} active rows)
     * @param maxResults int result cap (bounded to 1..200)
     * @return List&lt;OlisResultNomenclature&gt; matching entries
     */
    public List<OlisResultNomenclature> search(String query, int maxResults) {
        int limit = Math.max(1, Math.min(maxResults, 200));
        if (query == null || query.isBlank()) {
            TypedQuery<OlisResultNomenclature> q = entityManager.createQuery(
                    "SELECT r FROM OlisResultNomenclature r WHERE r.active = true "
                            + "ORDER BY r.category ASC, r.code ASC",
                    OlisResultNomenclature.class);
            q.setMaxResults(limit);
            return q.getResultList();
        }
        String typed = query.trim().toLowerCase(Locale.ROOT);
        String escaped = escapeLike(typed);
        TypedQuery<OlisResultNomenclature> q = entityManager.createQuery(
                "SELECT r FROM OlisResultNomenclature r WHERE r.active = true "
                        + "AND (LOWER(r.code) LIKE :pattern ESCAPE '!' OR LOWER(r.name) LIKE :pattern ESCAPE '!') "
                        + "ORDER BY CASE WHEN LOWER(r.name) = :typed OR LOWER(r.code) = :typed THEN 0 "
                        + "WHEN LOWER(r.name) LIKE :start ESCAPE '!' OR LOWER(r.code) LIKE :start ESCAPE '!' THEN 1 "
                        + "ELSE 2 END, r.name ASC, r.code ASC",
                OlisResultNomenclature.class);
        q.setParameter("pattern", "%" + escaped + "%");
        q.setParameter("typed", typed);
        q.setParameter("start", escaped + "%");
        q.setMaxResults(limit);
        return q.getResultList();
    }

    /**
     * Flushes and clears the JPA persistence context during bulk nomenclature imports.
     */
    public void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    /**
     * Counts all rows currently loaded in {@code olis_result_nomenclature}.
     *
     * @return long total row count
     */
    public long countAll() {
        TypedQuery<Long> q = entityManager.createQuery(
                "SELECT COUNT(r) FROM OlisResultNomenclature r", Long.class);
        Long count = q.getSingleResult();
        return count == null ? 0L : count;
    }

    private static String escapeLike(String raw) {
        return raw.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}
