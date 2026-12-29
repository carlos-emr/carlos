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
package io.github.carlos_emr.carlos.form;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import org.hibernate.dialect.H2Dialect;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.spi.SessionFactoryImplementor;

/** Physical columns for registry-approved legacy forms. Site-specific columns can be absent from their entities. */
public final class LegacyFormColumns {
    private LegacyFormColumns() { }

    /**
     * Double backticks for MariaDB. Hibernate parses native query parameters before sending SQL to MariaDB
     * and does not recognize backtick delimiters. Escape its metacharacters as well, including the escape itself.
     */
    public static String quote(String identifier) {
        var quoted = new StringBuilder("`");
        for (int i = 0; i < identifier.length(); i++) {
            char character = identifier.charAt(i);
            if (character == '`') quoted.append('`');
            if ("\\'\"?:-/".indexOf(character) >= 0) quoted.append('\\');
            quoted.append(character);
        }
        return quoted.append('`').toString();
    }

    public static boolean isH2(EntityManager em) {
        var factory = em.getEntityManagerFactory().unwrap(SessionFactoryImplementor.class);
        var dialect = factory.getJdbcServices().getDialect();
        if (dialect instanceof H2Dialect) return true;
        if (dialect instanceof MySQLDialect) return false;
        throw new IllegalStateException("Unsupported native form database");
    }

    public record Column(String name, String type, boolean nullable) {
        public String quoted() {
            return quote(name);
        }

        public boolean numeric() {
            return switch (type) {
                case "bit", "boolean", "tinyint", "smallint", "mediumint", "int", "integer", "bigint",
                        "float", "real", "double", "double precision", "decimal", "numeric" -> true;
                default -> false;
            };
        }

        /** An unversioned XML archive represents nulls as empty elements. Preserve text literally. */
        public boolean blankMeansNull() {
            return nullable && (numeric() || switch (type) {
                case "date", "time", "datetime", "timestamp", "timestamp with time zone", "time with time zone" -> true;
                default -> false;
            });
        }
    }

    public static List<Column> read(EntityManager em, String table) {
        boolean h2 = isH2(em);
        String query = h2 ? """
                SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_SCHEMA = CURRENT_SCHEMA() AND LOWER(TABLE_NAME) = LOWER(?) ORDER BY ORDINAL_POSITION
                """ : """
                SELECT COLUMN_NAME, DATA_TYPE, IS_NULLABLE FROM information_schema.COLUMNS
                 WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND (@@lower_case_table_names <> 0 OR BINARY TABLE_NAME = BINARY ?)
                 ORDER BY ORDINAL_POSITION
                """;
        var columns = new ArrayList<Column>();
        var metadata = em.createNativeQuery(query, Tuple.class).setParameter(1, table);
        if (!h2) metadata.setParameter(2, table);
        for (Object result : metadata.getResultList()) {
            Tuple row = (Tuple) result;
            columns.add(new Column(row.get(0, String.class), row.get(1, String.class).toLowerCase(Locale.ROOT), "YES".equals(row.get(2))));
        }
        if (columns.isEmpty()) throw new FormStorageUnavailableException();
        return List.copyOf(columns);
    }

    /** Preserve zero dates, fractional seconds and numeric flags, including non-boolean values in TINYINT(1). */
    public static String projection(EntityManager em, List<Column> columns) {
        boolean h2 = isH2(em);
        return columns.stream().map(column -> {
            String value = column.quoted();
            if (!h2 && column.type().equals("bit")) value += " + 0";
            return "CAST(" + value + (h2 ? " AS VARCHAR)" : " AS CHAR)") + " AS " + column.quoted();
        }).collect(Collectors.joining(","));
    }
}
