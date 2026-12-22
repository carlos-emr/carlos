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
package io.github.carlos_emr.carlos.form.structured.rourke;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** What the storage check makes of the columns that MariaDB reports. */
@Tag("unit")
@Tag("form")
class RourkeStoreLayoutUnitTest {
    /** One row of the check, in its order: table, engine, column, type, key, extra, nullable. */
    private static List<String> column(String table, String name, String type, boolean primary, String nullable) {
        return List.of(table, "InnoDB", name, type, primary ? "PRI" : "", "ID".equals(name) ? "auto_increment" : "", nullable);
    }

    private static List<List<String>> layout(RourkeEdition edition) {
        var columns = new ArrayList<List<String>>();
        edition.types.forEach((name, type) -> columns.add(column(edition.table, name, type, "ID".equals(name), "NO")));
        columns.add(column("form_boolean_value", "form_name", "varchar(50)", true, "NO"));
        columns.add(column("form_boolean_value", "form_id", "int(10)", true, "NO"));
        columns.add(column("form_boolean_value", "field_name", "varchar(50)", true, "NO"));
        columns.add(column("form_boolean_value", "value", "tinyint(1)", false, "YES"));
        if (!edition.noteKeys.isEmpty()) {
            columns.add(column("native_form_note", "form_class", "varchar(64)", true, "NO"));
            columns.add(column("native_form_note", "form_id", "int(10)", true, "NO"));
            columns.add(column("native_form_note", "demographic_no", "int(10)", true, "NO"));
            columns.add(column("native_form_note", "note_key", "varchar(64)", true, "NO"));
            columns.add(column("native_form_note", "note_text", "mediumtext", false, "NO"));
            columns.add(column("native_form_note", "lastUpdateUser", "varchar(100)", false, "NO"));
            columns.add(column("native_form_note", "lastUpdateDate", "timestamp", false, "NO"));
        }
        return columns;
    }

    private static RourkeStore store(RourkeEdition edition, List<List<String>> columns) throws SQLException {
        var connection = mock(Connection.class);
        var query = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        var position = new AtomicInteger(-1);
        when(connection.prepareStatement(anyString())).thenReturn(query);
        when(query.executeQuery()).thenReturn(rows);
        when(rows.next()).thenAnswer(_ -> position.incrementAndGet() < columns.size());
        when(rows.getString(anyInt())).thenAnswer(call -> columns.get(position.get()).get(call.<Integer>getArgument(0) - 1));
        return new RourkeStore(connection, edition);
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldAcceptTheTables_withTheColumnsThatTheImportKeeps(RourkeEdition edition) throws SQLException {
        var columns = layout(edition);
        assertThat(store(edition, columns).transactional()).isTrue();

        columns.add(column(edition.table, "import_archived_ID", "int(10)", false, "YES"));
        columns.add(column("form_boolean_value", "import_archived_extra", "varchar(9)", false, "YES"));

        assertThat(store(edition, columns).transactional()).isTrue();
    }

    @Test
    void shouldRefuseAnyOtherColumn_whichAFormDoesNotKnow() throws SQLException {
        for (var unknown : List.of(column(RourkeSchema.TABLE, "unrelated", "varchar(9)", false, "YES"),
                column(RourkeSchema.TABLE, "import_archived_ID", "int(10)", false, "NO"))) {
            var columns = layout(RourkeEdition.GUIDE_2017);
            columns.add(unknown);
            var store = store(RourkeEdition.GUIDE_2017, columns);
            assertThatThrownBy(store::transactional).isInstanceOf(IllegalStateException.class);
        }
    }
}
