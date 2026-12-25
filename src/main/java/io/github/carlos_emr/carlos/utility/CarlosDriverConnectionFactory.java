/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Objects;
import java.util.Properties;

/**
 * {@link CarlosConnectionFactory} backed directly by a JDBC {@link Driver}, URL, and properties,
 * replacing Apache Commons DBCP2's {@code DriverConnectionFactory}.
 *
 * @since 2026-12-24
 */
public final class CarlosDriverConnectionFactory implements CarlosConnectionFactory {

    private final Driver driver;
    private final String connectionString;
    private final Properties properties;

    /**
     * Creates a driver-backed connection factory.
     *
     * @param driver Driver the JDBC driver used to open physical connections
     * @param connectionString String the JDBC connection URL
     * @param properties Properties connection properties passed to {@link Driver#connect(String, Properties)}
     */
    public CarlosDriverConnectionFactory(Driver driver, String connectionString, Properties properties) {
        this.driver = Objects.requireNonNull(driver, "driver must not be null");
        this.connectionString = connectionString;
        this.properties = properties == null ? new Properties() : properties;
    }

    /**
     * Returns the underlying JDBC driver.
     *
     * @return Driver the configured JDBC driver
     */
    public Driver getDriver() {
        return driver;
    }

    /**
     * Returns the JDBC connection URL.
     *
     * @return String the JDBC URL
     */
    public String getConnectionString() {
        return connectionString;
    }

    /**
     * Returns the connection properties passed to the JDBC driver.
     *
     * @return Properties the connection properties
     */
    public Properties getProperties() {
        return properties;
    }

    @Override
    public Connection createConnection() throws SQLException {
        Connection connection = driver.connect(connectionString, properties);
        if (connection == null) {
            throw new SQLException("JDBC driver returned null connection", "08001");
        }
        return connection;
    }
}
