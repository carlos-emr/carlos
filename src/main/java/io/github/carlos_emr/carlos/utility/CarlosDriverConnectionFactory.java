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
 * @param driver Driver the JDBC driver used to open physical connections
 * @param connectionString String the JDBC connection URL
 * @param properties Properties connection properties passed to {@link Driver#connect(String, Properties)}
 * @since 2026-12-24
 */
public record CarlosDriverConnectionFactory(
        Driver driver,
        String connectionString,
        Properties properties) implements CarlosConnectionFactory {

    /**
     * Creates a driver-backed connection factory.
     *
     * @param driver Driver the JDBC driver used to open physical connections
     * @param connectionString String the JDBC connection URL
     * @param properties Properties connection properties passed to {@link Driver#connect(String, Properties)}
     */
    public CarlosDriverConnectionFactory {
        Objects.requireNonNull(driver, "driver must not be null");
        properties = copyProperties(properties);
    }

    @Override
    public String toString() {
        // Both the URL and the connection properties can contain credentials.
        return "CarlosDriverConnectionFactory[driver=" + driver.getClass().getName() + "]";
    }

    @Override
    public Properties properties() {
        return copyProperties(properties);
    }

    private static Properties copyProperties(Properties source) {
        Properties copy = new Properties();
        if (source != null) {
            for (String name : source.stringPropertyNames()) {
                copy.setProperty(name, source.getProperty(name));
            }
            source.forEach(copy::putIfAbsent);
        }
        return copy;
    }

    @Override
    public Connection createConnection() throws SQLException {
        return createConnection(0);
    }

    Connection createConnection(int connectLimitMillis) throws SQLException {
        Properties options = copyProperties(properties);
        String url = connectionString;
        if (connectLimitMillis > 0 && driver instanceof org.mariadb.jdbc.NonRegisteringDriver) {
            url = withNativeLoginLimit(url, options, connectLimitMillis);
        }
        Connection connection = connectLimitMillis > 0 && driver instanceof MariaDbCompatibilityDriver maria
                ? maria.connectPooled(url, options, connectLimitMillis)
                : driver.connect(url, options);
        if (connection == null) {
            throw new SQLException("JDBC driver returned null connection", "08001");
        }
        return connection;
    }

    private static String withNativeLoginLimit(String url, Properties options, int connectLimitMillis)
            throws SQLException {
        // Native Connector/J applies URL options over Properties and mutates its input.
        // Read its effective greeting timeout without changing later query socket timeouts.
        org.mariadb.jdbc.Configuration config;
        try {
            config = org.mariadb.jdbc.Configuration.parse(url, copyProperties(options));
        } catch (SQLException | IllegalArgumentException _) {
            // Connector/J repeats rejected option values in both the message and cause.
            throw new SQLException("Invalid native MariaDB URL or transport timeout", "08001");
        }
        if (config == null || config.connectTimeout() < 0 || config.socketTimeout() < 0) {
            throw new SQLException("Invalid native MariaDB URL or transport timeout", "08001");
        }
        int greeting = config.connectTimeout() == 0 ? config.socketTimeout() : config.connectTimeout();
        int login = greeting > 0 ? Math.min(greeting, connectLimitMillis) : connectLimitMillis;
        return url + (url.contains("?") ? "&" : "?") + "forceTransactionEnd=true&connectTimeout=" + login;
    }
}
