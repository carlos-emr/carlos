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
package io.github.carlos_emr.carlos.form.structured.persistence;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Set;

/** Storage checks shared by the native ledger and legacy multi-table form writers. */
public final class TransactionalFormTables {
    private static final String IMPORT_ARCHIVE = "import_archived_";

    private TransactionalFormTables() {}

    /**
     * The OSCAR 19 import keeps a source column without a place in CARLOS beside the live columns of the same table. Such a
     * column belongs to no form: it is neither read nor written here, so a new revision leaves it NULL.
     *
     * @param column name of a live column
     * @param nullable whether a row may leave it out
     * @return true when a form's storage check has to pass over it
     */
    public static boolean isImportArchive(String column, boolean nullable) {
        return nullable && column.regionMatches(true, 0, IMPORT_ARCHIVE, 0, IMPORT_ARCHIVE.length());
    }

    /**
     * Check each participant on the connection that will perform the write.
     *
     * @param connection the writer's transaction-bound connection
     * @param tables the required table names, bound as values
     * @return false for a missing or ambiguous table, a view or a nontransactional engine
     * @throws SQLException if the storage metadata cannot be queried
     */
    public static boolean available(Connection connection, Set<String> tables) throws SQLException {
        String sql = switch (connection.getMetaData().getDatabaseProductName()) {
            case "MariaDB", "MySQL" -> """
                    SELECT TABLE_NAME FROM information_schema.TABLES
                    WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ?
                      AND TABLE_TYPE = 'BASE TABLE' AND ENGINE = 'InnoDB'
                    """;
            // Embedded integration tests use transactional H2 base tables.
            case "H2" -> """
                    SELECT TABLE_NAME FROM INFORMATION_SCHEMA.TABLES
                    WHERE TABLE_SCHEMA = CURRENT_SCHEMA() AND TABLE_NAME = UPPER(?)
                      AND TABLE_TYPE = 'BASE TABLE'
                    """;
            default -> throw new IllegalStateException("Unsupported native form database");
        };
        try (var query = connection.prepareStatement(sql)) {
            for (String name : tables) {
                query.setString(1, name);
                try (var rows = query.executeQuery()) {
                    if (!rows.next() || rows.next()) return false;
                }
            }
        }
        return true;
    }
}
