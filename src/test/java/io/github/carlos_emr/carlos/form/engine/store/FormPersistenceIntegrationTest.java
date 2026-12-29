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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;
import jakarta.persistence.PersistenceException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** Statements that a permissive server would carry out with another value than the one that was given. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class FormPersistenceIntegrationTest {
    /** Column, given value, and what a server with an empty {@code sql_mode} stores instead. */
    private static final Object[][] CHANGED = {
            {"short_text", "abcd", "abc"}, {"short_text", "\u4E2D", "?"}, {"small", 300, "127"}, {"small", "abc", "0"}, {"small", "12x", "12"},
            {"exact", "1000.5", "99.9"}, {"day", "2020-13-45", "0000-00-00"}, {"day", "soon", "0000-00-00"}, {"kind", "z", ""}};

    @Parameter
    String mode;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
        database.table("CREATE TABLE formFakeNarrow (id int NOT NULL AUTO_INCREMENT PRIMARY KEY, short_text varchar(3), small tinyint, exact decimal(3,1), day date, kind enum('a','b'), "
                + "required varchar(5) NOT NULL) ENGINE=InnoDB DEFAULT CHARSET=latin1");
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.close();
    }

    private String rows() {
        return database.one("SELECT COUNT(*) FROM formFakeNarrow");
    }

    /** Another request forgets the lists of columns when its save has failed. That can happen at any moment, also between the reading of a list and its use. */
    @Test
    void shouldFindTable_whenListIsForgottenMeanwhile() {
        var persistence = spy(database.persistence);
        var tables = new LiveTableLoader(persistence);
        doAnswer(call -> {
            var read = call.callRealMethod();
            tables.forget();
            return read;
        }).when(persistence).read(any());

        assertThat(tables.find("formFakeNarrow")).hasValueSatisfying(table -> assertThat(table.columns()).containsOnlyKeys("id", "short_text", "small", "exact", "day", "kind", "required"));
        assertThat(tables.find("formFakeNowhere")).isEmpty();
    }

    @Test
    void shouldRefuseInsert_whenServerWouldChangeValue() {
        String before = database.pooledMode();
        for (Object[] change : CHANGED) {
            String insert = "INSERT INTO formFakeNarrow (required, " + change[0] + ") VALUES ('x', ?)";
            // The danger is real: without the engine the statement succeeds.
            int id = database.sql(insert, change[1]);
            assertThat(database.one("SELECT CAST(" + change[0] + " AS CHAR) FROM formFakeNarrow WHERE id = ?", id)).as("%s", (Object) change).isEqualTo(change[2]);
            database.sql("DELETE FROM formFakeNarrow");

            assertThatThrownBy(() -> database.commit(() -> database.persistence.insertRecord(insert, List.of(change[1])))).as("%s", (Object) change).isInstanceOf(PersistenceException.class);
            assertThatThrownBy(() -> database.commit(() -> {
                database.persistence.insertRecord(insert, Collections.singletonList(null));
                database.persistence.insertRecord(insert, List.of(change[1]));
                return null;
            })).as("%s", (Object) change).isInstanceOf(PersistenceException.class);
            assertThat(rows()).isEqualTo("0");
        }
        assertThat(database.pooledMode()).isEqualTo(before);
    }

    @Test
    void shouldRefuseUpdate_whenServerWouldChangeValue() {
        String before = database.pooledMode();
        int id = database.sql("INSERT INTO formFakeNarrow (required) VALUES ('x')");
        for (Object[] change : CHANGED) {
            assertThatThrownBy(() -> database.commit(() -> database.persistence.update("UPDATE formFakeNarrow SET " + change[0] + " = ? WHERE id = ?", Arrays.asList(change[1], id))))
                    .as("%s", (Object) change).isInstanceOf(PersistenceException.class);
        }
        assertThat(database.rows("SELECT short_text, small, exact, day, kind, required FROM formFakeNarrow").toString())
                .isEqualTo("[{short_text=null, small=null, exact=null, day=null, kind=null, required=x}]");
        assertThat(database.pooledMode()).isEqualTo(before);
    }

    @Test
    void shouldRefuseInsert_whenRequiredColumnHasNoValue() {
        database.sql("INSERT INTO formFakeNarrow (small) VALUES (1)");
        assertThat(database.one("SELECT required FROM formFakeNarrow")).isEmpty();
        database.sql("DELETE FROM formFakeNarrow");

        assertThatThrownBy(() -> database.commit(() -> database.persistence.insertRecord("INSERT INTO formFakeNarrow (small) VALUES (?)", List.of(1)))).isInstanceOf(PersistenceException.class);
        assertThat(rows()).isEqualTo("0");
    }

    @Test
    void shouldKeepImpossibleDate_ofEarlierRelease() {
        String before = database.pooledMode();
        for (String day : List.of("0000-00-00", "2020-02-31", "2020-00-10")) {
            int id = database.commit(() -> database.persistence.insertRecord("INSERT INTO formFakeNarrow (required, day) VALUES ('x', ?)", List.of(day)));
            assertThat(database.one("SELECT CAST(day AS CHAR) FROM formFakeNarrow WHERE id = ?", id)).isEqualTo(day);
        }
        assertThat(database.pooledMode()).isEqualTo(before);
    }
}
