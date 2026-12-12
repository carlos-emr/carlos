/* Copyright (c) 2026 CARLOS Contributors. GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.billing.CA.BC.dao;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import javax.sql.DataSource;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.dbcp2.BasicDataSource;
import org.hibernate.ConnectionReleaseMode;
import org.hibernate.engine.spi.SessionImplementor;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Serialize C12 imports by database and folio, including when there is no local
 * billingmaster row to lock. Use the transaction's connection so a disconnect
 * rolls back the writes and releases the MariaDB locks together.
 */
final class TeleplanRefusalLocks implements TransactionSynchronization {
    private final Connection connection;
    private final DataSource source;
    private final Set<String> held = new HashSet<>();
    private boolean uncertain;

    private TeleplanRefusalLocks(Connection connection, DataSource source) {
        this.connection = connection;
        this.source = source;
    }

    static void acquire(EntityManager manager, DataSource source, int folio) {
        var locks = TransactionSynchronizationManager.getSynchronizations().stream()
                .filter(TeleplanRefusalLocks.class::isInstance).map(TeleplanRefusalLocks.class::cast)
                .findFirst().orElseGet(() -> {
                    var logical = manager.unwrap(SessionImplementor.class).getJdbcCoordinator().getLogicalConnection();
                    if (logical.getConnectionHandlingMode().getReleaseMode() != ConnectionReleaseMode.ON_CLOSE) {
                        throw new IllegalStateException("C12 imports require a transaction that holds its connection");
                    }
                    var owner = new TeleplanRefusalLocks(logical.getPhysicalConnection(), source);
                    TransactionSynchronizationManager.registerSynchronization(owner);
                    return owner;
                });
        locks.lock(folio);
    }

    private void lock(int folio) {
        try {
            String catalog = connection.getCatalog();
            if (catalog == null || catalog.isBlank()) throw new IllegalStateException("Missing C12 database");
            String key = "carlos:c12:" + DigestUtils.sha256Hex(catalog.toLowerCase(Locale.ROOT) + ":" + folio).substring(0, 32);
            if (held.contains(key)) return;
            // Files can contain the same folios in different orders. Never wait on
            // another file while holding earlier folios or payment row locks.
            int acquired = query("SELECT GET_LOCK(?, 0)", key);
            if (acquired == 0) throw new TeleplanC12Dao.RefusalBusyException();
            if (acquired != 1) throw new SQLException("Unconfirmed C12 lock");
            held.add(key);
        } catch (SQLException failure) {
            uncertain = true;
            throw new IllegalStateException("Cannot obtain C12 lock", failure);
        }
    }

    private int query(String sql, String key) throws SQLException {
        try (var statement = connection.prepareStatement(sql)) {
            statement.setString(1, key);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing C12 lock result");
                int result = rows.getInt(1);
                if (rows.wasNull()) throw new SQLException("Null C12 lock result");
                return result;
            }
        }
    }

    @Override
    public void afterCompletion(int status) {
        if (uncertain || status == STATUS_UNKNOWN) {
            discard();
            return;
        }
        try {
            for (String key : held) {
                if (query("SELECT RELEASE_LOCK(?)", key) != 1) throw new SQLException("Unconfirmed C12 lock release");
            }
        } catch (SQLException failure) {
            MiscUtils.getLogger().error("Could not release C12 locks after transaction completion", failure);
            discard();
        }
    }

    // Never return a session that might still own locks to the pool.
    private void discard() {
        if (source instanceof BasicDataSource pool) {
            try {
                pool.invalidateConnection(connection);
                return;
            } catch (IllegalStateException failure) {
                MiscUtils.getLogger().error("Could not invalidate C12 connection", failure);
            }
        }
        try {
            connection.abort(Runnable::run);
        } catch (SQLException failure) {
            MiscUtils.getLogger().error("Could not abort C12 connection", failure);
        }
    }
}
