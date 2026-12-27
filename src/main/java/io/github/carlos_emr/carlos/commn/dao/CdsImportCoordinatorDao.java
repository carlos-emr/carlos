/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.NativeSql;
import io.github.carlos_emr.carlos.commn.dto.CdsImportControlDto;
import io.github.carlos_emr.carlos.utility.CdsImportKeys;
import io.github.carlos_emr.carlos.utility.CdsOwnedStatementWaits;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Repository;

/**
 * Fixed queries on the physical unpooled coordinator; the lease exposes no JDBC capability.
 *
 * <p>Every statement here runs inside an import run and waits for the database the import's way
 * (the {@link CdsOwnedStatementWaits} its service supplies): it is sent with a deadline and sent
 * again with a longer one each time the server ends it at that deadline, so a busy server never
 * fails the coordinator's lock probes or control reads. Only a lost connection, another failure,
 * a cancel or the import's stall window ends a wait.
 */
@Repository
public class CdsImportCoordinatorDao {
    private final CarlosDataSource dataSource;

    public CdsImportCoordinatorDao(@Qualifier("dataSource") CarlosDataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * A null result means the physical coordinator is already owned by another process.
     *
     * @param waits how this lease's statements wait for the database (the import's own waits)
     */
    @NativeSql
    public Lease acquire(CdsOwnedStatementWaits waits) throws SQLException {
        java.util.Objects.requireNonNull(waits);
        Connection connection = dataSource.openUnpooledCdsMaintenanceConnection();
        try {
            // This connection is newly created and has performed no work. Each
            // later control SELECT must observe a fresh autocommit snapshot.
            connection.setAutoCommit(true);
            String database =
                    waits.await(
                            connection,
                            seconds -> {
                                try (PreparedStatement query =
                                        connection.prepareStatement("SELECT DATABASE()")) {
                                    query.setQueryTimeout(seconds);
                                    try (ResultSet rows = query.executeQuery()) {
                                        String selected;
                                        if (!rows.next()
                                                || (selected = rows.getString(1)) == null
                                                || rows.next())
                                            throw new SQLException(
                                                    "Import database is not selected");
                                        return selected;
                                    }
                                }
                            });
            String name = "cds.coordinator." + CdsImportKeys.hash(database).substring(0, 40);
            long acquired = takeLock(waits, connection, name);
            if (acquired == 1) return new Lease(connection, name, waits);
            if (acquired != 0) throw new SQLException("Invalid coordinator acquisition result");
        } catch (SQLException | RuntimeException | Error failure) {
            try { connection.close(); }
            catch (SQLException | RuntimeException | Error cleanup) {
                if (cleanup != failure) failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        // A busy result still owns this connection. Retire it exactly once;
        // cleanup failure remains visible rather than becoming a busy success.
        connection.close();
        return null;
    }

    /**
     * Takes the coordinator lock. Each lock statement is its own literal, passed straight to
     * {@code prepareStatement}; the lock name is its only parameter.
     */
    private static long takeLock(CdsOwnedStatementWaits waits, Connection connection, String name)
            throws SQLException {
        return waits.await(
                connection,
                seconds -> {
                    try (PreparedStatement query =
                            connection.prepareStatement("SELECT GET_LOCK(?,0)")) {
                        return lockAnswer(query, seconds, name);
                    }
                });
    }

    /** Releases the coordinator lock, as {@link #takeLock} takes it. */
    private static long releaseLock(
            CdsOwnedStatementWaits waits, Connection connection, String name) throws SQLException {
        return waits.await(
                connection,
                seconds -> {
                    try (PreparedStatement query =
                            connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
                        return lockAnswer(query, seconds, name);
                    }
                });
    }

    /** A lock statement's one numeric answer, sent with the given deadline. */
    private static long lockAnswer(PreparedStatement query, int seconds, String name)
            throws SQLException {
        query.setQueryTimeout(seconds);
        query.setString(1, name);
        try (ResultSet rows = query.executeQuery()) {
            if (!rows.next()) throw new SQLException("Missing coordinator response");
            long value = rows.getLong(1);
            if (rows.wasNull() || rows.next()) throw new SQLException("Invalid coordinator response");
            return value;
        }
    }

    /** Only fixed lock and typed control operations are available on an acquired lease. */
    public static final class Lease implements AutoCloseable {
        private static final String CONTROL_SQL = """
                SELECT IS_USED_LOCK(?)=CONNECTION_ID(), r.id, r.owner_epoch,
                       r.cancel_requested, a.owner_run_id
                FROM (SELECT 1) AS control_scope
                LEFT JOIN cds_import_run r ON r.id=?
                LEFT JOIN cds_import_admission a ON a.id='global'
                """;
        private final Connection connection;
        private final String name;
        private final CdsOwnedStatementWaits waits;
        private PreparedStatement physical;
        private PreparedStatement control;
        private boolean closed;

        private Lease(Connection connection, String name, CdsOwnedStatementWaits waits) {
            this.connection = connection;
            this.name = name;
            this.waits = waits;
        }

        public void retainForDuration(long maximumMillis) throws SQLException {
            requireOpen();
            io.github.carlos_emr.carlos.utility.CdsJdbcConnectionTimeouts
                    .retainOwnerForDuration(connection, maximumMillis, waits);
        }

        @NativeSql
        public boolean physicalOwned() throws SQLException {
            requireOpen();
            if (connection.isClosed()) return false;
            if (physical == null) {
                physical = connection.prepareStatement("SELECT IS_USED_LOCK(?)=CONNECTION_ID()");
                physical.setString(1, name);
            }
            return waits.await(
                    connection,
                    seconds -> {
                        physical.setQueryTimeout(seconds);
                        try (ResultSet rows = physical.executeQuery()) {
                            if (!rows.next()) throw new SQLException("Missing coordinator response");
                            boolean owned = flag(rows, 1, true);
                            if (rows.next()) throw new SQLException("Duplicate coordinator response");
                            return owned;
                        }
                    });
        }

        @NativeSql({"cds_import_run", "cds_import_admission"})
        public CdsImportControlDto control(String runId) throws SQLException {
            requireOpen();
            if (runId == null || runId.isBlank() || runId.length() > 36)
                throw new IllegalArgumentException("Invalid control run identity");
            if (control == null) {
                control = connection.prepareStatement(CONTROL_SQL);
                control.setString(1, name);
            }
            control.setString(2, runId);
            return waits.await(connection, seconds -> control(runId, seconds));
        }

        private CdsImportControlDto control(String runId, int seconds) throws SQLException {
            control.setQueryTimeout(seconds);
            try (ResultSet rows = control.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing import control response");
                boolean physicalOwned = flag(rows, 1, true);
                String selectedRun = rows.getString(2);
                long epoch = rows.getLong(3);
                boolean missingEpoch = rows.wasNull();
                boolean cancelRequested = flag(rows, 4, selectedRun == null);
                String admissionOwner = rows.getString(5);
                if (selectedRun != null && (!runId.equals(selectedRun) || missingEpoch || epoch < 0))
                    throw new SQLException("Invalid import control identity");
                if (rows.next()) throw new SQLException("Duplicate import control response");
                return new CdsImportControlDto(physicalOwned, selectedRun != null,
                        selectedRun == null ? -1 : epoch, cancelRequested,
                        selectedRun != null && runId.equals(admissionOwner));
            }
        }

        private static boolean flag(ResultSet rows, int column, boolean allowMissing) throws SQLException {
            int value = rows.getInt(column);
            if (rows.wasNull()) {
                if (allowMissing) return false;
                throw new SQLException("Missing import control flag");
            }
            if (value != 0 && value != 1) throw new SQLException("Invalid import control flag");
            return value == 1;
        }

        private void requireOpen() throws SQLException {
            if (closed) throw new SQLException("Coordinator lease is closed");
        }

        @Override
        @NativeSql
        public void close() throws SQLException {
            if (closed) return;
            closed = true;
            // Every cached statement and the physical connection retire even if
            // releasing a lost coordinator fails. No ordinary pool is involved.
            try (Connection retiring = connection;
                    PreparedStatement retiredPhysical = physical;
                    PreparedStatement retiredControl = control) {
                if (releaseLock(waits, retiring, name) != 1)
                    throw new SQLException("Coordinator release failed");
            }
        }
    }
}
