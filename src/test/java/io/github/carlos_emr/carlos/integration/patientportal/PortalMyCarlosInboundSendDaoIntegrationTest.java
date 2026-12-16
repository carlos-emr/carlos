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
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.Send;
import io.github.carlos_emr.carlos.integration.patientportal.PortalMyCarlosInboundSendDao.SendFile;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.JpaTransactionManager;

/**
 * The inbound-send DAO against tables built from the real migrations in an H2 database in MySQL mode
 * (issue #282). The tables' migration is the 1d database kit's; until it is in this tree the run names it
 * with {@value #MIGRATION_PROPERTY}, and without either the class is skipped, never passed.
 *
 * <p>The DAO's statements run unchanged except for MariaDB's {@code BINARY} operator, which H2 lacks. The
 * table's foreign keys are switched off (they need accepted-device rows the approval tables own); its
 * CHECK constraints stay, and one case proves they are live.
 */
@Tag("integration")
@Tag("patient-portal")
class PortalMyCarlosInboundSendDaoIntegrationTest {
    static final String MIGRATION_PROPERTY = "mycarlos.inbound.test.migration";
    /**
     * Later migrations of these tables (the 1e kit's), applied after the first in this order, separated by
     * the platform's path separator. Cases that need them are skipped without them, never passed.
     */
    static final String ADDITIONS_PROPERTY = "mycarlos.inbound.test.additions";
    private static final Path ROOT = Path.of(System.getProperty("basedir", "."));
    private static final Path APPROVAL_MIGRATION =
            ROOT.resolve("database/mysql/migration/common/V1.0.85__mycarlos_accepted_device_approval.sql");
    private static final String CLINIC = "clinic-FAKE0001";
    /** A device key id is 32 bytes in base64url: 43 characters, the column's width. */
    private static final String DEVICE = "FAKEdevicekeyidFAKEdevicekeyidFAKEdevicekey";
    private static final String HEAD = "904f3376ecede72a9c11ee45d9c61cbab1e8a136af3f2473b3caa3367db4d5a4";
    private static String url;
    private static Path inboundMigration;
    private static SessionFactory factory;
    private static JpaTransactionManager manager;

    private PortalMyCarlosInventoryTransactions owner;
    private PortalMyCarlosInboundSendDao dao;

    /** Every H2 connection with MariaDB's {@code BINARY x} read as {@code x}; nothing else is changed. */
    public static final class H2Bridge implements ConnectionProvider {
        @Override
        public Connection getConnection() throws SQLException {
            Connection real = DriverManager.getConnection(url, "sa", "");
            return (Connection) Proxy.newProxyInstance(H2Bridge.class.getClassLoader(), new Class<?>[] {Connection.class},
                    (proxy, method, args) -> {
                        try {
                            if ("prepareStatement".equals(method.getName()) && args != null && args[0] instanceof String sql) {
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

    private static Path findInboundMigration() throws IOException {
        String named = System.getProperty(MIGRATION_PROPERTY);
        if (named != null) {
            return Path.of(named);
        }
        Path dir = ROOT.resolve("database/mysql/migration/common");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (DirectoryStream<Path> found = Files.newDirectoryStream(dir, "V*__mycarlos_send_upload_requests.sql")) {
            for (Path path : found) {
                return path;
            }
        }
        return null;
    }

    private static List<Path> additions() {
        String named = System.getProperty(ADDITIONS_PROPERTY);
        if (named == null || named.isBlank()) {
            return List.of();
        }
        return java.util.Arrays.stream(named.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator)))
                .map(Path::of).toList();
    }

    /**
     * One MariaDB {@code ALTER TABLE} of several clauses as the single-clause statements H2 takes:
     * {@code ADD KEY} becomes {@code CREATE INDEX}; anything else is returned as it is.
     */
    static List<String> h2Alter(String statement) {
        if (!statement.startsWith("ALTER TABLE ")) {
            return List.of(statement);
        }
        int firstLine = statement.indexOf('\n');
        if (firstLine < 0) {
            return List.of(statement);
        }
        String table = statement.substring("ALTER TABLE ".length(), firstLine).strip();
        List<String> out = new java.util.ArrayList<>();
        for (String clause : statement.substring(firstLine + 1).split(",\\s*\\n\\s*(?=(?:ADD|DROP) )")) {
            String one = clause.strip();
            var key = java.util.regex.Pattern.compile("ADD KEY (\\w+) (\\(.*\\))", java.util.regex.Pattern.DOTALL)
                    .matcher(one);
            out.add(key.matches() ? "CREATE INDEX " + key.group(1) + " ON " + table + " " + key.group(2)
                    : "ALTER TABLE " + table + " " + one);
        }
        return out;
    }

    private static boolean hasAdditions() {
        return additions().stream().anyMatch(Files::isRegularFile);
    }

    @BeforeAll
    static void openDatabase() throws IOException {
        inboundMigration = findInboundMigration();
        Assumptions.assumeTrue(inboundMigration != null && Files.isRegularFile(inboundMigration),
                "the inbound-send tables' migration is not in this tree yet");
        url = "jdbc:h2:mem:mycarlos_inbound_" + UUID.randomUUID() + ";MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000";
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

    @BeforeEach
    void freshTables() throws Exception {
        for (String table : List.of("mycarlos_send_patient_switch", "mycarlos_send_clinic_switch",
                "mycarlos_inbound_send_file", "mycarlos_inbound_send", "mycarlos_upload_request",
                "mycarlos_device_approval_outbox", "mycarlos_accepted_device", "mycarlos_device_approval_challenge",
                "mycarlos_patient_binding")) {
            exec("DROP TABLE IF EXISTS " + table + " CASCADE");
        }
        for (String statement : PortalMyCarlosDeviceApprovalDatabaseIntegrationTest.h2Ddl(
                Files.readString(APPROVAL_MIGRATION, StandardCharsets.UTF_8))) {
            exec(statement);
        }
        for (String statement : PortalMyCarlosDeviceApprovalDatabaseIntegrationTest.h2Ddl(
                Files.readString(inboundMigration, StandardCharsets.UTF_8))) {
            // The security-object seed rows target tables this schema does not have.
            if (!statement.startsWith("INSERT IGNORE INTO sec")) {
                exec(statement);
            }
        }
        for (Path addition : additions()) {
            for (String statement : PortalMyCarlosDeviceApprovalDatabaseIntegrationTest.h2Ddl(
                    Files.readString(addition, StandardCharsets.UTF_8))) {
                for (String one : h2Alter(statement)) {
                    exec(one);
                }
            }
        }
        exec("ALTER TABLE mycarlos_inbound_send SET REFERENTIAL_INTEGRITY FALSE");
        owner = new PortalMyCarlosInventoryTransactions(manager, factory, mock(ProviderLabRoutingDao.class));
        dao = new PortalMyCarlosInboundSendDao(factory);
    }

    private <T> T tx(Supplier<T> work) {
        return owner.executeApprovalOnly(work);
    }

    private static Send claimed(String messageId) {
        return new Send(0, CLINIC, DEVICE, messageId, HEAD, null, 7, 3, PortalMyCarlosInboundSendDao.CLAIMED, null, 2,
                2048, null, null, 1_792_450_000L, 1_793_054_800L, 1_792_451_000L, null, null, null, 0);
    }

    private static SendFile file(long sendId, int ordinal) {
        return new SendFile(0, sendId, ordinal, UUID.randomUUID().toString(), "application/pdf", 1024, new byte[32],
                PortalMyCarlosInboundSendDao.PENDING_SCAN, null, null, UUID.randomUUID().toString(), null);
    }

    @Test
    @DisplayName("should store a claim and find it again by its full identity only")
    void shouldFindAClaim_byItsFullIdentity() {
        String message = UUID.randomUUID().toString();
        Send stored = tx(() -> dao.insertClaimed(claimed(message)));

        Send found = tx(() -> dao.findForUpdate(CLINIC, DEVICE, message, HEAD)).orElseThrow();
        assertThat(found.id()).isEqualTo(stored.id()).isPositive();
        assertThat(found.state()).isEqualTo("claimed");
        assertThat(found.demographicNo()).isEqualTo(7);
        assertThat(found.requestId()).isNull();
        assertThat(found.finishedAt()).isNull();
        assertThat(tx(() -> dao.findForUpdate(CLINIC, DEVICE, message, "0".repeat(64)))).isEmpty();
        assertThat(tx(() -> dao.findForUpdate("clinic-FAKE0002", DEVICE, message, HEAD))).isEmpty();
        assertThat(tx(() -> dao.findMessageForUpdate(CLINIC, DEVICE, message))).extracting(Send::id)
                .containsExactly(stored.id());
    }

    @Test
    @DisplayName("should refuse the same message claimed twice")
    void shouldRefuse_whenTheSameMessageIsClaimedTwice() {
        String message = UUID.randomUUID().toString();
        tx(() -> dao.insertClaimed(claimed(message)));

        assertThatThrownBy(() -> tx(() -> dao.insertClaimed(claimed(message)))).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("should walk a message through the scan states and refuse a stale or skipped move")
    void shouldMoveThroughTheStates_andRefuseStaleMoves() {
        Send claimed = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        Send quarantined = tx(() -> dao.move(claimed, "quarantined"));
        Send pending = tx(() -> dao.move(quarantined, "pending_scan"));
        Send waiting = tx(() -> dao.move(pending, "scanner_unavailable"));

        assertThat(waiting.rowVersion()).isEqualTo(3);
        assertThat(tx(() -> dao.findForUpdate(CLINIC, DEVICE, claimed.messageId(), HEAD)).orElseThrow())
                .extracting(Send::state, Send::rowVersion).containsExactly("scanner_unavailable", 3L);
        // A stale read (the row moved since) changes nothing.
        assertThatThrownBy(() -> tx(() -> dao.move(pending, "clean"))).isInstanceOf(RuntimeException.class);
        // Moves the states do not allow are refused before any statement.
        assertThatThrownBy(() -> dao.move(waiting, "clean")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.move(claimed, "pending_scan")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should list waiting messages oldest first and count them for the outage view")
    void shouldListAndCountWaitingMessages_oldestFirst() {
        assertThat(tx(() -> dao.waitingSummary(CLINIC))).isEqualTo(new PortalMyCarlosInboundSendDao.Waiting(0, null));
        Send first = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        Send second = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        for (Send send : List.of(second, first)) {
            tx(() -> dao.move(dao.move(send, "quarantined"), "pending_scan"));
        }

        assertThat(tx(() -> dao.waitingForScanForUpdate(CLINIC, 10))).extracting(Send::id)
                .containsExactly(first.id(), second.id());
        assertThat(tx(() -> dao.waitingForScanForUpdate(CLINIC, 1))).extracting(Send::id).containsExactly(first.id());
        assertThat(tx(() -> dao.waitingSummary(CLINIC)))
                .isEqualTo(new PortalMyCarlosInboundSendDao.Waiting(2, first.claimedAt()));
        assertThat(tx(() -> dao.waitingForScanForUpdate("clinic-FAKE0002", 10))).isEmpty();
    }

    private Send clean() {
        Send claimed = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        return tx(() -> dao.move(dao.move(dao.move(claimed, "quarantined"), "pending_scan"), "clean"));
    }

    @Test
    @DisplayName("should file only a clean message, keeping the signed answer, and then never move it again")
    void shouldFileACleanMessage_withItsSignedAnswer() {
        Send clean = clean();
        byte[] ack = "FAKE.signed-ack".getBytes(StandardCharsets.US_ASCII);
        tx(() -> {
            dao.finish(clean, "filed", null, "999998", 41, 1_792_452_000L, new byte[32], ack);
            return null;
        });

        Send filed = tx(() -> dao.findForUpdate(CLINIC, DEVICE, clean.messageId(), HEAD)).orElseThrow();
        assertThat(filed.state()).isEqualTo("filed");
        assertThat(filed.signedAck()).isEqualTo(ack);
        assertThat(filed.messageRowId()).isEqualTo(41);
        assertThat(filed.routedProviderNo()).isEqualTo("999998");
        assertThat(filed.finishedAt()).isEqualTo(1_792_452_000L);
        assertThatThrownBy(() -> dao.finish(filed, "refused", "scan_rejected", null, null, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);
        Send pending = tx(() -> dao.move(dao.insertClaimed(claimed(UUID.randomUUID().toString())), "quarantined"));
        assertThatThrownBy(() -> dao.finish(pending, "filed", null, "999998", 41, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should keep the signed collected answer once, byte for byte, only for a message in quarantine")
    void shouldKeepTheCollectedAnswer_onceAndByteForByte() {
        Assumptions.assumeTrue(hasAdditions(), "the 1e kit's migration is not named");
        Send claimed = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        byte[] ack = "FAKE.collected-ack".getBytes(StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> dao.collected(claimed, 5L, new byte[32], ack)).as("not yet in quarantine")
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(tx(() -> dao.collectedAck(claimed.id()))).isEmpty();
        Send quarantined = tx(() -> dao.move(claimed, "quarantined"));

        Send collected = tx(() -> dao.collected(quarantined, 5L, new byte[32], ack));
        ack[0] = 'X';
        assertThat(collected.rowVersion()).isEqualTo(quarantined.rowVersion() + 1);
        assertThat(tx(() -> dao.collectedAck(claimed.id()))).hasValueSatisfying(stored ->
                assertThat(new String(stored, StandardCharsets.US_ASCII)).isEqualTo("FAKE.collected-ack"));
        // Once only: a second answer, even from the current version, changes nothing.
        byte[] other = "FAKE.another-ack".getBytes(StandardCharsets.US_ASCII);
        assertThatThrownBy(() -> tx(() -> dao.collected(collected, 6L, new byte[32], other)))
                .isInstanceOf(RuntimeException.class);
        // A stale read changes nothing either.
        assertThatThrownBy(() -> tx(() -> dao.collected(quarantined, 6L, new byte[32], other)))
                .isInstanceOf(RuntimeException.class);
        assertThat(new String(tx(() -> dao.collectedAck(claimed.id())).orElseThrow(), StandardCharsets.US_ASCII))
                .isEqualTo("FAKE.collected-ack");
        // The state's moves still work from the collected row.
        assertThat(tx(() -> dao.move(collected, "pending_scan")).state()).isEqualTo("pending_scan");
        Send other1 = tx(() -> dao.move(dao.insertClaimed(claimed(UUID.randomUUID().toString())), "quarantined"));
        // Another writer changed the row without changing its state (a recall's fields, say): a read from
        // before that is stale, so nothing is stored.
        bumpVersion(other1.id());
        assertThatThrownBy(() -> tx(() -> dao.collected(other1, 6L, new byte[32], ack))).isInstanceOf(RuntimeException.class);
        assertThat(tx(() -> dao.collectedAck(other1.id()))).isEmpty();
        assertThatThrownBy(() -> dao.collected(other1, 5L, new byte[31], ack)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.collected(other1, 5L, new byte[32], new byte[0]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.collected(other1, 5L, new byte[32], new byte[4097]))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.collected(other1, -1L, new byte[32], ack)).isInstanceOf(IllegalArgumentException.class);
    }

    /** Another writer's change that leaves the state as it was. */
    private static void bumpVersion(long sendId) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
                PreparedStatement q = c.prepareStatement(
                        "UPDATE mycarlos_inbound_send SET row_version=row_version+1 WHERE id=?")) {
            q.setLong(1, sendId);
            assertThat(q.executeUpdate()).isEqualTo(1);
        } catch (SQLException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Send claimedAt(String messageId, int demographicNo, Long requestId, long claimedAt) {
        return new Send(0, CLINIC, DEVICE, messageId, HEAD, requestId, demographicNo, 3,
                PortalMyCarlosInboundSendDao.CLAIMED, null, 1, 1024, null, null, 1_792_450_000L, 1_793_054_800L,
                claimedAt, null, null, null, 0);
    }

    @Test
    @DisplayName("should read the any-time switches with the contract's defaults, and count only that patient's any-time messages")
    void shouldReadTheAnyTimeSwitches_withTheContractsDefaults() throws SQLException {
        Assumptions.assumeTrue(hasAdditions(), "the 1e kit's migration is not named");
        exec("ALTER TABLE mycarlos_send_patient_switch SET REFERENTIAL_INTEGRITY FALSE");
        assertThat(tx(() -> dao.clinicSwitches(CLINIC))).isEqualTo(new PortalMyCarlosInboundSendDao.ClinicSwitches(true, false, 5));
        assertThat(tx(() -> dao.anyTime(CLINIC, 7, 0, 0)))
                .isEqualTo(new PortalMyCarlosSendRequestRule.AnyTime(false, true, 0, 5));

        Send counted = tx(() -> dao.insertClaimed(claimedAt(UUID.randomUUID().toString(), 7, null, 1_000)));
        tx(() -> dao.insertClaimed(claimedAt(UUID.randomUUID().toString(), 7, null, 2_000)));
        tx(() -> dao.insertClaimed(claimedAt(UUID.randomUUID().toString(), 7, null, 999)));
        tx(() -> dao.insertClaimed(claimedAt(UUID.randomUUID().toString(), 7, 41L, 1_500)));
        tx(() -> dao.insertClaimed(claimedAt(UUID.randomUUID().toString(), 8, null, 1_500)));
        exec("INSERT INTO mycarlos_send_clinic_switch (clinic_id,requested_on,any_time_on,any_time_daily_cap,"
                + "changed_by_provider_no,changed_at) VALUES ('clinic-FAKE0001',0,1,2,'999998',1)");
        exec("INSERT INTO mycarlos_send_patient_switch (demographic_no,any_time_on,changed_by_provider_no,changed_at) "
                + "VALUES (7,0,'999998',1)");

        assertThat(tx(() -> dao.clinicSwitches(CLINIC))).isEqualTo(new PortalMyCarlosInboundSendDao.ClinicSwitches(false, true, 2));
        // Since 1000: the two any-time messages at 1000 and 2000, not the request's answer, not 999, not patient 8.
        assertThat(tx(() -> dao.anyTime(CLINIC, 7, 1_000, 0)))
                .isEqualTo(new PortalMyCarlosSendRequestRule.AnyTime(true, false, 2, 2));
        assertThat(tx(() -> dao.anyTime(CLINIC, 7, 1_000, counted.id())).sentToday()).as("the one being decided").isEqualTo(1);
        assertThat(tx(() -> dao.anyTime(CLINIC, 8, 0, 0))).isEqualTo(new PortalMyCarlosSendRequestRule.AnyTime(true, true, 1, 2));
        assertThat(tx(() -> dao.anyTime("clinic-FAKE0002", 7, 0, 0)))
                .as("another clinic: its own defaults and none of this clinic's messages")
                .isEqualTo(new PortalMyCarlosSendRequestRule.AnyTime(false, false, 0, 5));
        assertThatThrownBy(() -> dao.anyTime(CLINIC, 0, 0, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.clinicSwitches("")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should file a message whose files landed without the Messenger row, once the 1e kit allows it")
    void shouldFileWithoutTheMessengerRow_whenItsFilesLanded() {
        Assumptions.assumeTrue(hasAdditions(), "the 1e kit's migration is not named");
        Send clean = clean();
        byte[] ack = "FAKE.signed-ack".getBytes(StandardCharsets.US_ASCII);
        tx(() -> {
            dao.finish(clean, "filed", null, "999998", null, 1_792_452_000L, new byte[32], ack);
            return null;
        });

        Send filed = tx(() -> dao.findForUpdate(CLINIC, DEVICE, clean.messageId(), HEAD)).orElseThrow();
        assertThat(filed.state()).isEqualTo("filed");
        assertThat(filed.messageRowId()).isNull();
        assertThat(filed.routedProviderNo()).isEqualTo("999998");
    }

    @Test
    @DisplayName("should not file a message of words alone without its Messenger row, nor one routed to no one")
    void shouldNotFile_wordsAloneOrUnrouted() {
        byte[] ack = "FAKE.signed-ack".getBytes(StandardCharsets.US_ASCII);
        Send wordsAlone = tx(() -> {
            Send claimed = claimed(UUID.randomUUID().toString());
            Send inserted = dao.insertClaimed(new Send(0, claimed.clinicId(), claimed.deviceKeyId(),
                    claimed.messageId(), claimed.chainHead(), null, 7, 3, PortalMyCarlosInboundSendDao.CLAIMED, null,
                    0, 0, null, null, claimed.deviceCreatedAt(), claimed.deviceExpiresAt(), claimed.claimedAt(), null,
                    null, null, 0));
            return dao.move(dao.move(dao.move(inserted, "quarantined"), "pending_scan"), "clean");
        });
        assertThatThrownBy(() -> dao.finish(wordsAlone, "filed", null, "999998", null, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);

        Send clean = clean();
        assertThatThrownBy(() -> dao.finish(clean, "filed", null, null, 41, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.finish(clean, "filed", null, "", null, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.finish(clean, "filed", null, "999998", 0, 1L, new byte[32], ack))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should have the 1e kit's CHECK constraints live: filed needs a provider, recalled its signed answer")
    void shouldEnforceThe1eKitChecks_inThisSchema() throws SQLException {
        Assumptions.assumeTrue(hasAdditions(), "the 1e kit's migration is not named");
        refusedByTheSchema("filed with no provider", """
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,device_created_at,device_expires_at,claimed_at,finished_at,ack_sha256,signed_ack)
                VALUES ('c','d','m1','h',7,3,'filed',1,2,1,3,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01')""");
        exec("""
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,routed_provider_no,device_created_at,device_expires_at,claimed_at,finished_at,
                ack_sha256,signed_ack)
                VALUES ('c','d','m2','h',7,3,'filed','999998',1,2,1,3,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01')""");
        refusedByTheSchema("recalled with no answer", """
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,device_created_at,device_expires_at,claimed_at)
                VALUES ('c','d','m3','h',7,3,'recalled',1,2,1)""");
        refusedByTheSchema("recall fields with no recall state", """
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,routed_provider_no,device_created_at,device_expires_at,claimed_at,finished_at,
                ack_sha256,signed_ack,recall_reason,recall_at,recall_ack_sha256,recall_ack)
                VALUES ('c','d','m5','h',7,3,'filed','999998',1,2,1,3,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01',
                'recall_too_late',4,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01')""");
        // A recall that came too late keeps its own answer beside the filed message.
        exec("""
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,routed_provider_no,device_created_at,device_expires_at,claimed_at,finished_at,
                ack_sha256,signed_ack,recall_state,recall_reason,recall_at,recall_ack_sha256,recall_ack)
                VALUES ('c','d','m6','h',7,3,'filed','999998',1,2,1,3,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01',
                'recall_refused','recall_too_late',4,X'00000000000000000000000000000000000000000000000000000000000000AA',X'01')""");
        refusedByTheSchema("collected with no answer", """
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,device_created_at,device_expires_at,claimed_at,collected_at)
                VALUES ('c','d','m4','h',7,3,'quarantined',1,2,1,5)""");
        refusedByTheSchema("a cap over 100", """
                INSERT INTO mycarlos_send_clinic_switch (clinic_id,requested_on,any_time_on,any_time_daily_cap,
                changed_by_provider_no,changed_at) VALUES ('c',1,1,101,'999998',1)""");
    }

    /** Fails, naming the case, unless the schema refuses the statement. */
    private static void refusedByTheSchema(String what, String sql) {
        try {
            exec(sql);
        } catch (SQLException refused) {
            return;
        }
        throw new AssertionError("the schema took: " + what);
    }

    @Test
    @DisplayName("should refuse a message from any unfinished state with its reason")
    void shouldRefuseAMessage_withItsReason() {
        Send claimed = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        tx(() -> {
            dao.finish(claimed, "refused", "request_closed", null, null, 1_792_452_000L, new byte[32], new byte[] {1});
            return null;
        });

        assertThat(tx(() -> dao.findForUpdate(CLINIC, DEVICE, claimed.messageId(), HEAD)).orElseThrow())
                .extracting(Send::state, Send::refusalReason).containsExactly("refused", "request_closed");
        // The same read again is stale: the row was finished in between.
        assertThatThrownBy(() -> tx(() -> {
            dao.finish(claimed, "refused", "request_closed", null, null, 1L, new byte[32], new byte[] {1});
            return null;
        })).isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("should keep each file's scan and release it only as the states allow")
    void shouldRecordFileScans_andReleaseFiles() {
        Send send = tx(() -> dao.insertClaimed(claimed(UUID.randomUUID().toString())));
        SendFile second = tx(() -> dao.insertFile(file(send.id(), 1)));
        SendFile first = tx(() -> dao.insertFile(file(send.id(), 0)));
        tx(() -> {
            dao.fileScanned(first, "clean", "clamd", 1_792_451_500L);
            dao.fileScanned(second, "scanner_unavailable", null, null);
            return null;
        });

        List<SendFile> files = tx(() -> dao.filesForUpdate(send.id()));
        assertThat(files).extracting(SendFile::ordinal, SendFile::scanState, SendFile::scanBackend)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, "clean", "clamd"),
                        org.assertj.core.groups.Tuple.tuple(1, "scanner_unavailable", null));
        // A file already scanned clean is not scanned again; a waiting one is not filed.
        assertThatThrownBy(() -> tx(() -> {
            dao.fileScanned(first, "rejected", "clamd", 1L);
            return null;
        })).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> tx(() -> {
            dao.fileFiled(second, 900);
            return null;
        })).isInstanceOf(RuntimeException.class);
        tx(() -> {
            dao.fileFiled(first, 900);
            dao.fileDiscarded(second);
            return null;
        });
        assertThat(tx(() -> dao.filesForUpdate(send.id()))).extracting(SendFile::quarantineToken, SendFile::documentNo)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(null, 900),
                        org.assertj.core.groups.Tuple.tuple(null, null));
        assertThatThrownBy(() -> dao.fileScanned(first, "clean", null, 1L)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> dao.fileScanned(first, "scanner_unavailable", "clamd", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("should have the migration's CHECK constraints live, so a filed row without an answer is refused")
    void shouldEnforceTheMigrationChecks_inThisSchema() {
        assertThatThrownBy(() -> exec("""
                INSERT INTO mycarlos_inbound_send (clinic_id,device_key_id,message_id,chain_head,demographic_no,
                accepted_device_id,state,device_created_at,device_expires_at,claimed_at)
                VALUES ('c','d','m','h',7,3,'filed',1,2,1)""")).isInstanceOf(SQLException.class);
    }
}
