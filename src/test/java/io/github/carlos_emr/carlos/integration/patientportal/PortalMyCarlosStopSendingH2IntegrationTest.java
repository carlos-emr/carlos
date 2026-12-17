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
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosDeliveryOutboxDao.SendingChoice;
import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.hibernate.cfg.Configuration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.vendor.HibernateJpaDialect;

/**
 * The patient's "stop sending" in the database, on H2: {@code PortalMyCarlosDeliveryOutboxDao.stopSending},
 * {@code resumeSending}, {@code sendingStopped} and {@code sendingChoice}, each run in the outbox's own owning
 * transaction, against the committed {@code V1.0.86} outbox DDL and the baseline {@code property} table.
 *
 * <p>Only the MariaDB-only clauses (character sets, collations and the engine) are removed from the DDL; every column,
 * key and CHECK stays, so a fence that broke a CHECK fails here. A stop fences this patient's copies that are queued
 * ({@code staged}) or waiting in the mailbox, and only those, in this clinic only. What H2 cannot show is MariaDB's
 * locking: {@code PortalMyCarlosStopSendingMariaIntegrationTest} runs the same choices through the whole sender on
 * MariaDB when its credentials are given. FAKE identifiers only.
 *
 * @since 2026-12-15
 */
@Tag("integration")
@Tag("dao")
class PortalMyCarlosStopSendingH2IntegrationTest {
    private static final Path MIGRATIONS = Path.of(System.getProperty("basedir", "."), "database/mysql/migration/common");
    private static final String PATIENT_RECIPIENT = "rcp-FAKE0001aaaaaaaaaaaa";
    private static final String OTHER_RECIPIENT = "rcp-FAKE0002bbbbbbbbbbbb";
    private static final int PATIENT = 123;
    private static final int OTHER_PATIENT = 456;

    private static String url;
    private static EntityManagerFactory factory;
    private static PortalMyCarlosDeviceApprovalTransactions tx;
    private static PortalMyCarlosDeliveryOutboxDao dao;
    private long originalId;

    /** The {@code CREATE TABLE} statement for {@code table} in {@code sql}, without the MariaDB-only clauses. */
    static String h2Table(String sql, String table) {
        Matcher found = Pattern.compile("(?s)CREATE TABLE `?" + table + "`? \\(.*?\\n\\)[^;]*;").matcher(sql);
        if (!found.find()) throw new IllegalStateException("no CREATE TABLE " + table);
        return found.group().replaceAll("CHARACTER SET \\w+ COLLATE \\w+", "")
                .replaceAll("\\)\\s*ENGINE=[^;]*;", ")");
    }

    @BeforeAll
    static void openDatabase() {
        // property.value is a column name in CARLOS and a keyword in H2 2.x, as the other H2 test databases allow for.
        url = "jdbc:h2:mem:mycarlos_stop_" + UUID.randomUUID() + ";MODE=MySQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
        factory = new Configuration().setProperty("hibernate.connection.url", url)
                .setProperty("hibernate.connection.driver_class", "org.h2.Driver")
                .setProperty("hibernate.connection.username", "sa").setProperty("hibernate.connection.password", "")
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .setProperty("hibernate.hbm2ddl.auto", "none").setProperty("hibernate.show_sql", "false")
                .buildSessionFactory();
        var manager = new JpaTransactionManager(factory);
        // The owner asks for REPEATABLE_READ, which Spring's default JPA dialect refuses; production sets the Hibernate one.
        manager.setJpaDialect(new HibernateJpaDialect());
        tx = new PortalMyCarlosDeviceApprovalTransactions(
                new PortalMyCarlosInventoryTransactions(manager, factory, mock(ProviderLabRoutingDao.class)),
                new PortalMyCarlosKeyInventoryWorker(mock(PropertyDao.class)));
        dao = new PortalMyCarlosDeliveryOutboxDao(factory);
    }

    @AfterAll
    static void closeDatabase() throws SQLException {
        if (factory != null) factory.close();
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("DROP ALL OBJECTS");
            s.execute("SHUTDOWN");
        }
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(url, "sa", "");
    }

    @BeforeEach
    void freshTables() throws Exception {
        String outboxDdl = Files.readString(MIGRATIONS.resolve("V1.0.86__mycarlos_sender_outbox.sql"), StandardCharsets.UTF_8);
        String baseline = Files.readString(MIGRATIONS.resolve("V1__baseline_schema.sql"), StandardCharsets.UTF_8);
        try (Connection c = connect(); Statement s = c.createStatement()) {
            s.execute("DROP TABLE IF EXISTS mycarlos_delivery_outbox");
            s.execute("DROP TABLE IF EXISTS mycarlos_delivery_original");
            s.execute("DROP TABLE IF EXISTS property");
            s.execute(h2Table(outboxDdl, "mycarlos_delivery_original"));
            s.execute(h2Table(outboxDdl, "mycarlos_delivery_outbox"));
            s.execute(h2Table(baseline, "property"));
            try (PreparedStatement q = c.prepareStatement("INSERT INTO mycarlos_delivery_original "
                    + "(clinic_id,delivery_id,original_sha256,encrypted_original,created_at) VALUES ('clinic-a',?,?,?,1)",
                    Statement.RETURN_GENERATED_KEYS)) {
                q.setString(1, UUID.randomUUID().toString());
                q.setBytes(2, new byte[32]);
                q.setBytes(3, new byte[64]);
                q.executeUpdate();
                try (ResultSet keys = q.getGeneratedKeys()) {
                    keys.next();
                    originalId = keys.getLong(1);
                }
            }
        }
    }

    /** One outbox row in {@code state}; returns its delivery id. A picked-up copy carries its receipt, as the CHECK asks. */
    private String copy(String clinic, int patient, String state) throws SQLException {
        String delivery = UUID.randomUUID().toString();
        boolean pickedUp = "picked_up".equals(state);
        boolean leased = "staged".equals(state);
        try (Connection c = connect(); PreparedStatement q = c.prepareStatement("INSERT INTO mycarlos_delivery_outbox "
                + "(original_id,clinic_id,delivery_id,device_key_id,demographic_no,accepted_device_id,acceptance_version,"
                + "config_sha256,encrypted_snapshot,snapshot_sha256,state,lease_id,lease_until,failure_code,"
                + "encrypted_receipt,receipt_sha256,receipt_jti) VALUES (?,?,?,?,?,1,0,?,?,?,?,?,?,?,?,?,?)")) {
            q.setLong(1, originalId);
            q.setString(2, clinic);
            q.setString(3, delivery);
            q.setString(4, "k".repeat(43));
            q.setInt(5, patient);
            q.setBytes(6, new byte[32]);
            q.setBytes(7, new byte[64]);
            q.setBytes(8, new byte[32]);
            q.setString(9, state);
            q.setString(10, leased ? UUID.randomUUID().toString() : null);
            if (leased) q.setLong(11, 1_796_000_000L); else q.setNull(11, java.sql.Types.BIGINT);
            q.setString(12, "error".equals(state) ? "portal_failure" : null);
            q.setBytes(13, pickedUp ? new byte[64] : null);
            q.setBytes(14, pickedUp ? new byte[32] : null);
            q.setString(15, pickedUp ? UUID.randomUUID().toString() : null);
            q.executeUpdate();
        }
        return delivery;
    }

    /** state, failure_code, lease_id, row_version of one copy. */
    private static List<Object> copyRow(String delivery) throws SQLException {
        try (Connection c = connect(); PreparedStatement q = c.prepareStatement(
                "SELECT state,failure_code,lease_id,lease_until,row_version FROM mycarlos_delivery_outbox WHERE delivery_id=?")) {
            q.setString(1, delivery);
            try (ResultSet r = q.executeQuery()) {
                r.next();
                var row = new ArrayList<Object>();
                row.add(r.getString(1));
                row.add(r.getString(2));
                row.add(r.getString(3));
                row.add(r.getObject(4));
                row.add(r.getLong(5));
                return row;
            }
        }
    }

    private static long stopRows() throws SQLException {
        try (Connection c = connect(); Statement s = c.createStatement();
                ResultSet r = s.executeQuery("SELECT COUNT(*) FROM property WHERE name LIKE 'mycarlos.delivery.stopped.%'")) {
            r.next();
            return r.getLong(1);
        }
    }

    private static boolean stop(String recipient, int patient, String by, long sequence, long at) {
        return tx.withApprovalState(() -> dao.stopSending("clinic-a", recipient, patient, by, sequence, at));
    }

    private static boolean resume(String recipient, String by, long sequence, long at) {
        return tx.withApprovalState(() -> dao.resumeSending("clinic-a", recipient, by, sequence, at));
    }

    private static boolean stopped(String recipient) {
        return tx.withApprovalState(() -> dao.sendingStopped("clinic-a", recipient));
    }

    private static SendingChoice choice(String recipient) {
        return tx.withApprovalState(() -> dao.sendingChoice("clinic-a", recipient)).orElseThrow();
    }

    @Test
    void shouldFenceOnlyThisPatientsQueuedAndWaitingCopies_whenThePatientStopsSending() throws Exception {
        String staged = copy("clinic-a", PATIENT, "staged");
        String waiting = copy("clinic-a", PATIENT, "waiting");
        String pickedUp = copy("clinic-a", PATIENT, "picked_up");
        String expired = copy("clinic-a", PATIENT, "expired");
        String failed = copy("clinic-a", PATIENT, "error");
        String otherPatient = copy("clinic-a", OTHER_PATIENT, "staged");
        String otherClinic = copy("clinic-b", PATIENT, "staged");
        List<Object> pickedUpBefore = copyRow(pickedUp);
        List<Object> otherPatientBefore = copyRow(otherPatient);
        List<Object> otherClinicBefore = copyRow(otherClinic);

        assertThat(stop(PATIENT_RECIPIENT, PATIENT, "patient", 7, 1_796_000_000L)).isTrue();

        assertThat(copyRow(staged)).containsExactly("fenced", "sending_stopped", null, null, 1L);
        assertThat(copyRow(waiting)).containsExactly("fenced", "sending_stopped", null, null, 1L);
        assertThat(copyRow(pickedUp)).isEqualTo(pickedUpBefore);
        assertThat(copyRow(expired)).containsExactly("expired", null, null, null, 0L);
        assertThat(copyRow(failed)).containsExactly("error", "portal_failure", null, null, 0L);
        assertThat(copyRow(otherPatient)).isEqualTo(otherPatientBefore);
        assertThat(copyRow(otherClinic)).isEqualTo(otherClinicBefore);
        assertThat(stopped(PATIENT_RECIPIENT)).isTrue();
        assertThat(choice(PATIENT_RECIPIENT)).isEqualTo(new SendingChoice(true, "patient", 1_796_000_000L));
        assertThat(stopped(OTHER_RECIPIENT)).isFalse();
    }

    @Test
    void shouldKeepTheFirstStop_whenTheStopIsRepeated() throws Exception {
        assertThat(stop(PATIENT_RECIPIENT, PATIENT, "patient", 7, 1_796_000_000L)).isTrue();
        String queuedAfter = copy("clinic-a", PATIENT, "staged");

        assertThat(stop(PATIENT_RECIPIENT, PATIENT, "device", 8, 1_796_000_100L)).isFalse();

        assertThat(stopRows()).isEqualTo(1);
        assertThat(choice(PATIENT_RECIPIENT)).isEqualTo(new SendingChoice(true, "patient", 1_796_000_000L));
        // A repeated stop still fences a copy queued since the first one.
        assertThat(copyRow(queuedAfter)).containsExactly("fenced", "sending_stopped", null, null, 1L);
    }

    @Test
    void shouldLiftTheStopAndKeepCopiesFenced_whenThePatientResumes() throws Exception {
        String staged = copy("clinic-a", PATIENT, "staged");
        stop(PATIENT_RECIPIENT, PATIENT, "patient", 7, 1_796_000_000L);

        assertThat(resume(PATIENT_RECIPIENT, "device", 9, 1_796_000_200L)).isTrue();

        assertThat(stopped(PATIENT_RECIPIENT)).isFalse();
        assertThat(choice(PATIENT_RECIPIENT)).isEqualTo(new SendingChoice(false, "device", 1_796_000_200L));
        assertThat(stopRows()).isEqualTo(1);
        assertThat(copyRow(staged)).containsExactly("fenced", "sending_stopped", null, null, 1L);
        // A copy queued after the resume is not touched by it.
        String afterResume = copy("clinic-a", PATIENT, "waiting");
        assertThat(resume(PATIENT_RECIPIENT, "patient", 10, 1_796_000_300L)).isFalse();
        assertThat(copyRow(afterResume)).containsExactly("waiting", null, null, null, 0L);
        assertThat(choice(PATIENT_RECIPIENT)).isEqualTo(new SendingChoice(false, "device", 1_796_000_200L));
    }

    @Test
    void shouldStopAgainWithItsOwnSourceAndDate_whenAStopFollowsAResume() throws Exception {
        stop(PATIENT_RECIPIENT, PATIENT, "patient", 7, 1_796_000_000L);
        resume(PATIENT_RECIPIENT, "device", 9, 1_796_000_200L);
        String queued = copy("clinic-a", PATIENT, "staged");

        assertThat(stop(PATIENT_RECIPIENT, PATIENT, "device", 11, 1_796_000_400L)).isTrue();

        assertThat(choice(PATIENT_RECIPIENT)).isEqualTo(new SendingChoice(true, "device", 1_796_000_400L));
        assertThat(stopRows()).isEqualTo(1);
        assertThat(copyRow(queued)).containsExactly("fenced", "sending_stopped", null, null, 1L);
    }

    @Test
    void shouldChangeNothing_whenAResumeHasNoStopBeforeIt() throws Exception {
        String waiting = copy("clinic-a", PATIENT, "waiting");

        assertThat(resume(PATIENT_RECIPIENT, "patient", 3, 1_796_000_000L)).isFalse();

        assertThat(stopRows()).isZero();
        assertThat(stopped(PATIENT_RECIPIENT)).isFalse();
        assertThat(tx.withApprovalState(() -> dao.sendingChoice("clinic-a", PATIENT_RECIPIENT))).isEmpty();
        assertThat(copyRow(waiting)).containsExactly("waiting", null, null, null, 0L);
    }

    @Test
    void shouldRefuseAStoredStop_whenItNamesAnotherBinding() throws Exception {
        stop(PATIENT_RECIPIENT, PATIENT, "patient", 7, 1_796_000_000L);
        assertThat(stopped(PATIENT_RECIPIENT)).isTrue();
        // The same stored stop with only its recipient changed: a row under this binding's name that describes
        // another recipient is refused, never read as this one's.
        try (Connection c = connect(); PreparedStatement q = c.prepareStatement(
                "UPDATE property SET value=REPLACE(value,?,?) WHERE name=?")) {
            q.setString(1, PATIENT_RECIPIENT);
            q.setString(2, OTHER_RECIPIENT);
            q.setString(3, PortalMyCarlosDeliveryOutboxDao.stopProperty("clinic-a", PATIENT_RECIPIENT));
            assertThat(q.executeUpdate()).isEqualTo(1);
        }

        assertThatThrownBy(() -> stopped(PATIENT_RECIPIENT)).isInstanceOf(RuntimeException.class);
    }

    @Test
    void shouldRecordNothing_whenAStopHasNoPatientOrAnUnknownSource() throws Exception {
        String staged = copy("clinic-a", PATIENT, "staged");
        List<Object> before = copyRow(staged);

        assertThatThrownBy(() -> stop(PATIENT_RECIPIENT, 0, "patient", 7, 1_796_000_000L)).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> stop(PATIENT_RECIPIENT, PATIENT, "staff", 7, 1_796_000_000L)).isInstanceOf(RuntimeException.class);

        assertThat(stopRows()).isZero();
        assertThat(copyRow(staged)).isEqualTo(before);
    }
}
