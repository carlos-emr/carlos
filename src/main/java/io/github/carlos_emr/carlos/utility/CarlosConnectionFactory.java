/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Functional factory that opens physical JDBC connections for {@link CarlosDataSource},
 * {@link CarlosHikariPoolBridge}, and {@link CdsJdbcConnectionTimeouts}.
 *
 * @since 2026-12-24
 */
@FunctionalInterface
public interface CarlosConnectionFactory {

    /**
     * Opens a new physical JDBC connection.
     *
     * @return Connection a newly opened JDBC connection
     * @throws SQLException if a database access error occurs
     */
    Connection createConnection() throws SQLException;
}
