/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.reminder;

import io.github.carlos_emr.carlos.test.base.MariaDbTestConnections;
import io.github.carlos_emr.carlos.utility.MariaDbCompatibilityDriver;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Two servers deciding the same visit at once on real MariaDB (#5887): two bookings for one patient at one start
 * are two reminders, each claimed by its own server. Only one may be marked as being sent.
 *
 * <p>It follows the statement order of the reminder service's same-visit step: the reminder and its appointment are
 * read first (to learn the patient), then the patient row is locked, then the other bookings' reminders are read and
 * this one is marked, all in one transaction. H2 cannot show this, so it runs only against the throwaway MariaDB
 * server or schema named in {@code CARLOS_TEST_MARIADB_URL} (with {@code CARLOS_TEST_MARIADB_USER} and
 * {@code CARLOS_TEST_MARIADB_PASSWORD}). It uses the fixed schema {@code carlos_race_reminder_visit}, made when
 * missing, and two tables of its own there; it empties them, never drops them. FAKE patients only.
 *
 * <p>The control shows why the step runs at READ COMMITTED: at MariaDB's default REPEATABLE READ, the first plain
 * read fixes the snapshot, so a server that waited on the patient lock still reads the other bookings as they were
 * before the other server marked its reminder, and both are marked.
 */
@Tag("integration")
@Tag("mariadb")
class AppointmentReminderVisitLockMariaDbIntegrationTest {

    private static final String SCHEMA = "carlos_race_reminder_visit";
    private static final int PATIENT = 42;

    @Test
    void shouldMarkOnlyOneReminderForTheVisit_whenTwoServersCheckItAtOnceUnderThePatientLock() throws Exception {
        String url = schemaUrl();
        prepare(url);
        try {
            assertThat(raceTwoServers(url, Connection.TRANSACTION_READ_COMMITTED)).isEqualTo(1);
            assertThat(markedForTheVisit(url)).isEqualTo(1);
        } finally {
            empty(url);
        }
    }

    /**
     * The service's own step transactions, built as production builds them ({@code JpaTransactionManager} over a
     * Hibernate {@code EntityManagerFactory}, the application's dialect and JDBC adapter), really run their statements
     * at READ COMMITTED on MariaDB: the setting reaches the connection, not only the template. The control is a plain
     * template on the same manager, which keeps the server's default.
     */
    @Test
    void shouldRunTheServiceVisitStepAtReadCommitted_onTheRealConnection() throws Exception {
        String url = schemaUrl();
        LocalContainerEntityManagerFactoryBean factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new SimpleDriverDataSource(new MariaDbCompatibilityDriver(), url,
                System.getenv("CARLOS_TEST_MARIADB_USER"), System.getenv("CARLOS_TEST_MARIADB_PASSWORD")));
        // No entities: only the transaction path is under test.
        factory.setPackagesToScan("io.github.carlos_emr.carlos.appointment.reminder.noentities");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        Properties jpa = new Properties();
        jpa.setProperty("hibernate.dialect", "io.github.carlos_emr.carlos.util.persistence.OscarMySQL5Dialect");
        factory.setJpaProperties(jpa);
        factory.afterPropertiesSet();
        EntityManagerFactory entityManagers = factory.getObject();
        try {
            JpaTransactionManager transactionManager = new JpaTransactionManager(entityManagers);
            TransactionCallback<Object> isolation = status -> EntityManagerFactoryUtils
                    .getTransactionalEntityManager(entityManagers)
                    .createNativeQuery("SELECT @@transaction_isolation").getSingleResult();

            assertThat(AppointmentReminderService.visitTransactions(transactionManager).execute(isolation))
                    .hasToString("READ-COMMITTED");
            assertThat(new TransactionTemplate(transactionManager).execute(isolation))
                    .as("control: a plain template keeps the server's default")
                    .hasToString(serverDefaultIsolation(url));
        } finally {
            factory.destroy();
        }
    }

    @Test
    void shouldMarkBoth_whenTheStepRunsAtRepeatableRead_asTheControlForTheIsolationLevel() throws Exception {
        String url = schemaUrl();
        prepare(url);
        try {
            assertThat(raceTwoServers(url, Connection.TRANSACTION_REPEATABLE_READ))
                    .as("the snapshot from the first read hides the other server's mark")
                    .isEqualTo(2);
        } finally {
            empty(url);
        }
    }

    /** The throwaway schema's URL: the fixed schema on a server URL, or the URL itself when it names that schema. */
    private static String schemaUrl() throws Exception {
        String url = System.getenv("CARLOS_TEST_MARIADB_URL");
        assumeTrue(url != null, "throwaway MariaDB server not configured");
        if (url.matches("jdbc:(mysql|mariadb)://[^/]+/")) {
            try (Connection admin = connect(url); Statement statement = admin.createStatement()) {
                statement.execute("CREATE DATABASE IF NOT EXISTS carlos_race_reminder_visit");
            }
            return url + SCHEMA;
        }
        assumeTrue(url.contains(SCHEMA), "throwaway MariaDB schema not configured");
        return url;
    }

    /** One FAKE patient with two bookings at one start, neither reminded yet. */
    private static void prepare(String url) throws Exception {
        try (Connection setup = connect(url); Statement statement = setup.createStatement()) {
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS visit_lock_patient (
                      demographic_no INT PRIMARY KEY
                    ) ENGINE=InnoDB""");
            statement.execute("""
                    CREATE TABLE IF NOT EXISTS visit_lock_reminder (
                      id BIGINT PRIMARY KEY,
                      demographic_no INT NOT NULL,
                      start_at DATETIME NOT NULL,
                      status VARCHAR(16) NULL,
                      KEY (demographic_no, start_at)
                    ) ENGINE=InnoDB""");
        }
        empty(url);
        try (Connection setup = connect(url)) {
            try (PreparedStatement patient = setup.prepareStatement(
                    "INSERT INTO visit_lock_patient (demographic_no) VALUES (?)")) {
                patient.setInt(1, PATIENT);
                patient.executeUpdate();
            }
            try (PreparedStatement booking = setup.prepareStatement("""
                    INSERT INTO visit_lock_reminder (id, demographic_no, start_at, status)
                    VALUES (?, ?, '2026-12-09 09:30:00', NULL)""")) {
                for (long id = 1; id <= 2; id++) {
                    booking.setLong(1, id);
                    booking.setInt(2, PATIENT);
                    booking.executeUpdate();
                }
            }
        }
    }

    private static void empty(String url) throws Exception {
        try (Connection cleanup = connect(url); Statement statement = cleanup.createStatement()) {
            statement.executeUpdate("DELETE FROM visit_lock_reminder");
            statement.executeUpdate("DELETE FROM visit_lock_patient");
        }
    }

    /** Both servers run the step for their own reminder at once; the number of reminders marked. */
    private static int raceTwoServers(String url, int isolation) throws Exception {
        CyclicBarrier bothHaveRead = new CyclicBarrier(2);
        ExecutorService servers = Executors.newFixedThreadPool(2);
        try {
            List<Future<Boolean>> marked = new ArrayList<>();
            for (long id = 1; id <= 2; id++) {
                long reminderId = id;
                marked.add(servers.submit(() -> checkAndMark(url, reminderId, isolation, bothHaveRead)));
            }
            int count = 0;
            for (Future<Boolean> server : marked) {
                count += server.get(60, TimeUnit.SECONDS) ? 1 : 0;
            }
            return count;
        } finally {
            servers.shutdownNow();
        }
    }

    /**
     * One server's same-visit step: read its reminder, lock the patient row, read the other bookings' reminders for
     * this patient and start, and mark its own as being sent only when none is sent or being sent.
     */
    private static boolean checkAndMark(String url, long reminderId, int isolation, CyclicBarrier bothHaveRead)
            throws Exception {
        try (Connection connection = connect(url)) {
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(isolation);
            int patient;
            java.sql.Timestamp start;
            try (PreparedStatement own = connection.prepareStatement(
                    "SELECT demographic_no, start_at FROM visit_lock_reminder WHERE id = ?")) {
                own.setLong(1, reminderId);
                try (ResultSet row = own.executeQuery()) {
                    row.next();
                    patient = row.getInt(1);
                    start = row.getTimestamp(2);
                }
            }
            // Both servers have read their own booking before either takes the lock.
            bothHaveRead.await(30, TimeUnit.SECONDS);
            try (PreparedStatement lock = connection.prepareStatement(
                    "SELECT demographic_no FROM visit_lock_patient WHERE demographic_no = ? FOR UPDATE")) {
                lock.setInt(1, patient);
                lock.executeQuery().close();
            }
            boolean covered;
            try (PreparedStatement siblings = connection.prepareStatement("""
                    SELECT COUNT(*) FROM visit_lock_reminder
                     WHERE demographic_no = ? AND start_at = ? AND id <> ? AND status IN ('SENDING', 'SENT')""")) {
                siblings.setInt(1, patient);
                siblings.setTimestamp(2, start);
                siblings.setLong(3, reminderId);
                try (ResultSet count = siblings.executeQuery()) {
                    count.next();
                    covered = count.getInt(1) > 0;
                }
            }
            if (!covered) {
                try (PreparedStatement mark = connection.prepareStatement(
                        "UPDATE visit_lock_reminder SET status = 'SENDING' WHERE id = ?")) {
                    mark.setLong(1, reminderId);
                    mark.executeUpdate();
                }
            }
            connection.commit();
            return !covered;
        }
    }

    private static int markedForTheVisit(String url) throws Exception {
        try (Connection check = connect(url); PreparedStatement count = check.prepareStatement(
                "SELECT COUNT(*) FROM visit_lock_reminder WHERE demographic_no = ? AND status = 'SENDING'")) {
            count.setInt(1, PATIENT);
            try (ResultSet result = count.executeQuery()) {
                result.next();
                return result.getInt(1);
            }
        }
    }

    /** The isolation level a fresh connection has before any transaction asks for another. */
    private static String serverDefaultIsolation(String url) throws Exception {
        try (Connection connection = connect(url); Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT @@transaction_isolation")) {
            result.next();
            return result.getString(1);
        }
    }

    private static Connection connect(String url) throws Exception {
        return MariaDbTestConnections.open(url, System.getenv("CARLOS_TEST_MARIADB_USER"),
                System.getenv("CARLOS_TEST_MARIADB_PASSWORD"));
    }
}
