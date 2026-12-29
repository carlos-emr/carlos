/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.commn.dao.AbstractDaoImpl;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManager;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Map;
import java.util.Properties;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * One transaction on a disposable MariaDB, with the driver, the options and the mapped classes that CARLOS uses, or on a
 * database in memory that has only the tables of these classes. It is rolled back at the end unless the test commits it.
 */
final class MappedChart implements AutoCloseable {
    private static final String OPTIONS = "&zeroDateTimeBehavior=round&useOldAliasMetadataBehavior=true&jdbcCompliantTruncation=false";

    final JdbcTemplate sql;
    final EntityManager entities;
    private final SingleConnectionDataSource source;
    private final SessionFactory factory;

    MappedChart(Class<?>... mapped) throws SQLException {
        this(new MariaDbCompatibilityDriver().connect(System.getProperty(ChartLoadersIntegrationTest.PROPERTY) + OPTIONS, new Properties()), Map.of(), mapped);
        // The server of a clinic is not strict.
        sql.execute("SET SESSION sql_mode = '', innodb_lock_wait_timeout = 1");
    }

    /** @param name charts with the same name share their database */
    static MappedChart inMemory(String name, Class<?>... mapped) throws SQLException {
        var connection = DriverManager.getConnection("jdbc:h2:mem:" + name + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=1000");
        try (var statement = connection.createStatement()) {
            // The mappings name this type of the server, and in memory it has to be defined.
            statement.execute("CREATE DOMAIN IF NOT EXISTS \"MEDIUMTEXT\" AS CHARACTER VARYING(65535)");
        }
        return new MappedChart(connection, Map.of("hibernate.hbm2ddl.auto", "update", "hibernate.globally_quoted_identifiers", "true"), mapped);
    }

    private MappedChart(Connection connection, Map<String, String> settings, Class<?>... mapped) throws SQLException {
        connection.setAutoCommit(false);
        // As the save of a form.
        connection.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
        source = new SingleConnectionDataSource(connection, true);
        sql = new JdbcTemplate(source);
        var configuration = new Configuration();
        for (var one : mapped) configuration.addAnnotatedClass(one);
        configuration.getProperties().put("hibernate.connection.datasource", source);
        configuration.getProperties().putAll(settings);
        factory = configuration.buildSessionFactory();
        entities = factory.createEntityManager();
        entities.getTransaction().begin();
    }

    <D extends AbstractDaoImpl<?>> D connect(D dao) {
        ReflectionTestUtils.setField(dao, "entityManager", entities);
        return dao;
    }

    /** Ends the transaction and begins the next one. */
    void commit() {
        entities.getTransaction().commit();
        entities.getTransaction().begin();
    }

    void undo() {
        entities.getTransaction().rollback();
        entities.getTransaction().begin();
    }

    @Override
    public void close() throws SQLException {
        entities.getTransaction().rollback();
        factory.close();
        source.getConnection().rollback();
        source.destroy();
    }
}
