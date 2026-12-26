/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Tuple;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/** Scalar projections for provincial tables and legacy values that cannot be hydrated as chart entities. */
@Component
class ChartQueries {
    @PersistenceContext
    EntityManager em;

    ChartQueries() { }

    ChartQueries(EntityManager em) {
        this.em = em;
    }

    /** Hibernate maps an empty fixed CHAR(1) to a space. Keep empty, null and untrimmed VARCHAR values distinct. */
    static String text(Tuple row, String field) {
        Object value = row.get(field);
        if (value instanceof Character character && character == ' ') return "";
        return Objects.toString(value, null);
    }

    @SuppressWarnings("unchecked")
    List<Tuple> rows(String sql, Map<String, ?> parameters) {
        var query = em.createNativeQuery(sql, Tuple.class);
        parameters.forEach(query::setParameter);
        return query.getResultList();
    }
}
