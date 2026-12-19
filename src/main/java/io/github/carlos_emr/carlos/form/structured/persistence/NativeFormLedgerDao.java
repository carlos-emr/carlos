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

import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Actor;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Command;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.ImportedRow;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Pin;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Receipt;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Session;
import org.hibernate.jdbc.ReturningWork;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Fixed SQL on the native adapter's transaction. Table names are always data, never SQL. */
@Repository
@Transactional(propagation = Propagation.MANDATORY)
class NativeFormLedgerDao {
    private static final String PIN = """
            SELECT form_key, edition, manifest_sha256, origin FROM native_form_ledger
            WHERE native_table = ? AND demographic_no = ? AND record_id = ?
            """;
    private static final String RECEIPT = """
            SELECT native_table, demographic_no, record_id, source_id, form_key, edition,
                   manifest_sha256, security_no, provider_no, command_sha256
            FROM native_form_ledger WHERE editor_id = ? AND origin = 'MOUNTED'
            """;
    private static final String INSERT = """
            INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key,
              edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256,
              lastUpdateUser)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Query the same database and connection as the write. Views, missing tables, ambiguous
     * names and unsupported engines all fail closed. Never interpolate a table identifier.
     */
    public void requireTransactional(Set<String> tables) {
        transact(connection -> {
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
                        if (!rows.next() || rows.next()) {
                            throw new IllegalStateException("Required transactional native form storage unavailable");
                        }
                    }
                }
            }
            return null;
        });
    }

    public void lockPatient(int patient) {
        transact(connection -> {
            try (var query = connection.prepareStatement(
                    "SELECT demographic_no FROM demographic WHERE demographic_no = ? FOR UPDATE")) {
                query.setInt(1, patient);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) throw new SecurityException("Patient record access denied");
                }
            }
            return null;
        });
    }

    public boolean hasReferences(String table) {
        return transact(connection -> {
            try (var query = connection.prepareStatement(
                    "SELECT 1 FROM native_form_ledger WHERE native_table = ? LIMIT 1")) {
                query.setString(1, table);
                try (var rows = query.executeQuery()) {
                    return rows.next();
                }
            }
        });
    }

    /** Check an exact revision, or the chart when a legacy selector may open its latest revision. */
    public boolean hasReferences(String table, int patient, int record) {
        return transact(connection -> {
            String statement = record > 0
                    ? "SELECT 1 FROM native_form_ledger WHERE native_table = ? AND demographic_no = ? AND record_id = ?"
                    : "SELECT 1 FROM native_form_ledger WHERE native_table = ? AND demographic_no = ? LIMIT 1";
            try (var query = connection.prepareStatement(statement)) {
                query.setString(1, table);
                query.setInt(2, patient);
                if (record > 0) query.setInt(3, record);
                try (var rows = query.executeQuery()) {
                    return rows.next();
                }
            }
        });
    }

    public Optional<Pin> pin(String table, int patient, int record, boolean lock) {
        return transact(connection -> {
            try (var query = connection.prepareStatement(lock ? PIN + " FOR UPDATE" : PIN)) {
                query.setString(1, table);
                query.setInt(2, patient);
                query.setInt(3, record);
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) return Optional.empty();
                    return Optional.of(new Pin(release(rows), rows.getString("origin")));
                }
            }
        });
    }

    public Optional<Receipt> receipt(UUID editor, boolean lock) {
        return transact(connection -> {
            try (var query = connection.prepareStatement(lock ? RECEIPT + " FOR UPDATE" : RECEIPT)) {
                query.setString(1, editor.toString());
                try (var rows = query.executeQuery()) {
                    if (!rows.next()) return Optional.empty();
                    var owner = new Actor(rows.getInt("security_no"), rows.getString("provider_no"));
                    return Optional.of(new Receipt(owner, rows.getString("native_table"),
                            rows.getInt("demographic_no"), rows.getInt("source_id"), rows.getInt("record_id"),
                            release(rows), rows.getBytes("command_sha256")));
                }
            }
        });
    }

    public void insert(Actor actor, Command command, int result, byte[] digest) {
        transact(connection -> {
            try (var statement = connection.prepareStatement(INSERT)) {
                bind(statement, actor, command.table(), command.patient(), result, command.release(), "MOUNTED");
                statement.setString(10, command.editor().toString());
                statement.setInt(11, command.source());
                statement.setBytes(12, digest);
                requireInsert(statement);
            }
            return null;
        });
    }

    public void insertImport(Actor actor, ImportedRow row) {
        transact(connection -> {
            try (var statement = connection.prepareStatement(INSERT)) {
                bind(statement, actor, row.table(), row.patient(), row.record(), row.release(), row.origin().name());
                statement.setNull(10, java.sql.Types.CHAR);
                statement.setNull(11, java.sql.Types.INTEGER);
                statement.setNull(12, java.sql.Types.BINARY);
                requireInsert(statement);
            }
            return null;
        });
    }

    private static Release release(ResultSet rows) throws SQLException {
        return new Release(rows.getString("form_key"), rows.getString("edition"),
                HexFormat.of().formatHex(rows.getBytes("manifest_sha256")));
    }

    private static void bind(PreparedStatement statement, Actor actor, String table,
                             int patient, int recordId, Release release, String origin) throws SQLException {
        statement.setString(1, table);
        statement.setInt(2, patient);
        statement.setInt(3, recordId);
        statement.setString(4, release.form());
        statement.setString(5, release.edition());
        statement.setBytes(6, HexFormat.of().parseHex(release.digest()));
        statement.setString(7, origin);
        statement.setInt(8, actor.account());
        statement.setString(9, actor.provider());
        statement.setString(13, actor.provider());
    }

    private static void requireInsert(PreparedStatement statement) throws SQLException {
        if (statement.executeUpdate() != 1) {
            throw new IllegalStateException("Expected exactly one native form ledger insert");
        }
    }

    private <T> T transact(ReturningWork<T> operation) {
        return entityManager.unwrap(Session.class).doReturningWork(connection -> {
            try {
                if (connection.getAutoCommit()) throw new IllegalStateException("Transaction required");
                return operation.execute(connection);
            } catch (SQLException failure) {
                // Vendor exception text can include the patient and record IDs in a duplicate key.
                throw new IllegalStateException("Native form ledger SQL error (code " + failure.getErrorCode() + ")");
            }
        });
    }
}
