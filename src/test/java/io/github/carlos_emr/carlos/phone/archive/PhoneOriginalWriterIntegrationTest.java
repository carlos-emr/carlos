/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.phone.archive;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.test.base.IsolatedJpaTestDatabase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import jakarta.persistence.EntityManagerFactory;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.config.ConfigurationSource;
import org.apache.logging.log4j.core.config.xml.XmlConfiguration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.persistenceunit.PersistenceManagedTypes;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;

@Tag("integration")
class PhoneOriginalWriterIntegrationTest {
    @EnableTransactionManagement(proxyTargetClass = true)
    static class Config { }

    private static IsolatedJpaTestDatabase db;
    private static AnnotationConfigApplicationContext context;
    private static JdbcTemplate jdbc;

    @BeforeAll
    static void createSchema() throws Exception {
        db = new IsolatedJpaTestDatabase("phone_original", Map.of());
        jdbc = new JdbcTemplate(db.dataSource());
        String migration = Files.readString(Path.of(
                "database/mysql/migration/common/V1.0.59.71__phone_number_columns_and_archive.sql"));
        String create = migration.substring(migration.indexOf("CREATE TABLE IF NOT EXISTS phone_number_original"));
        jdbc.execute(create.substring(0, create.indexOf(") ENGINE=") + 1));
        jdbc.execute("CREATE TABLE contact_save (id INTEGER PRIMARY KEY)");
        context = new AnnotationConfigApplicationContext();
        context.register(Config.class, PhoneOriginalDao.class);
        context.registerBean("entityManagerFactory", LocalContainerEntityManagerFactoryBean.class, () -> {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setPersistenceUnitName("entityManagerFactory");
            factory.setDataSource(db.dataSource());
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setManagedTypes(PersistenceManagedTypes.of());
            factory.setJpaPropertyMap(db.jpaProperties());
            return factory;
        });
        context.registerBean("transactionManager", JpaTransactionManager.class,
                () -> new JpaTransactionManager(context.getBean(EntityManagerFactory.class)));
        context.refresh();
    }

    @AfterAll
    static void closeDatabase() throws Exception {
        try {
            if (context != null) context.close();
        } finally {
            if (db != null) db.close();
        }
    }

    @BeforeEach
    void clearTables() {
        jdbc.update("DELETE FROM contact_save");
        jdbc.update("DELETE FROM phone_number_original");
    }

    @Test
    void shouldWriteOneRow_withEveryColumn() throws SQLException {
        var row = new PhoneOriginalRow(7L, "migration", "typo-fixed", "demographic", "phone", "42",
                "604=555-0123", "+16045550123", "A", "{}");
        try (Connection connection = db.dataSource().getConnection()) {
            PhoneOriginalWriter.insert(connection, row);
            try (var statement = connection.prepareStatement("SELECT * FROM phone_number_original");
                 var result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
                assertThat(result.getLong("id")).isPositive();
                assertThat(result.getTimestamp("created_at")).isNotNull();
                assertThat(new PhoneOriginalRow(result.getLong("run_id"), result.getString("route"),
                        result.getString("kind"), result.getString("table_name"), result.getString("field_name"),
                        result.getString("row_key"), result.getString("value_before"), result.getString("value_after"),
                        result.getString("fix"), result.getString("detail"))).isEqualTo(row);
                assertThat(result.next()).isFalse();
            }
        }
    }

    @Test
    void shouldRecordARun_withItsReport() throws SQLException {
        try (Connection connection = db.dataSource().getConnection()) {
            long id = PhoneOriginalWriter.insertRun(connection, "import");
            PhoneOriginalWriter.finishRun(connection, id, "{\"changed\":0}");
            assertThat(jdbc.queryForMap("SELECT * FROM phone_number_original WHERE id=?", id))
                    .containsEntry("KIND", "run").containsEntry("ROUTE", "import").containsEntry("TABLE_NAME", "*")
                    .containsEntry("FIELD_NAME", "*").containsEntry("ROW_KEY", "*").containsEntry("RUN_ID", null)
                    .containsEntry("VALUE_BEFORE", null).containsEntry("VALUE_AFTER", null)
                    .containsEntry("FIX", null).containsEntry("DETAIL", "{\"changed\":0}");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM phone_number_original", Integer.class)).isOne();
        }
    }

    @Test
    void shouldCommitOrRollBackTheArchive_withTheCallersTransaction() {
        var transactions = new TransactionTemplate(context.getBean(JpaTransactionManager.class));
        var dao = context.getBean(PhoneOriginalDao.class);
        var rows = List.of(new PhoneOriginalRow(null, "form", "typo-fixed", "demographic", "phone", null,
                "604=555-0123", "+16045550123", "A", null));
        assertThatThrownBy(() -> dao.save(rows, "42")).isInstanceOf(IllegalTransactionStateException.class);
        try (var logs = LogCapture.forLogger(PhoneOriginalDao.class)) {
            for (boolean rollback : List.of(true, false)) {
                transactions.executeWithoutResult(status -> {
                    jdbc.update("INSERT INTO contact_save (id) VALUES (?)", 42);
                    dao.save(rows, "42");
                    assertThat(jdbc.queryForObject("SELECT row_key FROM phone_number_original", String.class)).isEqualTo("42");
                    if (rollback) status.setRollbackOnly();
                });
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM contact_save", Integer.class)).isEqualTo(rollback ? 0 : 1);
                assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM phone_number_original", Integer.class)).isEqualTo(rollback ? 0 : 1);
            }
            assertThat(logs.messages()).containsExactly("Phone typo fixed in demographic.phone (fix A)");
        }
    }

    @Test
    void shouldRollBackEarlierWrites_whenALaterArchiveRowFails() {
        var transactions = new TransactionTemplate(context.getBean(JpaTransactionManager.class));
        var dao = context.getBean(PhoneOriginalDao.class);
        var first = new PhoneOriginalRow(null, "form", "typo-fixed", "demographicExt", "wPhoneExt", "71",
                "loc 022", "022", "B", null);
        var missingKey = new PhoneOriginalRow(null, "form", "typo-fixed", "demographic", "phone", null,
                "604=555-0123", "+16045550123", "A", null);
        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            jdbc.update("INSERT INTO contact_save (id) VALUES (?)", 42);
            dao.save(List.of(first, missingKey), null);
        })).isInstanceOf(DataAccessResourceFailureException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM contact_save", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM phone_number_original", Integer.class)).isZero();
        transactions.executeWithoutResult(status -> dao.save(List.of(first), "42"));
        assertThat(jdbc.queryForObject("SELECT row_key FROM phone_number_original", String.class)).isEqualTo("71");
    }

    @Test
    void shouldKeepTheFirstReport_whenSomeoneTriesToFinalizeARunAgain() throws SQLException {
        try (Connection connection = db.dataSource().getConnection()) {
            long id = PhoneOriginalWriter.insertRun(connection, "import");
            PhoneOriginalWriter.finishRun(connection, id, "{\"changed\":0}");
            assertThatThrownBy(() -> PhoneOriginalWriter.finishRun(connection, id, "{\"changed\":1}"))
                    .isInstanceOf(SQLException.class);
            assertThat(jdbc.queryForObject("SELECT detail FROM phone_number_original WHERE id=?", String.class, id))
                    .isEqualTo("{\"changed\":0}");
        }
    }

    @Test
    void shouldRejectAMissingReport_beforeFinalizingTheRun() throws SQLException {
        try (Connection connection = db.dataSource().getConnection()) {
            long id = PhoneOriginalWriter.insertRun(connection, "import");
            assertThatThrownBy(() -> PhoneOriginalWriter.finishRun(connection, id, null))
                    .isInstanceOf(NullPointerException.class);
            PhoneOriginalWriter.finishRun(connection, id, "{\"changed\":0}");
        }
    }

    @Test
    void shouldEnableTheMetadataOnlyFixMessage_inTheShippedLogConfiguration() throws Exception {
        try (var input = Files.newInputStream(Path.of("src/main/resources/log4j2.xml"));
             var logging = new LoggerContext("phone-original-defaults")) {
            var config = new XmlConfiguration(logging, new ConfigurationSource(input));
            logging.start(config);
            var logger = config.getLoggerConfig(PhoneOriginalDao.class.getName());
            assertThat(logger.getName()).isEqualTo(PhoneOriginalDao.class.getName());
            assertThat(logger.getLevel()).isEqualTo(Level.INFO);
            assertThat(logger.getAppenders()).containsKey("Console");
            assertThat(logger.isAdditive()).isFalse();
        }
    }
}
