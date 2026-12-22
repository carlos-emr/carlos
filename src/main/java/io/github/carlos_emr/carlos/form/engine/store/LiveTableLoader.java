/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form.engine.store;

import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Column lists of the relations that the inventory names. They are kept until {@link #forget()}, which every failed or
 * explicit check calls, because the schema of a running site changes only during an upgrade.
 */
@Component
class LiveTableLoader {
    private final StoreJdbc jdbc;
    private final Map<String, Optional<LiveTable>> known = new ConcurrentHashMap<>();

    LiveTableLoader(StoreJdbc jdbc) {
        this.jdbc = jdbc;
    }

    void forget() {
        known.clear();
    }

    Optional<LiveTable> find(String name) {
        var cached = known.get(name);
        if (cached != null) return cached;
        load(List.of(name));
        return known.getOrDefault(name, Optional.empty());
    }

    /** Loads all missing descriptions with one statement. */
    void load(Collection<String> names) {
        var missing = names.stream().filter(name -> !known.containsKey(name)).distinct().toList();
        if (missing.isEmpty()) return;
        record Row(String table, boolean transactional, Column column) { }
        List<Row> rows = jdbc.read(() -> jdbc.sql("""
                SELECT t.TABLE_NAME, t.TABLE_TYPE = 'BASE TABLE' AND COALESCE(t.ENGINE, '') = 'InnoDB' AS transactional, c.COLUMN_NAME, c.DATA_TYPE,
                       c.COLUMN_TYPE LIKE '%unsigned%' AS is_unsigned, c.IS_NULLABLE = 'YES' AS nullable, c.COLUMN_DEFAULT IS NOT NULL
                       AND c.COLUMN_DEFAULT <> 'NULL' AS defaulted, c.EXTRA LIKE '%auto_increment%' AS automatic,
                       COALESCE(c.GENERATION_EXPRESSION, '') <> '' AS is_generated, c.CHARACTER_SET_NAME, COALESCE(c.CHARACTER_MAXIMUM_LENGTH, 0) AS characters,
                       COALESCE(c.CHARACTER_OCTET_LENGTH, 0) AS bytes, COALESCE(c.NUMERIC_PRECISION, c.DATETIME_PRECISION, 0) AS digits, COALESCE(c.NUMERIC_SCALE, -1) AS scale
                  FROM information_schema.TABLES t
                  JOIN information_schema.COLUMNS c ON c.TABLE_SCHEMA = t.TABLE_SCHEMA AND c.TABLE_NAME = t.TABLE_NAME
                 WHERE t.TABLE_SCHEMA = DATABASE() AND t.TABLE_NAME IN (:names)
                 ORDER BY t.TABLE_NAME, c.ORDINAL_POSITION""").param("names", missing)
                .query((row, index) -> new Row(row.getString(1), row.getBoolean(2), new Column(row.getString(3), row.getString(4).toLowerCase(java.util.Locale.ROOT),
                        row.getBoolean(5), row.getBoolean(6), row.getBoolean(7), row.getBoolean(8), row.getBoolean(9), row.getString(10),
                        row.getLong(11), row.getLong(12), row.getInt(13), row.getInt(14)))).list());
        for (String name : missing) {
            var columns = new LinkedHashMap<String, Column>();
            boolean transactional = false;
            // The names may be compared without case. Only the exact relation counts.
            for (Row row : rows) {
                if (!row.table().equals(name)) continue;
                transactional = row.transactional();
                columns.put(row.column().name(), row.column());
            }
            // A relation that does not exist yet is asked for again: an import or a restore can add it.
            if (!columns.isEmpty()) known.put(name, Optional.of(new LiveTable(name, transactional, columns)));
        }
    }
}
