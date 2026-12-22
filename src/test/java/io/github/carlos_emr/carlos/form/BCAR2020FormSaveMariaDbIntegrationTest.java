/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
package io.github.carlos_emr.carlos.form;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020Dao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020DataDao;
import io.github.carlos_emr.carlos.commn.dao.forms.FormBCAR2020TextDao;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Data;
import io.github.carlos_emr.carlos.form.model.FormBCAR2020Text;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.base.MariaDbTestUrl;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import java.sql.Connection;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

/**
 * Zero dates and row locks are behaviour of the server, so H2 cannot show either. The driver settings are those that CARLOS
 * ships, and the isolation level of the connections is the one that a server has by default.
 */
@Tag("integration")
@Tag("form")
@Tag("mariadb-native")
@DisplayName("BC-AR 2020 saves on MariaDB")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_URL", matches = ".+")
class BCAR2020FormSaveMariaDbIntegrationTest {
    private static final int PATIENT = 42;
    private static final int OTHER_PATIENT = 43;
    private static final String ZERO = "0000-00-00 00:00:00";

    private final LoggedInInfo actor = mock(LoggedInInfo.class);
    private final Properties credentials = new Properties();
    private String server;
    private String database;
    private SessionFactory factory;
    private JdbcTemplate jdbc;
    private FormBCAR2020DataDao data;
    private BCAR2020FormSaveService service;

    private void open(String mode) throws Exception {
        server = MariaDbTestUrl.requireServerUrl(System.getenv("CARLOS_TEST_MARIADB_URL"));
        credentials.setProperty("user", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_USER", "root"));
        credentials.setProperty("password", System.getenv().getOrDefault("CARLOS_TEST_MARIADB_PASSWORD", ""));
        database = "carlos_test_bcar_" + UUID.randomUUID().toString().replace("-", "");
        execute("CREATE DATABASE " + database + " CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        jdbc = new JdbcTemplate(new DriverManagerDataSource(MariaDbTestUrl.toNativeUrl(server) + database + "?sessionVariables=sql_mode=''",
                credentials.getProperty("user"), credentials.getProperty("password")));
        jdbc.execute("CREATE TABLE demographic (demographic_no INT PRIMARY KEY)");
        jdbc.execute("CREATE TABLE formBCAR2020 (id INT NOT NULL AUTO_INCREMENT, demographic_no INT NOT NULL, provider_no VARCHAR(6) NOT NULL, formCreated DATE, "
                + "formEdited TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, UNIQUE KEY id (id), KEY patient (demographic_no, id))");
        for (String[] child : new String[][]{{"formBCAR2020Data", "VARCHAR(255) NOT NULL DEFAULT ''"}, {"formBCAR2020Text", "TEXT NOT NULL"}}) {
            jdbc.execute("CREATE TABLE " + child[0] + " (form_id INT NOT NULL, provider_no VARCHAR(6) NOT NULL, page_no INT NOT NULL, field VARCHAR(255) NOT NULL, val "
                    + child[1] + ", field_edited TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP, UNIQUE KEY form_data (form_id, page_no, field))");
        }
        jdbc.update("INSERT INTO demographic VALUES (?), (?)", PATIENT, OTHER_PATIENT);

        var vendor = new HibernateJpaVendorAdapter();
        var configuration = new Configuration().addAnnotatedClass(FormBCAR2020.class).addAnnotatedClass(FormBCAR2020Data.class).addAnnotatedClass(FormBCAR2020Text.class)
                .setProperty("hibernate.connection.driver_class", MariaDbCompatibilityDriver.class.getName())
                .setProperty("hibernate.connection.url", server + database + "?zeroDateTimeBehavior=round&jdbcCompliantTruncation=false&sessionVariables=sql_mode='" + mode
                        + "',innodb_lock_wait_timeout=3")
                .setProperty("hibernate.connection.username", credentials.getProperty("user"))
                .setProperty("hibernate.connection.password", credentials.getProperty("password"))
                .setProperty("hibernate.connection.isolation", String.valueOf(Connection.TRANSACTION_REPEATABLE_READ))
                .setProperty("hibernate.connection.pool_size", "4")
                .setProperty("hibernate.dialect", "io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect")
                .setProperty("hibernate.hbm2ddl.auto", "none");
        configuration.getProperties().putAll(vendor.getJpaPropertyMap());
        factory = configuration.buildSessionFactory();
        var transactions = new JpaTransactionManager(factory);
        transactions.setJpaDialect(vendor.getJpaDialect());
        var entities = SharedEntityManagerCreator.createSharedEntityManager(factory);
        var forms = new FormBCAR2020Dao();
        data = spy(new FormBCAR2020DataDao());
        var text = new FormBCAR2020TextDao();
        for (Object dao : List.of(forms, data, text)) ReflectionTestUtils.setField(dao, "entityManager", entities);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        var proxy = new ProxyFactory(new BCAR2020FormSaveService(forms, data, text, security, mock(OriginalFormTable.class)));
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactions, new AnnotationTransactionAttributeSource()));
        service = (BCAR2020FormSaveService) proxy.getProxy();
    }

    @AfterEach
    void dropOwnedDatabase() throws Exception {
        if (factory != null) factory.close();
        if (database != null) execute("DROP DATABASE IF EXISTS " + database);
    }

    private void execute(String sql) throws Exception {
        try (var connection = DriverManager.getConnection(MariaDbTestUrl.toNativeUrl(server), credentials); var statement = connection.createStatement()) {
            statement.executeUpdate(sql);
        }
    }

    private int record(int patient) {
        jdbc.update("INSERT INTO formBCAR2020 (demographic_no, provider_no, formCreated) VALUES (?, '999997', '2020-01-02')", patient);
        return jdbc.queryForObject("SELECT MAX(id) FROM formBCAR2020", Integer.class);
    }

    private void answer(String table, int form, int page, String field, String value, String edited) {
        jdbc.update("INSERT INTO " + table + " VALUES (?, '999997', ?, ?, ?, ?)", form, page, field, value, edited);
    }

    /** Value and stored date of an answer, as the server has them. */
    private List<String> stored(String table, int form, String field) {
        return jdbc.queryForObject("SELECT val, CAST(field_edited AS CHAR) FROM " + table + " WHERE form_id = ? AND field = ?",
                (row, index) -> List.of(row.getString(1), row.getString(2)), form, field);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "STRICT_TRANS_TABLES"})
    void shouldKeepAZeroDate_whenAnotherAnswerIsSaved(String mode) throws Exception {
        open(mode);
        int source = record(PATIENT);
        for (var table : Map.of("formBCAR2020Data", "t_", "formBCAR2020Text", "mt_").entrySet()) {
            answer(table.getKey(), source, 2, table.getValue() + "other", "FAKE other page", ZERO);
            answer(table.getKey(), source, 1, table.getValue() + "same", "FAKE same", ZERO);
            answer(table.getKey(), source, 1, table.getValue() + "changed", "FAKE before", ZERO);
            answer(table.getKey(), source, 1, table.getValue() + "dated", "FAKE dated", "2019-05-06 07:08:09");
        }

        int saved = service.saveVersion(actor, source, PATIENT, 1, Map.of("t_same", "FAKE same", "t_changed", "FAKE after", "t_dated", "FAKE dated",
                "mt_same", "FAKE same", "mt_changed", "FAKE after", "mt_dated", "FAKE dated")).getId();

        assertThat(saved).isGreaterThan(source);
        String today = jdbc.queryForObject("SELECT CAST(CURRENT_DATE AS CHAR)", String.class);
        for (var table : Map.of("formBCAR2020Data", "t_", "formBCAR2020Text", "mt_").entrySet()) {
            assertThat(stored(table.getKey(), saved, table.getValue() + "other")).containsExactly("FAKE other page", ZERO);
            assertThat(stored(table.getKey(), saved, table.getValue() + "same")).containsExactly("FAKE same", ZERO);
            assertThat(stored(table.getKey(), saved, table.getValue() + "dated")).containsExactly("FAKE dated", "2019-05-06 07:08:09");
            assertThat(stored(table.getKey(), saved, table.getValue() + "changed").getFirst()).isEqualTo("FAKE after");
            assertThat(stored(table.getKey(), saved, table.getValue() + "changed").getLast()).startsWith(today);
            assertThat(stored(table.getKey(), source, table.getValue() + "changed")).containsExactly("FAKE before", ZERO);
        }
    }

    /** The other chart has no record yet, or one: its new row falls beside the rows that the first save has locked. */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldSaveAnotherChart_whileTheFirstSaveIsNotFinished(boolean otherHasARecord) throws Exception {
        open("");
        int source = record(PATIENT);
        int other = otherHasARecord ? record(OTHER_PATIENT) : 0;
        var locked = new CountDownLatch(1);
        var finish = new CountDownLatch(1);
        doAnswer(call -> {
            if (call.getArgument(0).equals(source)) {
                locked.countDown();
                assertThat(finish.await(30, TimeUnit.SECONDS)).isTrue();
            }
            return call.callRealMethod();
        }).when(data).findFields(anyInt());
        try (var pool = Executors.newSingleThreadExecutor()) {
            var first = pool.submit(() -> service.saveVersion(actor, source, PATIENT, 1, Map.of("t_first", "FAKE first")).getId());
            try {
                assertThat(locked.await(30, TimeUnit.SECONDS)).isTrue();
                assertThat(service.saveVersion(actor, other, OTHER_PATIENT, 1, Map.of("t_second", "FAKE second")).getId()).isGreaterThan(source);
                assertThat(first.isDone()).as("the first save still has its locks").isFalse();
            } finally {
                finish.countDown();
            }
            assertThat(first.get(30, TimeUnit.SECONDS)).isGreaterThan(source);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM formBCAR2020 WHERE provider_no = '999998'", Integer.class)).isEqualTo(2);
    }

    /** A page that is still open, or was sent by an old window, when a newer record exists. */
    @Test
    void shouldRefuseAPage_thatIsOlderThanTheNewestRecord() throws Exception {
        open("");
        int source = record(PATIENT);
        answer("formBCAR2020Data", source, 1, "t_note", "FAKE opened", "2019-05-06 07:08:09");
        int newest = service.saveVersion(actor, source, PATIENT, 1, Map.of("t_note", "FAKE newer", "mt_note", "FAKE newer")).getId();

        assertThatThrownBy(() -> service.saveVersion(actor, source, PATIENT, 1, Map.of("t_note", "FAKE older", "mt_note", "FAKE older"))).isInstanceOf(RehabSubmission.Stale.class);

        assertThat(jdbc.queryForList("SELECT id FROM formBCAR2020 ORDER BY id", Integer.class)).containsExactly(source, newest);
        for (String table : List.of("formBCAR2020Data", "formBCAR2020Text")) {
            assertThat(jdbc.queryForList("SELECT val FROM " + table + " ORDER BY form_id", String.class)).as(table).doesNotContain("FAKE older").endsWith("FAKE newer");
        }
    }
}
