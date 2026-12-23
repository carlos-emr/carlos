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

import io.github.carlos_emr.carlos.form.engine.operation.StoredPreventionDao;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** FAKE preventions in the real tables of a disposable MariaDB. Everything is rolled back. */
public final class PreventionTables implements AutoCloseable {
    public static final String PROPERTY = "native.forms.operation.test.url";
    public static final int PATIENT = 987654001;
    private final SingleConnectionDataSource source;
    private final JdbcTemplate sql;

    public PreventionTables() throws SQLException {
        var connection = DriverManager.getConnection(System.getProperty(PROPERTY));
        connection.setAutoCommit(false);
        source = new SingleConnectionDataSource(connection, true);
        sql = new JdbcTemplate(source);
    }

    public StoredPreventionDao dao() {
        return new StoredPreventionDao(source);
    }

    /** One for each stored status, in this order: given, none, empty, given elsewhere, a blank, given. Then one that was deleted and one of another patient. */
    public void add(String type, Map<String, String> details) {
        int id = 987654401;
        for (var status : new String[] {"0", null, "", "3", " ", "0", "0", "0"}) {
            sql.update("INSERT INTO preventions (id, demographic_no, creation_date, prevention_date, provider_no, prevention_type, deleted, refused, never, lastUpdateDate) "
                    + "VALUES (?, ?, '2026-01-02 08:00:00', '2026-01-15 09:30:00', '-1', ?, ?, ?, ?, '2026-01-02 08:00:00')", id, id == 987654408 ? PATIENT + 1 : PATIENT, type, id == 987654407 ? "1" : "0", status, status);
            for (var detail : details.entrySet()) sql.update("INSERT INTO preventionsExt (prevention_id, keyval, val) VALUES (?, ?, ?)", List.of(id, detail.getKey(), detail.getValue()).toArray());
            id++;
        }
    }

    @Override
    public void close() throws SQLException {
        source.getConnection().rollback();
        source.destroy();
    }
}
