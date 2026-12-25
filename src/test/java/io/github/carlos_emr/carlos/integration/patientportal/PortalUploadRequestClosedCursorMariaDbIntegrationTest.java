/**
 * Copyright (c) 2026 CARLOS EMR Project Contributors. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This file is part of the CARLOS EMR Project.
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.test.base.MariaDbTestConnections;
import io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;

/**
 * The closed-request cursor's SQL ({@link PortalUploadRequestDao#closedThrough} and
 * {@link PortalUploadRequestDao#advanceClosedThrough}) against a real MariaDB, through the DAO and its owning
 * transaction: what a mock cannot show. The table comes from its own migration
 * ({@code V1.0.<n>__mycarlos_upload_request_closed_cursor.sql}); while that file is not in the tree the class is
 * skipped, never passed.
 *
 * <p>{@code CARLOS_TEST_MARIADB_URL} is either a server URL ending in {@code /}, where the class creates the
 * scratch schema {@value #SCRATCH_SCHEMA} with the migration's table and drops it afterwards, or the URL of a
 * schema that already has the table (Flyway-migrated), where it only adds and removes rows for its own FAKE
 * clinic ids. The SQL is all constant text: the schema name is fixed, never built.
 *
 * @since 2026-12-16
 */
@Tag("integration")
@Tag("mariadb")
@Isolated
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class PortalUploadRequestClosedCursorMariaDbIntegrationTest {
    static final String SCRATCH_SCHEMA = "carlos_upload_request_cursor_it";
    private static final String CREATE_SCRATCH = """
            CREATE DATABASE carlos_upload_request_cursor_it""";
    private static final String DROP_SCRATCH = """
            DROP DATABASE IF EXISTS carlos_upload_request_cursor_it""";
    private static final String REMOVE_OWN_ROWS = """
            DELETE FROM mycarlos_upload_request_closed_cursor WHERE BINARY clinic_id IN (BINARY ?, BINARY ?)""";
    private static final Path COMMON_MIGRATIONS = Path.of(System.getProperty("basedir", "."))
            .resolve("database/mysql/migration/common");
    private static final String MIGRATION = "mycarlos_upload_request_closed_cursor";
    private static final String CLINIC = "clinic-FAKE-cursor-" + UUID.randomUUID().toString().substring(0, 8);
    /** The same id in other letters: the key is utf8mb4_bin, so it is another clinic. */
    private static final String CLINIC_OTHER_CASE = CLINIC.toUpperCase(Locale.ROOT);
    private static final int RACERS = 6;

    private String user;
    private String password;
    private String serverUrl;
    private String schemaUrl;
    private SessionFactory factory;
    private PortalMyCarlosInventoryTransactions owner;
    private PortalUploadRequestDao dao;

    @BeforeAll
    void openDatabase() throws Exception {
        String url = System.getenv("CARLOS_TEST_MARIADB_URL");
        assumeTrue(url != null && !url.isBlank(), "throwaway MariaDB server not configured");
        Path migration = migration();
        assumeTrue(migration != null, "the closed-request cursor's migration is not in this tree yet");
        user = System.getenv("CARLOS_TEST_MARIADB_USER");
        password = System.getenv("CARLOS_TEST_MARIADB_PASSWORD");
        if (url.matches("jdbc:(mysql|mariadb)://[^/]+/")) {
            serverUrl = url;
            try (Connection admin = MariaDbTestConnections.open(serverUrl, user, password);
                    Statement statement = admin.createStatement()) {
                statement.execute(DROP_SCRATCH);
                statement.execute(CREATE_SCRATCH);
            }
            schemaUrl = serverUrl + SCRATCH_SCHEMA;
            String sql = Files.readString(migration, StandardCharsets.UTF_8);
            int start = sql.indexOf("CREATE TABLE " + MIGRATION + " (");
            assertThat(start).as("the migration's CREATE TABLE").isNotNegative();
            try (Connection fixture = MariaDbTestConnections.open(schemaUrl, user, password);
                    Statement statement = fixture.createStatement()) {
                statement.execute(sql.substring(start, sql.indexOf(';', start)));
            }
        } else {
            schemaUrl = url;
        }
        try (Connection check = MariaDbTestConnections.open(schemaUrl, user, password);
                Statement statement = check.createStatement();
                var version = statement.executeQuery("SELECT VERSION()")) {
            assertThat(version.next()).isTrue();
            assertThat(version.getString(1)).containsIgnoringCase("MariaDB");
        }
        factory = new Configuration()
                .setProperty("hibernate.connection.driver_class", MariaDbCompatibilityDriver.class.getName())
                .setProperty("hibernate.connection.url", schemaUrl)
                .setProperty("hibernate.connection.username", user == null ? "" : user)
                .setProperty("hibernate.connection.password", password == null ? "" : password)
                .setProperty("hibernate.connection.pool_size", Integer.toString(RACERS + 2))
                .setProperty("hibernate.connection.isolation", Integer.toString(Connection.TRANSACTION_REPEATABLE_READ))
                // Spring's HibernateJpaDialect applies the owner's REPEATABLE READ only to a connection held for the
                // session; with Hibernate's default release mode it refuses any custom isolation level.
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .setProperty("hibernate.dialect", OscarMySQL5Dialect.class.getName())
                .setProperty("hibernate.hbm2ddl.auto", "none")
                .setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
        JpaTransactionManager manager = new JpaTransactionManager(factory);
        manager.setJpaDialect(new HibernateJpaDialect());
        owner = new PortalMyCarlosInventoryTransactions(manager, factory, mock(ProviderLabRoutingDao.class));
        dao = new PortalUploadRequestDao(factory);
    }

    @AfterAll
    void closeDatabase() throws SQLException {
        try {
            if (factory != null) {
                factory.close();
            }
        } finally {
            if (serverUrl != null) {
                try (Connection admin = MariaDbTestConnections.open(serverUrl, user, password);
                        Statement statement = admin.createStatement()) {
                    statement.execute(DROP_SCRATCH);
                }
            } else if (schemaUrl != null) {
                removeOwnRows();
            }
        }
    }

    @BeforeEach
    void noRowsOfOurs() throws SQLException {
        removeOwnRows();
    }

    private void removeOwnRows() throws SQLException {
        try (Connection c = MariaDbTestConnections.open(schemaUrl, user, password);
                PreparedStatement delete = c.prepareStatement(REMOVE_OWN_ROWS)) {
            delete.setString(1, CLINIC);
            delete.setString(2, CLINIC_OTHER_CASE);
            delete.executeUpdate();
        }
    }

    /** The one common migration named {@code V1.0.<n>__<name>.sql}, or null when there is none yet. */
    private static Path migration() throws IOException {
        if (!Files.isDirectory(COMMON_MIGRATIONS)) {
            return null;
        }
        try (Stream<Path> files = Files.list(COMMON_MIGRATIONS)) {
            List<Path> found = files
                    .filter(p -> p.getFileName().toString().matches("V1\\.0\\.\\d+__" + Pattern.quote(MIGRATION) + "\\.sql"))
                    .toList();
            assertThat(found).as("at most one %s migration", MIGRATION).hasSizeLessThanOrEqualTo(1);
            return found.isEmpty() ? null : found.get(0);
        }
    }

    private long through(String clinic) {
        return owner.executeApprovalOnly(() -> dao.closedThrough(clinic));
    }

    private boolean advance(String clinic, long from, long to) {
        return owner.executeApprovalOnly(() -> dao.advanceClosedThrough(clinic, from, to));
    }

    @Test
    @DisplayName("should read 0 before a clinic's first page, move only from the value it holds, and read the move back")
    void shouldMoveTheCursor_onlyFromTheValueItHolds() {
        assertThat(through(CLINIC)).isZero();

        assertThat(advance(CLINIC, 0, 9)).isTrue();
        assertThat(through(CLINIC)).isEqualTo(9);
        assertThat(advance(CLINIC, 0, 5)).as("a stale move from 0").isFalse();
        assertThat(through(CLINIC)).isEqualTo(9);
        assertThat(advance(CLINIC, 9, 12)).isTrue();
        assertThat(through(CLINIC)).isEqualTo(12);
    }

    @Test
    @DisplayName("should keep a clinic id that differs only in letter case as another clinic")
    void shouldKeepTheClinics_apartByLetterCase() {
        assertThat(advance(CLINIC, 0, 7)).isTrue();

        assertThat(through(CLINIC_OTHER_CASE)).isZero();
        assertThat(advance(CLINIC_OTHER_CASE, 0, 3)).isTrue();
        assertThat(through(CLINIC)).isEqualTo(7);
        assertThat(through(CLINIC_OTHER_CASE)).isEqualTo(3);
    }

    @Test
    @DisplayName("should let exactly one of several runs that start together move the cursor from 0")
    void shouldLetOneRunWin_whenSeveralMoveTheCursorAtOnce() throws Exception {
        CyclicBarrier together = new CyclicBarrier(RACERS);
        ExecutorService pool = Executors.newFixedThreadPool(RACERS);
        List<Future<Boolean>> runs = new ArrayList<>();
        try {
            for (int run = 1; run <= RACERS; run++) {
                long to = 100L + run;
                runs.add(pool.submit(() -> {
                    together.await(30, TimeUnit.SECONDS);
                    return advance(CLINIC, 0, to);
                }));
            }
            int won = 0;
            for (Future<Boolean> run : runs) {
                won += run.get(60, TimeUnit.SECONDS) ? 1 : 0;
            }
            assertThat(won).as("runs that moved the cursor from 0").isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
        assertThat(through(CLINIC)).isBetween(101L, 100L + RACERS);
    }
}
