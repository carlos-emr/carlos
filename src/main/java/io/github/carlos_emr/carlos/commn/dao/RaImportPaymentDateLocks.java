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

import io.github.carlos_emr.carlos.billings.ca.on.service.RaImportLockException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import org.apache.commons.codec.digest.DigestUtils;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import org.springframework.transaction.support.TransactionSynchronization;

/**
 * MariaDB named locks serialize the empty-table case across application processes.
 * They belong to the same physical connection as the RA writes. If that connection is
 * lost, MariaDB discards both the locks and any uncommitted rows.
 */
final class RaImportPaymentDateLocks implements TransactionSynchronization {
    private static final int WAIT_SECONDS = 4;
    private static final int QUERY_TIMEOUT_SECONDS = WAIT_SECONDS + 1;

    private final Connection connection;
    private final DataSource dataSource;
    private final LongSupplier nanoTime;
    private final List<String> held = new ArrayList<>();
    private boolean discardConnection;

    RaImportPaymentDateLocks(Connection connection, DataSource dataSource) {
        this(connection, dataSource, System::nanoTime);
    }

    RaImportPaymentDateLocks(Connection connection, DataSource dataSource, LongSupplier nanoTime) {
        this.connection = connection;
        this.dataSource = dataSource;
        this.nanoTime = nanoTime;
    }

    void acquire(Set<String> paymentDates) {
        if (discardConnection) {
            throw RaImportLockException.unavailable("RA import lock ownership is already uncertain.");
        }
        long deadline = nanoTime.getAsLong() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        try {
            if (connection.getTransactionIsolation() != Connection.TRANSACTION_READ_COMMITTED) {
                throw RaImportLockException.unavailable("RA locks require a READ COMMITTED import transaction.");
            }
            String catalog = connection.getCatalog();
            if (catalog == null || catalog.isBlank()) {
                throw RaImportLockException.unavailable("RA locks require a database catalog.");
            }
            String prefix = "carlos:ra:" + DigestUtils.sha256Hex(catalog.toLowerCase(Locale.ROOT)).substring(0, 32) + ":";
            try (PreparedStatement statement = connection.prepareStatement("SELECT GET_LOCK(?, ?)")) {
                statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
                for (String date : new TreeSet<>(paymentDates)) {
                    long remainingNanos = deadline - nanoTime.getAsLong();
                    // A spent wait budget still permits an uncontended immediate lock attempt.
                    int timeout = remainingNanos <= 0 ? 0
                            : Math.toIntExact(TimeUnit.NANOSECONDS.toSeconds(remainingNanos - 1) + 1);
                    String key = prefix + date;
                    statement.setString(1, key);
                    statement.setInt(2, timeout);
                    boolean previouslyUncertain = discardConnection;
                    discardConnection = true;
                    int result = result(statement);
                    if (result == 0) {
                        discardConnection = previouslyUncertain;
                        throw RaImportLockException.busy();
                    }
                    if (result != 1) {
                        throw RaImportLockException.unavailable("MariaDB did not confirm the RA import lock.");
                    }
                    held.add(key);
                    discardConnection = previouslyUncertain;
                }
            }
        } catch (SQLException exception) {
            // The server could have taken the lock before the reply was lost.
            discardConnection = true;
            throw RaImportLockException.unavailable("Could not obtain the RA import lock.", exception);
        }
    }

    @Override
    public void beforeCommit(boolean readOnly) {
        if (discardConnection) {
            throw RaImportLockException.unavailable("RA import lock ownership is uncertain.");
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT IS_USED_LOCK(?) = CONNECTION_ID()")) {
            statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            for (String key : held) {
                statement.setString(1, key);
                if (result(statement) != 1) {
                    discardConnection = true;
                    throw RaImportLockException.unavailable("The RA import lost its lock before commit.");
                }
            }
        } catch (SQLException exception) {
            discardConnection = true;
            throw RaImportLockException.unavailable("Could not verify the RA import lock before commit.", exception);
        } catch (RuntimeException | Error failure) {
            discardConnection = true;
            throw failure;
        }
    }

    @Override
    public void afterCompletion(int status) {
        // Spring invokes this after commit/rollback, before closing the ON_CLOSE EntityManager.
        // Keep any locks until physical disconnect if the outcome or ownership is uncertain.
        if (status == STATUS_UNKNOWN || discardConnection) {
            discard();
            return;
        }
        if (held.isEmpty()) {
            return;
        }
        try (PreparedStatement statement = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            statement.setQueryTimeout(QUERY_TIMEOUT_SECONDS);
            for (String key : held) {
                statement.setString(1, key);
                if (result(statement) != 1) {
                    throw new SQLException("MariaDB did not confirm release of the RA import lock.");
                }
            }
        } catch (SQLException | RuntimeException | Error exception) {
            MiscUtils.getLogger().error("Could not release an RA import lock after transaction completion.", exception);
            discard();
            if (exception instanceof Error fatal) throw fatal;
        }
    }

    private void discard() {
        boolean evicted = false;
        try {
            evicted = CarlosDataSource.tryEvictFromPool(dataSource, connection);
        } catch (RuntimeException exception) {
            MiscUtils.getLogger().error("Could not invalidate the RA import database connection.", exception);
        } finally {
            if (!evicted) {
                try {
                    connection.abort(Runnable::run);
                } catch (SQLException | RuntimeException abortFailure) {
                    MiscUtils.getLogger().error("Could not abort the RA import database connection.", abortFailure);
                }
            }
        }
    }

    private static int result(PreparedStatement statement) throws SQLException {
        try (var rows = statement.executeQuery()) {
            if (!rows.next()) {
                return -1;
            }
            int value = rows.getInt(1);
            return rows.wasNull() ? -1 : value;
        }
    }
}
