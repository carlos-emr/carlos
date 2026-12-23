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
package io.github.carlos_emr.carlos.form.structured.row;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import io.github.carlos_emr.carlos.form.engine.store.StoreDatabase;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.StorageUnavailable;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/** Row storage on the real tables of a province. {@link StoreDatabase} says how the database is named. Nothing is committed in a table of a form. */
@Tag("integration")
@Tag("form")
class NativeRowMariaDbIntegrationTest {
    private static final String TABLE = "formFakeWidth";
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.STRICT);
    }

    @AfterEach
    void close() throws SQLException {
        if (database == null) return;
        database.sql("DROP TABLE IF EXISTS " + TABLE);
        database.close();
    }

    private Connection connection() throws SQLException {
        var connection = database.dataSource().getConnection();
        connection.setAutoCommit(false);
        return connection;
    }

    private static Map<String, String> values(NativeRowForm form) {
        var values = NativeRowStorageIntegrationTest.imported(form);
        values.put("demographic_no", Integer.toString(StoreDatabase.PATIENT));
        return values;
    }

    private static void savesAndReads(NativeRowStore store, NativeRowForm form) throws SQLException {
        store.verify();
        var values = values(form);
        int id = store.append(StoreDatabase.PATIENT, 0, values);
        var stored = store.read(StoreDatabase.PATIENT, id, false);
        assertThat(form.insert).allSatisfy(column -> assertThat(stored.get(column.name())).as(column.name()).isEqualTo(values.get(column.name())));
    }

    @ParameterizedTest
    @EnumSource(NativeRowForm.class)
    void shouldSaveAndRead_inTableOfProvince(NativeRowForm form) throws SQLException {
        assumeFalse(database.rows("SELECT 1 FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE() AND BINARY TABLE_NAME = ?", form.table).isEmpty(), "This province has no table " + form.table);
        try (var connection = connection()) {
            savesAndReads(new NativeRowStore(connection, form), form);
            connection.rollback();
        }
    }

    /** A copy of the invoice with one column changed; its own type is varchar(20). */
    private NativeRowStore changed(Connection connection, String type) {
        var form = NativeRowForm.INVOICE;
        database.sql("DROP TABLE IF EXISTS " + TABLE);
        database.sql("CREATE TABLE " + TABLE + " LIKE " + form.table);
        database.sql("ALTER TABLE " + TABLE + " MODIFY c_phn " + type);
        return new NativeRowStore(connection, new NativeRowStore.Schema(TABLE, form.primary, form.columns, form.insert));
    }

    @Test
    void shouldSaveAndRead_whenColumnIsWider() throws SQLException {
        try (var connection = connection()) {
            for (String type : List.of("varchar(60)", "text", "mediumtext", "longtext")) {
                savesAndReads(changed(connection, type + " CHARACTER SET utf8mb4 DEFAULT NULL"), NativeRowForm.INVOICE);
                connection.rollback();
            }
        }
    }

    /** Also char for varchar: the two treat blanks at the end differently. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "varchar(19) CHARACTER SET utf8mb4 DEFAULT NULL",
            "char(60) CHARACTER SET utf8mb4 DEFAULT NULL",
            "tinytext CHARACTER SET utf8mb4 DEFAULT NULL",
            "varchar(60) CHARACTER SET latin1 DEFAULT NULL",
            "varchar(60) CHARACTER SET utf8mb4 NOT NULL"})
    void shouldRefuse_whenColumnIsShorterOrOfAnotherType(String type) throws SQLException {
        try (var connection = connection()) {
            var store = changed(connection, type);
            assertThatThrownBy(store::verify).isInstanceOf(StorageUnavailable.class);
            connection.rollback();
        }
    }
}
