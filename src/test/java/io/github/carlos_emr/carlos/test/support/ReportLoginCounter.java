/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.test.support;

import io.github.carlos_emr.carlos.utility.CarlosConnectionFactory;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.mock;

/** The clinical data source as a report uses it. It counts the report's logins and reaches no database. */
public final class ReportLoginCounter extends CarlosDataSource {
    private final AtomicInteger logins = new AtomicInteger();

    @Override
    protected CarlosConnectionFactory createConnectionFactory() {
        return () -> {
            logins.incrementAndGet();
            return mock(Connection.class);
        };
    }

    /** Opens and closes one connection, as each query of a report does. */
    public void query() throws SQLException {
        openReportConnection(System.nanoTime() + TimeUnit.SECONDS.toNanos(10)).close();
    }

    public int logins() {
        return logins.get();
    }
}
