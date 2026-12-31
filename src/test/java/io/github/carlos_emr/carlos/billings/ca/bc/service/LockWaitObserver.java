/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

/**
 * Observes, on the connection that holds a row lock, that another session is waiting for it, so a
 * test proves that one transaction waited for another rather than merely ran after it.
 *
 * <p>The H2 test database and a physical MariaDB ({@code CARLOS_TEST_MARIADB_DAO}) report lock
 * waits in different places: H2 names the blocking session of each session, and InnoDB lists each
 * wait with the transaction blocking it. Each count is limited to waits on the holder's own
 * session, so another test using the same server cannot satisfy it.</p>
 *
 * <p>They must also be read at different rates. H2 gives up a lock wait after a second, so it is
 * read often. InnoDB copies its transaction and lock tables into a cache that it refreshes only when
 * nobody has read the cache for a tenth of a second, so reading it more often than that never shows
 * a wait that began after the first read.</p>
 *
 * @since 2026-12-19
 */
public final class LockWaitObserver {

    /** H2: the sessions that wait for a lock the holder's session holds. */
    private static final String H2_WAITS =
            "select count(*) from information_schema.sessions where blocker_id = session_id()";

    /** MariaDB: the InnoDB lock waits whose blocking transaction runs on the holder's connection. */
    private static final String INNODB_WAITS = "select count(*) from information_schema.innodb_lock_waits w"
            + " join information_schema.innodb_trx t on t.trx_id = w.blocking_trx_id"
            + " where t.trx_mysql_thread_id = connection_id()";

    private LockWaitObserver() {
    }

    /**
     * Waits until another session waits for a lock {@code holder} holds.
     *
     * @param holder the connection holding the lock, in an open transaction
     * @param waiter the work expected to wait for it
     * @param failure the message of the assertion error raised when no wait is seen within ten
     *        seconds, or the work ends first
     * @throws SQLException when the wait cannot be read, as on a MariaDB account without the
     *         {@code PROCESS} privilege that the InnoDB tables require
     */
    public static void awaitBlockedBy(Connection holder, Future<?> waiter, String failure) throws SQLException {
        boolean h2 = "H2".equals(holder.getMetaData().getDatabaseProductName());
        long pause = TimeUnit.MILLISECONDS.toNanos(h2 ? 10 : 250);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try (PreparedStatement probe = holder.prepareStatement(h2 ? H2_WAITS : INNODB_WAITS)) {
            while (!waiter.isDone() && System.nanoTime() < deadline) {
                try (ResultSet rows = probe.executeQuery()) {
                    if (rows.next() && rows.getLong(1) > 0) {
                        return;
                    }
                }
                LockSupport.parkNanos(pause);
            }
        }
        throw new AssertionError(failure);
    }
}
