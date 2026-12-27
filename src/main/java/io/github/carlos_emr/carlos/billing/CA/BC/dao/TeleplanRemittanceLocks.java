/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Serialize remittance imports by database and folio, including when there is no local
 * billingmaster row to lock. Use the transaction's connection so a disconnect
 * rolls back the writes and releases the MariaDB locks together.
 */
public final class TeleplanRemittanceLocks implements TransactionSynchronization {
    /** A competing transaction owns this folio until its import commits or rolls back. */
    public static final class BusyException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private final Connection connection;
    private final DataSource source;
    private final Set<String> held = new HashSet<>();
    private boolean uncertain;

    private TeleplanRemittanceLocks(Connection connection, DataSource source) {
        this.connection = connection;
        this.source = source;
    }

    static void acquire(EntityManager manager, DataSource source, String folio) {
        var locks = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(TeleplanRemittanceLocks.class::isInstance).map(TeleplanRemittanceLocks.class::cast)
                .findFirst().orElseGet(() -> {
                    var logical = manager.unwrap(SessionImplementor.class).getJdbcCoordinator().getLogicalConnection();
                    if (logical.getConnectionHandlingMode().getReleaseMode() != ConnectionReleaseMode.ON_CLOSE) {
                        throw new IllegalStateException("remittance imports require a transaction that holds its connection");
                    }
                    var owner = new TeleplanRemittanceLocks(logical.getPhysicalConnection(), source);
                    TransactionSynchronizationManager.registerSynchronization(owner);
                    return owner;
                });
        locks.lock(folio);
    }

    private void lock(String folio) {
        try {
            String catalog = connection.getCatalog();
            if (catalog == null || catalog.isBlank()) throw new IllegalStateException("Missing remittance database");
            // Keep the original C12 lock namespace for existing importers.
            String identity = catalog.toLowerCase(Locale.ROOT) + ":" + folio.strip().toLowerCase(Locale.ROOT);
            String key = "carlos:c12:" + DigestUtils.sha256Hex(identity).substring(0, 32);
            if (held.contains(key)) return;
            // Files can contain the same folios in different orders. Never wait on
            // another file while holding earlier folios or payment row locks.
            try (var acquire = connection.prepareStatement("SELECT GET_LOCK(?, 0)")) {
                // A confirmed reply cannot resolve a lost reply for an earlier folio.
                boolean previouslyUncertain = uncertain;
                uncertain = true;
                int acquired = lockResult(acquire, key);
                if (acquired == 0) {
                    uncertain = previouslyUncertain;
                    throw new BusyException();
                }
                if (acquired != 1) throw new SQLException("Unconfirmed remittance lock");
                held.add(key);
                uncertain = previouslyUncertain;
            }
        } catch (SQLException failure) {
            uncertain = true;
            throw new IllegalStateException("Cannot obtain remittance lock", failure);
        }
    }

    private static int lockResult(PreparedStatement statement, String key) throws SQLException {
        statement.setString(1, key);
        try (var rows = statement.executeQuery()) {
            if (!rows.next()) throw new SQLException("Missing remittance lock result");
            int result = rows.getInt(1);
            if (rows.wasNull()) throw new SQLException("Null remittance lock result");
            return result;
        }
    }

    @Override
    public void afterCompletion(int status) {
        if (uncertain || status == STATUS_UNKNOWN) {
            discard();
            return;
        }
        if (held.isEmpty()) return;
        try (var release = connection.prepareStatement("SELECT RELEASE_LOCK(?)")) {
            for (String key : held) {
                if (lockResult(release, key) != 1) throw new SQLException("Unconfirmed remittance lock release");
            }
        } catch (SQLException | RuntimeException | Error failure) {
            MiscUtils.getLogger().error("Could not release remittance locks after transaction completion", failure);
            discard();
            if (failure instanceof Error fatal) throw fatal;
        }
    }

    // Never return a session that might still own locks to the pool.
    private void discard() {
        boolean evicted = false;
        try {
            evicted = CarlosDataSource.tryEvictFromPool(source, connection);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("Could not invalidate remittance connection", failure);
        } finally {
            if (!evicted) {
                try {
                    connection.abort(Runnable::run);
                } catch (SQLException | RuntimeException failure) {
                    MiscUtils.getLogger().error("Could not abort remittance connection", failure);
                }
            }
        }
    }
}
