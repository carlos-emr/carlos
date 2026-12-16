/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.carlos.commn.dao.ProviderLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Provider;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.JpaTransactionManager;

/**
 * The upload-sync job's device lookups (issue #282, slice 1e) against the accepted-device and binding tables
 * built from their real migration, in an H2 database in MySQL mode. The DAO's statements run unchanged
 * except for MariaDB's {@code BINARY} operator, which H2 lacks. The rows' foreign keys are switched off
 * (they need demographic and challenge rows this test does not make); the CHECK constraints stay, so every
 * row written here is one the real tables take.
 */
@Tag("integration")
@Tag("patient-portal")
class PortalMyCarlosSendDeviceDaoIntegrationTest {
    private static final Path ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path APPROVAL_MIGRATION =
            ROOT.resolve("database/mysql/migration/common/V1.0.85__mycarlos_accepted_device_approval.sql");
    private static final String CLINIC = "clinic-FAKE0001";
    private static final String OTHER_CLINIC = "clinic-FAKE0002";
    /** Device key ids are 43 characters, the column's width. */
    private static final String KEPT = "FAKEkeptdevicekeyidFAKEkeptdevicekeyidFAKEk";
    private static final String REMOVED = "FAKEgonedevicekeyidFAKEgonedevicekeyidFAKEg";
    private static final String ELSEWHERE = "FAKEotherclinickeyidFAKEotherclinickeyidFAK";
    private static final String NEVER = "FAKEneveracceptedkeyFAKEneveracceptedkeyFAK";
    private static final List<String> TABLES = List.of(
            "DROP TABLE IF EXISTS mycarlos_device_approval_outbox CASCADE",
            "DROP TABLE IF EXISTS mycarlos_accepted_device CASCADE",
            "DROP TABLE IF EXISTS mycarlos_device_approval_challenge CASCADE",
            "DROP TABLE IF EXISTS mycarlos_patient_binding CASCADE");
    private static final String BINDING = """
            INSERT INTO mycarlos_patient_binding (id, clinic_id, demographic_no, recipient_id, public_portal_base_url,
              internal_portal_origin, config_binding_sha256, root_device_key_id, created_at, version)
            VALUES (?, ?, ?, ?, 'https://portal.example.invalid', 'https://portal.internal.invalid', ?, ?, ?, 0)""";
    private static final String DEVICE = """
            INSERT INTO mycarlos_accepted_device (id, binding_id, device_key_id, x25519_public_key, ed25519_public_key,
              approval_kind, approval_challenge_id, approved_by_provider_no, approved_by_security_no,
              staff_verification_method, clinic_acceptance, clinic_acceptance_sha256, accepted_at, removed_at,
              removal_id, removal_reason, removed_by_provider_no, version)
            VALUES (?, ?, ?, ?, ?, 'staff_first', ?, '999998', 1, 'in_person_device_comparison', ?, ?, ?, ?, ?, ?, ?, ?)""";
    private static String url;
    private static SessionFactory factory;
    private static JpaTransactionManager manager;

    private PortalMyCarlosInventoryTransactions owner;
    private PortalMyCarlosSendDeviceDao dao;

    /** Every H2 connection with MariaDB's {@code BINARY x} read as {@code x}; nothing else is changed. */
    public static final class H2Bridge implements ConnectionProvider {
        @Override
        public Connection getConnection() throws SQLException {
            Connection real = DriverManager.getConnection(url, "sa", "");
            return (Connection) Proxy.newProxyInstance(H2Bridge.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        try {
                            if ("prepareStatement".equals(method.getName()) && args != null
                                    && args[0] instanceof String sql) {
                                args = args.clone();
                                args[0] = sql.replaceAll("(?i)\\bBINARY\\s+(?=[A-Za-z_?'])", "");
                            }
                            return method.invoke(real, args);
                        } catch (InvocationTargetException failure) {
                            throw failure.getCause();
                        }
                    });
        }

        @Override
        public void closeConnection(Connection connection) throws SQLException {
            connection.close();
        }

        @Override
        public boolean supportsAggressiveRelease() {
            return false;
        }

        @Override
        public boolean isUnwrappableAs(Class<?> type) {
            return false;
        }

        @Override
        public <T> T unwrap(Class<T> type) {
            throw new UnsupportedOperationException();
        }
    }

    @BeforeAll
    static void openDatabase() {
        url = "jdbc:h2:mem:mycarlos_send_device_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        factory = new Configuration().addAnnotatedClass(Demographic.class).addAnnotatedClass(Provider.class)
                .setProperty("hibernate.show_sql", "false")
                .setProperty("hibernate.connection.handling_mode", "DELAYED_ACQUISITION_AND_HOLD")
                .setProperty("hibernate.connection.provider_class", H2Bridge.class.getName())
                .setProperty("hibernate.hbm2ddl.auto", "create-drop")
                .buildSessionFactory();
        manager = new JpaTransactionManager(factory);
        manager.setJpaDialect(new org.springframework.orm.jpa.vendor.HibernateJpaDialect());
    }

    @AfterAll
    static void closeDatabase() throws SQLException {
        if (factory == null) {
            return;
        }
        factory.close();
        try (Connection c = DriverManager.getConnection(url, "sa", ""); Statement s = c.createStatement()) {
            s.execute("DROP ALL OBJECTS");
            s.execute("SHUTDOWN");
        }
    }

    private static void exec(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", ""); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    private static byte[] bytes(int length, int fill) {
        byte[] out = new byte[length];
        Arrays.fill(out, (byte) fill);
        return out;
    }

    private static void binding(long id, String clinic, int demographicNo, String recipient, String rootKid)
            throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", ""); var q = c.prepareStatement(BINDING)) {
            q.setLong(1, id);
            q.setString(2, clinic);
            q.setInt(3, demographicNo);
            q.setString(4, recipient);
            q.setBytes(5, bytes(32, (int) id));
            q.setString(6, rootKid);
            q.setTimestamp(7, Timestamp.valueOf("2026-12-01 09:00:00"));
            q.executeUpdate();
        }
    }

    private static void device(long id, long bindingId, String kid, byte[] ed25519, boolean removed)
            throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", ""); var q = c.prepareStatement(DEVICE)) {
            q.setLong(1, id);
            q.setLong(2, bindingId);
            q.setString(3, kid);
            q.setBytes(4, bytes(32, 0x40 + (int) id));
            q.setBytes(5, ed25519);
            q.setBytes(6, bytes(32, 0x60 + (int) id));
            q.setBytes(7, new byte[] {1});
            q.setBytes(8, bytes(32, 0x70 + (int) id));
            q.setTimestamp(9, Timestamp.valueOf("2026-12-01 09:05:00"));
            q.setTimestamp(10, removed ? Timestamp.valueOf("2026-12-02 10:00:00") : null);
            q.setBytes(11, removed ? bytes(16, 0x50 + (int) id) : null);
            q.setString(12, removed ? "staff" : null);
            q.setString(13, removed ? "999998" : null);
            q.setLong(14, removed ? 1 : 0);
            q.executeUpdate();
        }
    }

    @BeforeEach
    void freshTables() throws Exception {
        for (String drop : TABLES) {
            exec(drop);
        }
        for (String statement : PortalMyCarlosDeviceApprovalDatabaseIntegrationTest.h2Ddl(
                Files.readString(APPROVAL_MIGRATION, StandardCharsets.UTF_8))) {
            exec(statement);
        }
        exec("ALTER TABLE mycarlos_patient_binding SET REFERENTIAL_INTEGRITY FALSE");
        exec("ALTER TABLE mycarlos_accepted_device SET REFERENTIAL_INTEGRITY FALSE");
        binding(1, CLINIC, 7, "recipient-FAKE-7", KEPT);
        binding(2, CLINIC, 8, "recipient-FAKE-8", REMOVED);
        binding(3, OTHER_CLINIC, 7, "recipient-FAKE-other", ELSEWHERE);
        device(11, 1, KEPT, bytes(32, 0x11), false);
        device(12, 2, REMOVED, bytes(32, 0x12), true);
        device(13, 3, ELSEWHERE, bytes(32, 0x13), false);
        owner = new PortalMyCarlosInventoryTransactions(manager, factory, mock(ProviderLabRoutingDao.class));
        dao = new PortalMyCarlosSendDeviceDao(factory);
    }

    private <T> T tx(Supplier<T> work) {
        return owner.executeApprovalOnly(work);
    }

    @Test
    @DisplayName("should give an accepted device's id, patient, recipient and signing key")
    void shouldGiveTheDevice_whenItIsAcceptedInThisClinic() {
        var device = tx(() -> dao.accepted(CLINIC, KEPT)).orElseThrow();

        assertThat(device.id()).isEqualTo(11);
        assertThat(device.demographicNo()).isEqualTo(7);
        assertThat(device.recipientId()).isEqualTo("recipient-FAKE-7");
        assertThat(device.ed25519()).isEqualTo(bytes(32, 0x11));
        assertThat(tx(() -> dao.recipient(CLINIC, KEPT))).contains("recipient-FAKE-7");
    }

    @Test
    @DisplayName("should refuse a removed device but still name the recipient it belonged to")
    void shouldRefuseARemovedDevice_butKeepItsRecipient() {
        assertThat(tx(() -> dao.accepted(CLINIC, REMOVED))).isEmpty();
        assertThat(tx(() -> dao.recipient(CLINIC, REMOVED))).contains("recipient-FAKE-8");
    }

    @Test
    @DisplayName("should know nothing of another clinic's device or one never accepted")
    void shouldFindNothing_forAnotherClinicOrAnUnknownDevice() {
        for (String kid : List.of(ELSEWHERE, NEVER)) {
            assertThat(tx(() -> dao.accepted(CLINIC, kid))).as(kid).isEmpty();
            assertThat(tx(() -> dao.recipient(CLINIC, kid))).as(kid).isEmpty();
        }
        assertThat(tx(() -> dao.accepted(OTHER_CLINIC, ELSEWHERE))).map(PortalMyCarlosSendOpener.Device::id)
                .contains(13L);
    }

    @Test
    @DisplayName("should read only inside the owner's transaction")
    void shouldRefuse_outsideTheOwnersTransaction() {
        assertThatThrownBy(() -> dao.accepted(CLINIC, KEPT)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> dao.recipient(CLINIC, KEPT)).isInstanceOf(IllegalStateException.class);
    }
}
