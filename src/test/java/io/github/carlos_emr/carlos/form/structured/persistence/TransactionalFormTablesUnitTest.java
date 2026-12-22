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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("form")
class TransactionalFormTablesUnitTest {
    private static final String FLAGS = "form_boolean_value";
    private static final Set<String> REQUIRED = Set.of(FLAGS);

    private static Connection transaction(String product) throws SQLException {
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn(product);
        return connection;
    }

    @ParameterizedTest
    @ValueSource(strings = {"MariaDB", "MySQL"})
    void shouldRequireExactlyOneTransactionalBaseTableOnTheWritingConnection(String product) throws SQLException {
        var connection = transaction(product);
        var query = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true, true);

        assertThat(TransactionalFormTables.available(connection, REQUIRED)).isFalse();
        var sql = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(connection).prepareStatement(sql.capture());
        assertThat(sql.getValue()).contains("TABLE_SCHEMA = DATABASE()", "TABLE_NAME = ?",
                "TABLE_TYPE = 'BASE TABLE'", "ENGINE = 'InnoDB'").doesNotContain(FLAGS);
        verify(query).setString(1, FLAGS);
        verify(rows).close();
        verify(query).close();
    }

    /** A column that a new row has to fill is never passed over, whatever its name is. */
    @ParameterizedTest
    @CsvSource({"import_archived_ID,true,true", "IMPORT_ARCHIVED_id,true,true", "import_archived_ID,false,false",
            "import_archivedID,true,false", "x_import_archived_ID,true,false", "ID,true,false"})
    void shouldPassOverOnlyTheColumns_thatTheImportKeeps(String column, boolean nullable, boolean expected) {
        assertThat(TransactionalFormTables.isImportArchive(column, nullable)).isEqualTo(expected);
    }

    @Test
    void shouldRefuseAnUnknownDatabaseBeforeAttemptingAnyStatement() throws SQLException {
        var transaction = transaction("unknown");
        assertThatThrownBy(() -> TransactionalFormTables.available(transaction, REQUIRED))
                .isInstanceOf(IllegalStateException.class);
        verify(transaction, never()).prepareStatement(anyString());
    }
}
