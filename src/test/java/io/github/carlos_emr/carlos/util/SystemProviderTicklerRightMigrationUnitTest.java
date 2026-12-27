/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.util;

import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.h2.tools.RunScript;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The BC chronic-disease reminders run as the system provider {@code -1}, which has no role: the migration grants it
 * the one right the reminders need. Runs the shipped script.
 */
@Tag("unit")
@Tag("security")
@DisplayName("Tickler right of the system provider (BC)")
class SystemProviderTicklerRightMigrationUnitTest {
    private static final Path MIGRATION =
            Path.of("database/mysql/migration/bc/V1.0.59.126__grant_system_provider_ticklers.sql");

    private static Connection database(String existingRow) throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:h2:mem:;MODE=MySQL;DATABASE_TO_LOWER=TRUE");
        try (var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE secObjPrivilege(roleUserGroup VARCHAR(30), objectName VARCHAR(100),"
                    + " privilege VARCHAR(100), priority INT, provider_no VARCHAR(6),"
                    + " PRIMARY KEY(roleUserGroup, objectName))");
            statement.execute("INSERT INTO secObjPrivilege VALUES('doctor', '_tickler', 'x', 0, '999998')");
            statement.execute("INSERT INTO secObjPrivilege VALUES('-1', '_demographic', 'r', 0, '999998')");
            if (existingRow != null) {
                statement.execute("INSERT INTO secObjPrivilege VALUES('-1', '_tickler', '" + existingRow
                        + "', 0, '999998')");
            }
        }
        return connection;
    }

    private static void migrate(Connection connection) throws Exception {
        try (var reader = Files.newBufferedReader(MIGRATION)) {
            RunScript.execute(connection, reader);
        }
    }

    private static List<PrivilegeRow> systemProviderRows(Connection connection) throws SQLException {
        List<PrivilegeRow> found = new ArrayList<>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT objectName, roleUserGroup, privilege, priority"
                     + " FROM secObjPrivilege WHERE roleUserGroup = '-1' AND objectName = '_tickler'")) {
            while (rows.next()) {
                found.add(new PrivilegeRow(rows.getString(1), rows.getString(2), rows.getString(3), rows.getInt(4)));
            }
        }
        return found;
    }

    @ParameterizedTest
    @ValueSource(strings = {"r", "u", "w"})
    @DisplayName("lets the system provider, which has no role, read and write ticklers")
    void shouldAllowTicklers_forTheSystemProviderWithoutARole(String right) throws Exception {
        try (Connection connection = database(null)) {
            migrate(connection);

            assertThat(OscarRoleObjectPrivilege.evaluateRows(systemProviderRows(connection), "_tickler", "-1",
                    List.of(), false, right)).isTrue();
        }
    }

    @Test
    @DisplayName("can run again and leaves a clinic's own row, a denial included, as it is")
    void shouldKeepAnExistingRow_whenRunAgain() throws Exception {
        try (Connection connection = database("o")) {
            migrate(connection);
            migrate(connection);

            assertThat(systemProviderRows(connection)).extracting(PrivilegeRow::privilege).containsExactly("o");
        }
    }
}
