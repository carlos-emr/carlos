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

package io.github.carlos_emr.carlos.commn.dao;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Physical checks shared by preflight, replay and post-insert verification in the import transaction. */
final class FormImportChecks {
    private FormImportChecks() {}

    static void requireStorage(Connection connection, String table, String edited, long expectedEpoch)
            throws SQLException {
        // The integration database has transactional tables and no MariaDB session time zone.
        if ("H2".equals(connection.getMetaData().getDatabaseProductName())) return;
        try (var check = connection.prepareStatement("""
                SELECT UNIX_TIMESTAMP(?) FROM information_schema.TABLES
                 WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=?
                   AND TABLE_TYPE='BASE TABLE' AND ENGINE='InnoDB'
                """)) {
            check.setString(1, edited);
            check.setString(2, table);
            try (var rows = check.executeQuery()) {
                if (!rows.next() || rows.getLong(1) != expectedEpoch || rows.wasNull() || rows.next()) {
                    throw new IllegalStateException("XML restore requires one InnoDB table and matching clinic and database clocks");
                }
            }
        }
    }

    static boolean matches(ResultSet rows, Map<String, String> values, boolean explicitNulls) throws SQLException {
        var metadata = rows.getMetaData();
        Map<String, Integer> indexes = new HashMap<>();
        for (int i = 1; i <= metadata.getColumnCount(); i++) {
            indexes.put(metadata.getColumnName(i).toLowerCase(Locale.ROOT), i);
        }
        Map<Integer, String> supplied = new HashMap<>();
        for (var field : values.entrySet()) {
            Integer index = indexes.get(field.getKey().toLowerCase(Locale.ROOT));
            if (index == null || supplied.containsKey(index)) {
                throw new IllegalArgumentException("Unknown or duplicate form import column");
            }
            supplied.put(index, field.getValue());
        }
        if (!rows.next()) return false;
        for (var field : supplied.entrySet()) {
            int index = field.getKey();
            String saved = rows.getString(index);
            if (!equivalent(saved, field.getValue(), metadata.getColumnType(index), metadata.isNullable(index), explicitNulls)) {
                throw new IllegalStateException("Form archive conflicts with stored answers");
            }
        }
        if (rows.next()) throw new IllegalStateException("Ambiguous form archive identity");
        return true;
    }

    static boolean equivalent(String saved, String value, int type, int nullable, boolean explicitNulls) {
        if (Objects.equals(saved, value)) return true;
        if (explicitNulls || value == null) return false;
        if (saved == null) {
            // Old writers emitted an empty element for every SQL NULL. Legacy INSERT also
            // collapses whitespace on nullable numbers and dates, never on character columns.
            return value.isEmpty() || (value.isBlank()
                    && EncounterFormDaoImpl.isNullableNonCharacterColumn(type, nullable));
        }
        return switch (type) {
            case Types.BIT, Types.BOOLEAN, Types.TINYINT, Types.SMALLINT, Types.INTEGER, Types.BIGINT,
                    Types.FLOAT, Types.REAL, Types.DOUBLE, Types.NUMERIC, Types.DECIMAL -> sameNumber(saved, value);
            default -> false;
        };
    }

    private static boolean sameNumber(String left, String right) {
        try {
            return new BigDecimal(left).compareTo(new BigDecimal(right.trim())) == 0;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }
}
