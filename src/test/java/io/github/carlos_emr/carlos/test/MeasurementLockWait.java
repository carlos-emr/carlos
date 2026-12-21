/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test;

import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;

import org.hibernate.Session;

import jakarta.persistence.EntityManager;

/** Database lock assertions shared by measurement concurrency tests on H2 and MariaDB. */
public final class MeasurementLockWait {
    private MeasurementLockWait() { }

    /** Observe a wait blocked by this connection, so a slow worker alone cannot pass the test. */
    public static void awaitBlockedWrite(EntityManager entityManager, Future<?> worker) {
        boolean h2 = entityManager.unwrap(Session.class).doReturningWork(
                connection -> "H2".equals(connection.getMetaData().getDatabaseProductName()));
        String probe = h2
                ? "select count(*) from information_schema.sessions where blocker_id = session_id()"
                : "select count(*) from information_schema.innodb_lock_waits w join information_schema.innodb_trx t "
                        + "on w.blocking_trx_id = t.trx_id where t.trx_mysql_thread_id = connection_id()";
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (!worker.isDone() && System.nanoTime() < deadline) {
            Number blocked = (Number) entityManager.createNativeQuery(probe).getSingleResult();
            if (blocked.longValue() > 0) return;
            // InnoDB caches lock metadata for 100 ms. H2 has a much shorter lock timeout.
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(h2 ? 10 : 200));
        }
        if (worker.state() == Future.State.FAILED) throw new AssertionError("Worker failed", worker.exceptionNow());
        throw new AssertionError("The worker did not wait for the first measurement transaction");
    }
}
