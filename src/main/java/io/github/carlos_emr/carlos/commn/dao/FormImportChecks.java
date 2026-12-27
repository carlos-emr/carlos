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

package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.form.LegacyFormColumns;
import io.github.carlos_emr.carlos.form.LegacyFormColumns.Column;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Physical checks shared by preflight, replay and post-insert verification in the import transaction. */
final class FormImportChecks {
    private FormImportChecks() {}

    static void requireStorage(EntityManager em, String table, String edited, long expectedEpoch) {
        if (LegacyFormColumns.isH2(em)) return;
        var rows = em.createNativeQuery("""
                SELECT UNIX_TIMESTAMP(?) FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=?
                   AND TABLE_TYPE='BASE TABLE' AND ENGINE='InnoDB'
                """).setParameter(1, edited).setParameter(2, table).getResultList();
        if (rows.size() != 1 || !(rows.getFirst() instanceof Number epoch) || epoch.longValue() != expectedEpoch) {
            throw new IllegalStateException("XML restore requires one InnoDB table and matching clinic and database clocks");
        }
    }

    static boolean matches(List<?> rows, List<Column> columns, Map<String, String> values, boolean explicitNulls) {
        Map<String, Column> names = new HashMap<>();
        for (var column : columns) names.put(column.name().toLowerCase(Locale.ROOT), column);
        Map<Column, String> supplied = new HashMap<>();
        for (var field : values.entrySet()) {
            Column column = names.get(field.getKey().toLowerCase(Locale.ROOT));
            if (column == null || supplied.containsKey(column)) throw new IllegalArgumentException("Unknown or duplicate form import column");
            supplied.put(column, field.getValue());
        }
        if (rows.isEmpty()) return false;
        if (rows.size() != 1) throw new IllegalStateException("Ambiguous form archive identity");
        Tuple row = (Tuple) rows.getFirst();
        for (var field : supplied.entrySet()) {
            Column column = field.getKey();
            String saved = Objects.toString(row.get(column.name()), null);
            if (!equivalent(saved, field.getValue(), column, explicitNulls)) {
                throw new IllegalStateException("Form archive conflicts with stored answers");
            }
        }
        return true;
    }

    static boolean equivalent(String saved, String value, Column column, boolean explicitNulls) {
        if (Objects.equals(saved, value)) return true;
        if (explicitNulls || value == null) return false;
        if (saved == null) {
            // Old writers emitted an empty element for every SQL NULL. Legacy INSERT also
            // collapses whitespace on nullable numbers and dates, never on character columns.
            return value.isEmpty() || (value.isBlank() && column.blankMeansNull());
        }
        return column.numeric() && sameNumber(saved, value);
    }

    private static boolean sameNumber(String left, String right) {
        try {
            return new BigDecimal(left).compareTo(new BigDecimal(right.trim())) == 0;
        } catch (NumberFormatException _) {
            return false;
        }
    }
}
