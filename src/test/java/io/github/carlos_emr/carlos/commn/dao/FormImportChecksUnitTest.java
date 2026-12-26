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

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.util.LinkedHashMap;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
class FormImportChecksUnitTest {
    @ParameterizedTest
    @CsvSource({"true, 10, false, false, true", "false, 10, false, false, false", "true, 9, false, false, false",
            "true, 10, true, false, false", "true, 10, false, true, false"})
    void shouldRequireOneMatchingTransactionalTableAndInstant(boolean found, long epoch, boolean wasNull,
                                                              boolean another, boolean valid) throws Exception {
        var connection = mock(Connection.class);
        var metadata = mock(DatabaseMetaData.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(connection.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("MariaDB");
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(found, another);
        when(rows.getLong(1)).thenReturn(epoch);
        when(rows.wasNull()).thenReturn(wasNull);
        if (valid) {
            FormImportChecks.requireStorage(connection, "formInvoice", "19700101000010", 10);
        } else {
            assertThatThrownBy(() -> FormImportChecks.requireStorage(connection, "formInvoice", "19700101000010", 10))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("InnoDB");
        }
        verify(statement).setString(1, "19700101000010");
        verify(statement).setString(2, "formInvoice");
        verify(rows).close();
        verify(statement).close();
    }

    @Test
    void shouldNormalizeOnlyLegacyNullableNumbersAndDates() {
        int nullable = ResultSetMetaData.columnNullable;
        assertThat(FormImportChecks.equivalent("0.0", "0", Types.DOUBLE, nullable, false)).isTrue();
        assertThat(FormImportChecks.equivalent("0.0", "0", Types.DOUBLE, nullable, true)).isFalse();
        assertThat(FormImportChecks.equivalent("0.0", "0.1", Types.DOUBLE, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent("0.0", "?", Types.DOUBLE, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, " ", Types.TIMESTAMP, nullable, false)).isTrue();
        assertThat(FormImportChecks.equivalent(null, " ", Types.VARCHAR, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "X", Types.VARCHAR, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent("", null, Types.VARCHAR, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "", Types.VARCHAR, nullable, true)).isFalse();
        assertThat(FormImportChecks.equivalent(null, "", Types.VARCHAR, nullable, false)).isTrue();
        assertThat(FormImportChecks.equivalent("0001", "1", Types.VARCHAR, nullable, false)).isFalse();
        assertThat(FormImportChecks.equivalent(null, null, Types.VARCHAR, nullable, true)).isTrue();
    }

    @Test
    void shouldRefusePhysicalAliasesEvenWhenTheFirstValueIsNull() throws Exception {
        var rows = mock(ResultSet.class);
        var metadata = mock(ResultSetMetaData.class);
        when(rows.getMetaData()).thenReturn(metadata);
        when(metadata.getColumnCount()).thenReturn(1);
        when(metadata.getColumnName(1)).thenReturn("notes");
        var values = new LinkedHashMap<String, String>();
        values.put("notes", null);
        values.put("NOTES", "other");
        assertThatThrownBy(() -> FormImportChecks.matches(rows, values, true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("duplicate");
    }
}
